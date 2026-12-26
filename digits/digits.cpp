// SPDX-License-Identifier: Apache-2.0
// The shape of numbers, the same in every text on the screen.
//
// Android writes a number in the digits of the language when an app asks it to format one, and many apps do not: they put "26" into an
// Arabic sentence as it is. Half of the numbers are then ٢٦ and the other half 26. scripts/image/digits.py puts this library in front
// of the place where Android's text library gives a word its glyphs (minikin::LayoutPiece). Whatever is drawn or measured there has its
// digits in the shape that the person chose under "Shape of numbers", which is a part of the system's language: ar-EG-u-nu-latn.
// Only the glyphs differ. The text of the app stays what it was, also when somebody copies it.
#include <fcntl.h>
#include <pthread.h>
#include <stdatomic.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <sys/system_properties.h>
#include <unistd.h>

namespace {

// What is used of minikin's own types. The first members only, by reference.
struct Text { const uint16_t* data; uint32_t length; };
struct Range { uint32_t start, end; };
struct Paint { float size, scale, skew, letter_spacing, word_spacing; uint32_t flags, locales; };
struct Locales { const void *begin, *end; };
struct String { uint8_t bytes[3 * sizeof(void*)]; };  // libc++'s

}  // namespace

extern "C" {
void layout_piece(void*, const Text&, const Range&, bool, const Paint&, uint8_t, uint8_t, void*)
        __asm__("_ZN7minikin11LayoutPieceC1ERKNS_14U16StringPieceERKNS_5RangeEbRKNS_12MinikinPaintENS_15StartHyphenEditENS_13EndHyphenEditEPNS_13LayoutContextE");
const Locales* locales_by_id(void*, uint32_t) __asm__("_ZN7minikin15LocaleListCache15getByIdInternalEj");
String locale_string(const void*) __asm__("_ZNK7minikin6Locale9getStringEv");
extern char locale_lists[] __asm__("_ZZN7minikin15LocaleListCache11getInstanceEvE8instance");
}

namespace {

// Languages with digits of their own: the first of the ten, and whether numbers have them when nobody chose (Unicode's CLDR).
struct Own { char language[4]; uint16_t zero; bool usual; };
constexpr Own OWN[] = {
        {"ar", 0x0660, true},  {"as", 0x09e6, true},  {"bho", 0x0966, true},  {"bn", 0x09e6, true},  {"brx", 0x0966, false},
        {"ckb", 0x0660, true}, {"dz", 0x0f20, true},  {"doi", 0x0966, false}, {"fa", 0x06f0, true},  {"gu", 0x0ae6, false},
        {"hi", 0x0966, false}, {"km", 0x17e0, false}, {"kn", 0x0ce6, false},  {"kok", 0x0966, false}, {"ks", 0x06f0, true},
        {"lo", 0x0ed0, false}, {"mai", 0x0966, false}, {"ml", 0x0d66, false}, {"mni", 0x09e6, true}, {"mr", 0x0966, true},
        {"my", 0x1040, true},  {"ne", 0x0966, true},  {"or", 0x0b66, false},  {"pa", 0x0a66, false}, {"ps", 0x06f0, true},
        {"sa", 0x0966, true},  {"sd", 0x0660, true},  {"ta", 0x0be6, false},  {"te", 0x0c66, false}, {"th", 0x0e50, false},
        {"ur", 0x06f0, false},
};
// Arabic is written with 123 in these.
constexpr char WESTERN[][3] = {"AE", "DZ", "EH", "LY", "MA", "TN"};

struct System {
    const prop_info* property;
    uint32_t serial;
    pid_t process;
    bool shapes;         // false in programs where a text has to look like what the file has
    char language[4];
    uint16_t to;         // the zero that 0-9 get, or 0
    uint16_t from;       // the zero of the digits that become 0-9, or 0
};

pthread_mutex_t lock = PTHREAD_MUTEX_INITIALIZER;
_Atomic(const System*) known;
// id of a list of languages << 32 | the low half of the serial << 16 | the zero that 0-9 get, 1 for "to 0-9", or 0
_Atomic(uint64_t) lists[64];

const Own* own(const char* language) {
    for (const Own& one : OWN)
        if (!strncmp(one.language, language, 4)) return &one;
    return nullptr;
}

// "ar" of "ar-EG-u-nu-latn"
void language_of(const char* tag, char (&language)[4]) {
    size_t length = strcspn(tag, "-_");
    memset(language, 0, sizeof language);
    if (length < sizeof language) memcpy(language, tag, length);
}

bool has_part(const char* tag, const char* part) {
    size_t length = strlen(part);
    for (const char* at = tag; (at = strstr(at, part)); at += length)
        if (at > tag && at[-1] == '-' && (!at[length] || at[length] == '-')) return true;
    return false;
}

uint16_t usual(const char* tag, const Own* digits) {
    if (!digits || !digits->usual) return 0;
    if (!strcmp(digits->language, "ar"))
        for (const char* country : WESTERN)
            if (has_part(tag, country)) return 0;
    return digits->zero;
}

// A terminal and an editor show what is there, letter by letter.
bool shows_files(const char* process) {
    static constexpr const char* NAMES[] = {"org.lineageos.pcterminal", "org.lineageos.pctexteditor", "com.termux", "org.connectbot"};
    for (const char* name : NAMES)
        if (!strncmp(process, name, strlen(name))) return true;
    return false;
}

const System* look(uint32_t serial, const prop_info* property) {
    char tag[PROP_VALUE_MAX] = "", process[64] = "";
    if (property)
        __system_property_read_callback(property, [](void* to, const char*, const char* value, uint32_t) {
            strlcpy(static_cast<char*>(to), value, PROP_VALUE_MAX);
        }, tag);
    int file = open("/proc/self/cmdline", O_RDONLY | O_CLOEXEC);
    if (file >= 0) {
        ssize_t length = read(file, process, sizeof process - 1);
        process[length > 0 ? length : 0] = 0;
        close(file);
    }
    System* now = static_cast<System*>(calloc(1, sizeof(System)));
    if (!now) return nullptr;
    now->property = property;
    now->serial = serial;
    now->process = getpid();
    now->shapes = !shows_files(process);
    language_of(tag, now->language);
    const Own* digits = own(now->language);
    if (!digits) return now;
    const char* chosen = strstr(tag, "-u-");
    chosen = chosen ? strstr(chosen, "-nu-") : nullptr;
    if (!chosen) now->to = usual(tag, digits);
    else if (!strncmp(chosen + 4, "latn", 4)) now->from = digits->zero;
    else now->to = digits->zero;
    return now;
}

const System* system_now() {
    static _Atomic(const prop_info*) chosen;
    const prop_info* here = atomic_load_explicit(&chosen, memory_order_relaxed);
    if (!here) {
        here = __system_property_find("persist.sys.locale");
        if (here) atomic_store_explicit(&chosen, here, memory_order_relaxed);
        else here = __system_property_find("ro.product.locale");  // until somebody chooses a language
    }
    uint32_t serial = here ? __system_property_serial(here) : 0;
    pid_t process = getpid();
    auto is_current = [&](const System* it) { return it && it->property == here && it->serial == serial && it->process == process; };
    const System* now = atomic_load_explicit(&known, memory_order_acquire);
    if (is_current(now)) return now;
    pthread_mutex_lock(&lock);
    now = atomic_load_explicit(&known, memory_order_acquire);
    if (!is_current(now)) {
        // The last one is not freed: another thread may still read it, and nobody changes the language often.
        const System* next = look(serial, here);
        for (auto& list : lists) atomic_store_explicit(&list, 0, memory_order_relaxed);
        if (next) atomic_store_explicit(&known, next, memory_order_release);
        now = next;
    }
    pthread_mutex_unlock(&lock);
    return now;
}

// What a text in this list of languages gets. An app can speak another language than the system.
uint16_t shape_of(const System* now, uint32_t id) {
    uint16_t of_system = now->to ? now->to : now->from ? 1 : 0;
    if (!id) return of_system;
    uint64_t mark = uint64_t(id) << 32 | uint64_t(now->serial & 0xffff) << 16;
    auto& list = lists[id % 64];
    uint64_t seen = atomic_load_explicit(&list, memory_order_relaxed);
    if (seen >> 16 == mark >> 16) return seen & 0xffff;
    uint16_t shape = of_system;
    const Locales* locales = locales_by_id(locale_lists, id);
    if (locales->begin && locales->begin != locales->end) {
        String string = locale_string(locales->begin);
        if (!(string.bytes[0] & 1)) {  // short enough to be in the object itself, which all of them are
            char tag[sizeof string.bytes + 1] = {}, language[4];
            memcpy(tag, string.bytes + 1, sizeof string.bytes - 1);
            language_of(tag, language);
            if (strncmp(language, now->language, 4)) shape = usual(tag, own(language));
        }
    }
    atomic_store_explicit(&list, mark | shape, memory_order_relaxed);
    return shape;
}

inline bool is_space(uint16_t c) { return c <= 0x20 || c == 0xa0 || (c >= 0x2000 && c <= 0x200b) || c == 0x202f || c == 0x3000; }
inline bool is_latin(uint16_t c) { return ((c | 0x20) >= 'a' && (c | 0x20) <= 'z') || (c >= 0xc0 && c <= 0x24f && c != 0xd7 && c != 0xf7); }

// mp4, 1080p and v1.2 are names more than numbers.
bool is_in_latin_word(const Text& text, uint32_t at) {
    for (uint32_t i = at; i > 0 && !is_space(text.data[i - 1]); i--)
        if (is_latin(text.data[i - 1])) return true;
    for (uint32_t i = at; i < text.length && !is_space(text.data[i]); i++)
        if (is_latin(text.data[i])) return true;
    return false;
}

// 1 with a box around it is one picture.
bool is_keycap(const Text& text, uint32_t at) {
    return at + 1 < text.length && (text.data[at + 1] == 0xfe0f || text.data[at + 1] == 0x20e3);
}

}  // namespace

extern "C" __attribute__((visibility("default")))
void barq_layout_piece(void* piece, const Text& text, const Range& range, bool rtl, const Paint& paint, uint8_t start, uint8_t end, void* context) {
    const System* now = system_now();
    uint16_t shape = now && now->shapes ? shape_of(now, paint.locales) : 0;
    if (shape) {
        uint16_t from = shape == 1 ? now->from : '0', to = shape == 1 ? '0' : shape;
        uint32_t first = range.start, last = range.end < text.length ? range.end : text.length;
        while (first < last && uint16_t(text.data[first] - from) > 9) first++;
        if (first < last) {
            uint16_t few[128];
            uint16_t* changed = text.length <= 128 ? few : static_cast<uint16_t*>(malloc(text.length * 2));
            if (changed) {
                memcpy(changed, text.data, text.length * 2);
                bool is_word = false;
                for (uint32_t i = first; i < last; i++) {
                    uint16_t digit = text.data[i] - from;
                    if (digit > 9) continue;
                    if (shape != 1) {
                        if (i == first || uint16_t(text.data[i - 1] - from) > 9) is_word = is_in_latin_word(text, i);
                        if (is_word || is_keycap(text, i)) continue;
                    }
                    changed[i] = to + digit;
                }
                layout_piece(piece, Text{changed, text.length}, range, rtl, paint, start, end, context);
                if (changed != few) free(changed);
                return;
            }
        }
    }
    layout_piece(piece, text, range, rtl, paint, start, end, context);
}
