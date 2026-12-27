// Small parts of macOS that programs for Mac ask for and the layer does not have yet.
#include <stdint.h>
#include <stddef.h>
typedef const struct __CFString *CFStringRef;
#define TEXT(name, value) __attribute__((visibility("default"))) CFStringRef const name = (CFStringRef)__builtin___CFStringMakeConstantString(value);
__attribute__((visibility("default"))) void *TISCopyInputMethodKeyboardLayoutOverride(void) { return NULL; }
__attribute__((visibility("default"))) unsigned CGDisplayIsOnline(uint32_t display) { return display != 0; }
__attribute__((visibility("default"))) void *CGFontCreateWithPlatformFont(void *font) { (void)font; return NULL; }
__attribute__((visibility("default"))) int MusicSequenceFileLoad(void *sequence, const void *file, unsigned kind, unsigned flags) { return -1; }
// What today's browsers link to.
#define SHOW __attribute__((visibility("default")))
SHOW void *CGEventCreateNextEvent(int connection) { return NULL; }
SHOW int CGSGetEventPort(int connection, uint32_t *port) { if (port) *port = 0; return 1000; }  // kCGErrorFailure
SHOW void *SLSGetDisplayLink(uint32_t display, void *target, void *step) { return NULL; }
SHOW int AudioDeviceDuck(uint32_t device, float level, const void *start, float seconds) { return 0; }
SHOW signed char AXPrefersNonBlinkingTextInsertionIndicator(void) { return 0; }
SHOW void *MIDIEventListInit(void *list, int protocol) { return NULL; }
SHOW void *MIDIEventListAdd(void *list, unsigned long size, void *packet, uint64_t time, unsigned long count, const uint32_t *words) { return NULL; }
SHOW int MIDIInputPortCreateWithProtocol(uint32_t client, CFStringRef name, int protocol, uint32_t *port, void *block) { return -10830; }  // kMIDIInvalidClient
SHOW int MIDISendEventList(uint32_t port, uint32_t to, const void *list) { return -10830; }
typedef struct { double x, y, width, height; } Rectangle;
SHOW signed char CGFontGetGlyphBBoxes(void *font, const uint16_t *glyphs, size_t count, Rectangle *boxes) { return 0; }
#define NO_STREAM 'typ?'  // kAudioFileStreamError_UnsupportedFileType: the program takes another way to play it
SHOW int AudioFileStreamOpen(void *data, void *property, void *packets, uint32_t type, void **stream) { return NO_STREAM; }
SHOW int AudioFileStreamParseBytes(void *stream, uint32_t size, const void *bytes, uint32_t flags) { return NO_STREAM; }
SHOW int AudioFileStreamGetPropertyInfo(void *stream, uint32_t property, uint32_t *size, void *writable) { return NO_STREAM; }
SHOW int AudioFileStreamGetProperty(void *stream, uint32_t property, uint32_t *size, void *value) { return NO_STREAM; }
SHOW int AudioFileStreamClose(void *stream) { return NO_STREAM; }
#include "names.h"

// In the place of functions that the layer has and that do not do their work yet.
#define INSTEAD_OF(theirs, ours) \
    __attribute__((used, section("__DATA,__interpose"))) static const struct { const void *new, *old; } change_##theirs = { ours, theirs };

typedef const struct __CFArray *CFArrayRef;
extern const struct { long version; void *functions[4]; } kCFTypeArrayCallBacks;
CFArrayRef CFArrayCreate(const void *allocator, const void **values, long count, const void *functions);
CFArrayRef CGImageDestinationCopyTypeIdentifiers(void);
static CFArrayRef picture_types(void) {
    const void *types[] = {
        __builtin___CFStringMakeConstantString("public.png"), __builtin___CFStringMakeConstantString("public.jpeg"),
        __builtin___CFStringMakeConstantString("public.tiff"), __builtin___CFStringMakeConstantString("com.compuserve.gif"),
        __builtin___CFStringMakeConstantString("com.microsoft.bmp"),
    };
    return CFArrayCreate(NULL, types, sizeof(types) / sizeof(*types), &kCFTypeArrayCallBacks);
}
INSTEAD_OF(CGImageDestinationCopyTypeIdentifiers, picture_types)

__attribute__((objc_root_class)) @interface NSObject + (id)alloc; + (id)new; - (id)init; - (id)autorelease; @end
__attribute__((visibility("default"))) @interface MTLStageInputOutputDescriptor : NSObject
@property(nonatomic) unsigned long indexType, indexBufferIndex;
+ (id)stageInputOutputDescriptor;
- (void)reset;
- (id)layouts;
- (id)attributes;
@end
@implementation MTLStageInputOutputDescriptor
+ (id)stageInputOutputDescriptor { return [[self new] autorelease]; }
- (void)reset { _indexType = _indexBufferIndex = 0; }
- (id)layouts { return (id)0; }
- (id)attributes { return (id)0; }
@end

// The fonts that letters come from when a font does not have them.
CFArrayRef CTFontCopyDefaultCascadeListForLanguages(const void *font, CFArrayRef languages);
const void *CTFontDescriptorCreateWithNameAndSize(CFStringRef name, double size);
double CTFontGetSize(const void *font);
static CFArrayRef other_fonts(const void *font, CFArrayRef languages) {
#define NAME(text) (CFStringRef)__builtin___CFStringMakeConstantString(text)
    CFStringRef names[] = {
        NAME("Noto Sans"), NAME("Noto Sans Arabic"), NAME("Noto Sans Hebrew"), NAME("Noto Sans Devanagari"), NAME("Noto Sans Bengali"),
        NAME("Noto Sans Tamil"), NAME("Noto Sans Thai"), NAME("Noto Sans CJK SC"), NAME("Noto Color Emoji"), NAME("Noto Sans Symbols2"),
    };
    const void *fonts[sizeof(names) / sizeof(*names)];
    long count = 0;
    (void)languages;
    for (unsigned i = 0; i < sizeof(names) / sizeof(*names); i++)
        if ((fonts[count] = CTFontDescriptorCreateWithNameAndSize(names[i], font ? CTFontGetSize(font) : 12))) count++;
    return CFArrayCreate(NULL, fonts, count, &kCFTypeArrayCallBacks);
}
INSTEAD_OF(CTFontCopyDefaultCascadeListForLanguages, other_fonts)

// A font's names, also for those who ask for them as attributes.
const void *CTFontCopyAttribute(const void *font, CFStringRef attribute);
CFStringRef CTFontCopyDisplayName(const void *font), CTFontCopyPostScriptName(const void *font), CTFontCopyFamilyName(const void *font);
extern CFStringRef kCTFontDisplayNameAttribute, kCTFontNameAttribute, kCTFontFamilyNameAttribute;
unsigned char CFEqual(const void *one, const void *other);
static const void *attribute_of(const void *font, CFStringRef attribute) {
    const void *found = CTFontCopyAttribute(font, attribute);
    if (found || !attribute) return found;
    if (CFEqual(attribute, kCTFontDisplayNameAttribute)) return CTFontCopyDisplayName(font);
    if (CFEqual(attribute, kCTFontNameAttribute)) return CTFontCopyPostScriptName(font);
    return CFEqual(attribute, kCTFontFamilyNameAttribute) ? CTFontCopyFamilyName(font) : NULL;
}
INSTEAD_OF(CTFontCopyAttribute, attribute_of)

// The layer locks its list of files while it closes one. When a signal comes in just then whose handler closes a file as well (the end of
// a program that this one started), that would wait for itself forever: so signals wait until the file is closed.
#include <signal.h>
#include <unistd.h>
#include <errno.h>
static int close_in_peace(int file) {
    sigset_t all, before;
    sigfillset(&all);
    pthread_sigmask(SIG_BLOCK, &all, &before);
    int result = close(file), error = errno;
    pthread_sigmask(SIG_SETMASK, &before, NULL);
    errno = error;
    return result;
}
INSTEAD_OF(close, close_in_peace)
