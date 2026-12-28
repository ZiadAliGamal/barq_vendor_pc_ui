// The compiler of the layer for programs of the graphics chip does not take all of their language yet: not a pointer to a whole
// array<T, N>, only one to the first element of a T name[N]. That does the same, so a text that it refuses gets a second chance with those.
// Without this, browsers and all programs made of one drew everything with the processor.
#include <stddef.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

typedef struct { const char *at; size_t length; } Word;
typedef struct { Word *words; size_t count, room; } Words;
typedef struct { char *text; size_t length, room; } Text;

static int is_word(char c) { return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_'; }

static int put(Text *to, const char *from, size_t length) {
    if (to->length + length + 1 > to->room) {
        size_t room = 2 * (to->length + length) + 4096;
        char *more = realloc(to->text, room);
        if (!more) return 0;
        to->text = more, to->room = room;
    }
    memcpy(to->text + to->length, from, length);
    to->text[to->length += length] = 0;
    return 1;
}

static size_t word_at(const char *at) {
    size_t length = 0;
    while (is_word(at[length])) length++;
    return length;
}
static int note(Words *words, const char *at) {
    size_t length = word_at(at);
    if (!length) return 1;
    if (words->count == words->room) {
        size_t room = 2 * words->room + 64;
        Word *more = realloc(words->words, room * sizeof(*more));
        if (!more) return 0;
        words->words = more, words->room = room;
    }
    words->words[words->count++] = (Word){at, length};
    return 1;
}
static int is_known(const Words *words, const char *at, size_t length) {
    for (size_t i = 0; i < words->count; i++)
        if (words->words[i].length == length && !memcmp(words->words[i].at, at, length)) return 1;
    return 0;
}

// The end of what the bracket at `at` opens.
static const char *close_of(const char *at, char open, char close) {
    for (int depth = 0; *at; at++) {
        if (*at == open) depth++;
        if (*at == close && --depth == 0) return at;
    }
    return NULL;
}
// The last name of a place in memory such as (*a.b)[i].c, and in `end` where the place ends; NULL when its end is no name.
static const char *last_name(const char *at, const char **end) {
    const char *name = NULL;
    if (*at == '(' && (at = close_of(at, '(', ')'))) at++;
    while (at) {
        size_t length = word_at(at);
        if (length) name = at, at += length;
        else if (*at == '.') at++;
        else if (at[0] == '-' && at[1] == '>') at += 2;
        else if (*at == '[' && (at = close_of(at, '[', ']'))) name = NULL, at++;
        else break;
    }
    if (!at) return NULL;
    *end = at;
    return name;
}

// How long "array<" is when that is here. Before 2026 browsers had one of their own.
static size_t array_at(const char *at) { return !strncmp(at, "array<", 6) ? 6 : !strncmp(at, "tint_array<", 11) ? 11 : 0; }

// Whether something points to the whole array of this name.
static int is_pointed_to(const char *text, const char *name) {
    size_t length = word_at(name);
    for (const char *at = text; length && (at = strchr(at, '&')); at++) {
        const char *end, *last = is_word(at[1]) || at[1] == '(' ? last_name(at + 1, &end) : NULL;
        if (last && (size_t)(end - last) == length && !memcmp(last, name, length)) return 1;
    }
    return 0;
}

// `T *name` in the place of every `array<T, N> *name`, and `T name[N]` in that of an `array<T, N> name` that something points to. Notes the
// names of both.
static int first_elements(const char *at, Text *out, Words *pointers, Words *arrays) {
    for (const char *text = at; *at;) {
        size_t kind = at == text || !is_word(at[-1]) ? array_at(at) : 0;
        const char *end = kind ? close_of(at + kind - 1, '<', '>') : NULL, *comma = NULL;
        int depth = 0;
        for (const char *in = at + kind; end && in < end; in++) {
            depth += (*in == '<' || *in == '(') - (*in == '>' || *in == ')');
            if (*in == ',' && !depth) comma = in;
        }
        if (!comma) {
            if (!put(out, at++, 1)) return 0;
            continue;
        }
        const char *next = end + 1;
        while (*next == ' ') next++;
        int is_pointer = *next == '*';
        const char *name = next + is_pointer;
        while (*name == ' ' || !strncmp(name, "const ", 6)) name += *name == ' ' ? 1 : 6;
        if (!is_pointer && !is_pointed_to(text, name)) {
            if (!put(out, at, (size_t)(end + 1 - at))) return 0;
            at = end + 1;
            continue;
        }
        if (!note(is_pointer ? pointers : arrays, name) || !put(out, at + kind, (size_t)(comma - at) - kind)) return 0;
        at = next;
        if (is_pointer) continue;
        const char *after = name + word_at(name), *value = after;
        if (!put(out, " ", 1) || !put(out, next, (size_t)(after - next)) || !put(out, "[", 1) || !put(out, comma + 1, (size_t)(end - comma - 1)) ||
            !put(out, "]", 1)) return 0;
        at = after;
        // Its value is a list then, without the kind in front.
        while (*value == ' ' || *value == '=') value++;
        if ((kind = array_at(value)) && (value = close_of(value + kind - 1, '<', '>')) && value[1] == '{') {
            if (!put(out, " = ", 3)) return 0;
            at = value + 1;
        }
    }
    return 1;
}
// `name[i]` in the place of `(*name)[i]`, and `&array[0]` in that of `&array`.
static int uses(const char *at, Text *out, const Words *pointers, const Words *arrays) {
    char before = '(';
    while (*at) {
        const char *end = at[0] == '(' && at[1] == '*' ? close_of(at, '(', ')') : NULL, *name = end, *next = end ? end + 1 : at;
        while (name && name > at && is_word(name[-1])) name--;
        while (*next == ' ') next++;
        if (end && *next == '[' && is_known(pointers, name, (size_t)(end - name))) {
            if (!put(out, at + 2, (size_t)(end - at - 2))) return 0;
            at = next;
            continue;
        }
        if (*at == '&' && (is_word(at[1]) || at[1] == '(') && strchr("(=,{", before) && (name = last_name(at + 1, &end)) && is_known(arrays, name, word_at(name))) {
            if (!put(out, at, (size_t)(end - at)) || !put(out, "[0]", 3)) return 0;
            at = end;
            continue;
        }
        if (*at != ' ') before = *at;
        if (!put(out, at++, 1)) return 0;
    }
    return 1;
}

// The text without pointers to arrays; NULL when there are none. The caller frees it.
static char *without_array_pointers(const char *text) {
    Words pointers = {0}, arrays = {0};
    Text first = {0}, second = {0};
    int is_done = first_elements(text, &first, &pointers, &arrays) && pointers.count && first.text && uses(first.text, &second, &pointers, &arrays);
    free(first.text), free(pointers.words), free(arrays.words);
    if (!is_done) free(second.text), second.text = NULL;
    return second.text;
}

// The text without the pointers that browsers write into a struct and never use: the compiler did not only refuse those, it ended the
// program. NULL when there are none. The caller frees it.
static char *without_unused_pointers(const char *text) {
    static const char member[] = "tint_member_";
    Text out = {0};
    const char *from = text;
    for (const char *at = text; (at = strstr(at, member)); at += word_at(at)) {
        size_t length = word_at(at);
        const char *line = at, *other = text;
        // Where its own line begins, or what is before it on the same one ends.
        while (line > text && !strchr("\n;{}", line[-1])) line--;
        if (at - line < 2 || at[-1] != ' ' || at[-2] != '*' || at[length] != ';') continue;
        while ((other = strstr(other, member)) && (other == at || word_at(other) != length || memcmp(other, at, length))) other += word_at(other);
        if (other) continue;
        if (!put(&out, from, (size_t)(line - from))) break;
        from = at + length + 1;
    }
    if (out.text && put(&out, from, strlen(from))) return out.text;
    free(out.text);
    return NULL;
}
