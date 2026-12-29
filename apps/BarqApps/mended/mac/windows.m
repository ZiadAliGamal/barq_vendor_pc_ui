// What windows of programs for Mac expect from AppKit and the layer does in another way.
#include <dlfcn.h>
#include <emmintrin.h>
#include <stddef.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <objc/runtime.h>
#include <objc/message.h>

#define SEND(type, object, name) ((type (*)(id, SEL))objc_msgSend)(object, sel_registerName(name))

// macOS has one object for each of its named colors, and programs keep them without asking for that (all made with Qt do).
static void keep_colors(void) {
    Class colors = object_getClass((id)objc_getClass("NSColor"));
    unsigned count = 0;
    Method *methods = colors ? class_copyMethodList(colors, &count) : NULL;
    for (unsigned i = 0; i < count; i++) {
        const char *name = sel_getName(method_getName(methods[i]));
        size_t length = strlen(name);
        if (name[0] == '_' || length < 6 || (strcmp(name + length - 5, "Color") && strcmp(name + length - 6, "Colors"))) continue;
        SEL selector = method_getName(methods[i]);
        IMP before = method_getImplementation(methods[i]);
        __block id kept = nil;
        method_setImplementation(methods[i], imp_implementationWithBlock(^id(id self) {
            id fresh = kept ? nil : ((id (*)(id, SEL))before)(self, selector);
            if (fresh) kept = SEND(id, fresh, "retain");
            return kept;
        }));
    }
    free(methods);
}

// Methods that a class does not have yet. One that it has stays as it is.
static void add(const char *class, SEL selector, IMP method, const char *types) {
    Class found = objc_getClass(class);
    if (found && !class_getInstanceMethod(found, selector)) class_addMethod(found, selector, method, types);
}
static void add_to_class(const char *class, SEL selector, IMP method, const char *types) {
    Class found = objc_getClass(class);
    if (found && !class_getClassMethod(found, selector)) class_addMethod(object_getClass((id)found), selector, method, types);
}

// A drawing context knows its pixel format since macOS 10.10.
static char format_key;
static id (*context_before)(id, SEL, id, id);
static id context_init(id self, SEL selector, id format, id share) {
    self = context_before(self, selector, format, share);
    if (self) objc_setAssociatedObject(self, &format_key, format, OBJC_ASSOCIATION_RETAIN);
    return self;
}
static id context_format(id self, SEL selector) { return objc_getAssociatedObject(self, &format_key); }

static BOOL yes(id self, SEL selector) { return YES; }
// What never changes is its own copy.
static id same(id self, SEL selector, void *zone) { return SEND(id, self, "retain"); }

// What a key would give with other modifier keys held down.
static id characters_with(id self, SEL selector, unsigned long modifiers) {
    // With those that are held down it is what was typed: a shifted 1 is an exclamation mark, or another sign on another keyboard.
    const unsigned long kept = 0xFUL << 16, control = 1UL << 18;
    if (!((SEND(unsigned long, self, "modifierFlags") ^ modifiers) & kept) && !(modifiers & control)) return SEND(id, self, "characters");
    id text = SEND(id, self, "charactersIgnoringModifiers");
    return modifiers & (1UL << 16 | 1UL << 17) ? SEND(id, text, "uppercaseString") : SEND(id, text, "lowercaseString");
}

// The kinds of color that a screen can show: eight bits each for red, green and blue.
static const int *depths(id self, SEL selector) {
    static const int ours[] = {0x208, 0};
    return ours;
}

// Downloads that go on without their program: here they go on while it is open.
static id background_session(id self, SEL selector, id name) { return SEND(id, self, "defaultSessionConfiguration"); }

// A list to choose from that opens in any place of a window, as the lists on the pages of a browser do.
typedef struct { double x, y, width, height; } Rectangle;
static Rectangle rectangle(id object, const char *name) {
    return ((Rectangle (*)(id, SEL))objc_msgSend_stret)(object, sel_registerName(name));
}
static void attach_list(id self, SEL selector, Rectangle place, id view) {}
static void leave_list(id self, SEL selector) {}
static void open_list(id self, SEL selector, Rectangle place, id view) {
    id app = SEND(id, (id)objc_getClass("NSApplication"), "sharedApplication"), event = SEND(id, app, "currentEvent");
    BOOL is_chosen = ((BOOL (*)(id, SEL, id, Rectangle, id, BOOL))objc_msgSend)(
        self, sel_registerName("trackMouse:inRect:ofView:untilMouseUp:"), event, place, view, YES);
    id item = is_chosen ? SEND(id, self, "selectedItem") : nil;
    if (!item) return;
    SEL action = SEND(SEL, item, "action");
    id target = SEND(id, item, "target");
    ((BOOL (*)(id, SEL, SEL, id, id))objc_msgSend)(app, sel_registerName("sendAction:to:from:"), action ? action : SEND(SEL, self, "action"),
                                                   action && target ? target : SEND(id, self, "target"), action ? item : view);
}

// The view of a window that the mouse points at. Browsers change this for the frame around a window before they go to full screen, and end
// when it is not there or is the frame's own.
typedef struct { double x, y; } Point;
static id view_of_event(id self, SEL selector, id event) {
    Point at = ((Point (*)(id, SEL))objc_msgSend)(event, sel_registerName("locationInWindow"));
    id around = SEND(id, self, "superview");
    if (around) at = ((Point (*)(id, SEL, Point, id))objc_msgSend)(around, sel_registerName("convertPoint:fromView:"), at, nil);
    return ((id (*)(id, SEL, Point))objc_msgSend)(self, sel_registerName("hitTest:"), at);
}

// The three buttons of a window are of a class with another name here. Browsers in full screen make sure that they are what macOS has.
static BOOL is_kind(id self, SEL selector, Class asked) {
    for (Class class = object_getClass(self); class; class = class_getSuperclass(class))
        if (class == asked) return YES;
    return asked && asked == objc_getClass("_NSThemeWidget");
}

static void add_methods(void) {
    Method init = class_getInstanceMethod(objc_getClass("NSOpenGLContext"), sel_registerName("initWithFormat:shareContext:"));
    if (init && !class_getInstanceMethod(objc_getClass("NSOpenGLContext"), sel_registerName("pixelFormat"))) {
        context_before = (id (*)(id, SEL, id, id))method_setImplementation(init, (IMP)context_init);
        add("NSOpenGLContext", sel_registerName("pixelFormat"), (IMP)context_format, "@@:");
    }
    add("NSEvent", sel_registerName("charactersByApplyingModifiers:"), (IMP)characters_with, "@@:Q");
    add("NSEvent", sel_registerName("copyWithZone:"), (IMP)same, "@@:^v");
    add("NSScreen", sel_registerName("supportedWindowDepths"), (IMP)depths, "^i@:");
    add_to_class("NSURLSessionConfiguration", sel_registerName("backgroundSessionConfigurationWithIdentifier:"), (IMP)background_session, "@@:@");
    add_to_class("NSScreen", sel_registerName("screensHaveSeparateSpaces"), (IMP)yes, "c@:");
#define PLACE_AND_VIEW "v@:{CGRect={CGPoint=dd}{CGSize=dd}}@"
    add("NSPopUpButtonCell", sel_registerName("attachPopUpWithFrame:inView:"), (IMP)attach_list, PLACE_AND_VIEW);
    add("NSPopUpButtonCell", sel_registerName("performClickWithFrame:inView:"), (IMP)open_list, PLACE_AND_VIEW);
    add("NSPopUpButtonCell", sel_registerName("dismissPopUp"), (IMP)leave_list, "v@:");
    Class button = objc_getClass("NSStandardWindowButton");
    if (button) class_addMethod(button, sel_registerName("isKindOfClass:"), (IMP)is_kind, "c@:#");
    add("NSView", sel_registerName("_hitTestForEvent:"), (IMP)view_of_event, "@24@0:8@16");
}

// The lists that a program gets from these are its own on macOS: they stay as they are while it goes through them and adds or takes away
// windows and views. The layer gave its own lists out, and every program that did so ended: Chrome with the first letter in its address
// bar, when the list of suggestions opens there.
static void give_copies(void) {
    static const struct { const char *class, *list; } own[] = {
        {"NSWindow", "childWindows"}, {"NSWindow", "drawers"}, {"NSApplication", "windows"}, {"NSView", "subviews"}, {"CALayer", "sublayers"},
        {"NSDocument", "windowControllers"}, {"NSDocumentController", "documents"}, {"NSTabView", "tabViewItems"}, {"NSToolbar", "items"},
        {"NSTableView", "tableColumns"}, {"NSImage", "representations"}, {"NSMatrix", "cells"},
    };
    for (unsigned i = 0; i < sizeof(own) / sizeof(*own); i++) {
        Method method = class_getInstanceMethod(objc_getClass(own[i].class), sel_registerName(own[i].list));
        if (!method) continue;
        SEL name = method_getName(method);
        id (*before)(id, SEL) = (id (*)(id, SEL))method_getImplementation(method);
        method_setImplementation(method, imp_implementationWithBlock(^id(id self) {
            id list = before(self, name);
            return list ? SEND(id, SEND(id, list, "copy"), "autorelease") : nil;
        }));
    }
}

// What is in a window has the size of the window, whatever it says itself. The frame of windows without a title bar left that out: what is
// in them stayed as large as it was made, which is one point when a browser makes them. The list below the address bar, its bubbles and
// the small windows of many programs were there, but nobody saw them, and they caught the clicks.
typedef struct { double width, height; } Size;
static void (*resize_plain)(id, SEL, Size);
static void resize_content(id self, SEL selector, Size before) {
    resize_plain(self, selector, before);
    id window = SEND(id, self, "window"), content = window ? SEND(id, window, "contentView") : nil;
    if (!content || SEND(id, content, "superview") != self) return;
    Rectangle inside = ((Rectangle (*)(id, SEL, Rectangle, unsigned long))objc_msgSend_stret)((id)object_getClass(window),
        sel_registerName("contentRectForFrameRect:styleMask:"), rectangle(self, "bounds"), SEND(unsigned long, window, "styleMask"));
    ((void (*)(id, SEL, Rectangle))objc_msgSend)(content, sel_registerName("setFrame:"), inside);
}
static void fill_plain_frames(void) {
    SEL name = sel_registerName("resizeSubviewsWithOldSize:");
    Class plain = objc_getClass("NSNextStepFrame");
    Method every = class_getInstanceMethod(objc_getClass("NSView"), name);
    // A layer that does it has a method of its own there.
    if (!plain || !every || class_getInstanceMethod(plain, name) != every) return;
    resize_plain = (void (*)(id, SEL, Size))method_getImplementation(every);
    class_addMethod(plain, name, (IMP)resize_content, method_getTypeEncoding(every));
}

// The green button makes a window as large as the screen. A window here cannot say where it stands, only the desktop can, so one that made
// itself that large stood over the edge of the screen with its right and lower parts. So the desktop is asked to do it, and to undo it.
#define MAXIMIZE 9
#define RESTORE 10
static void (*zoom_before)(id, SEL, id);
static BOOL (*zoomed_before)(id, SEL);
static BOOL is_large(id platform) {
    Ivar large = platform ? class_getInstanceVariable(object_getClass(platform), "_maximized") : NULL;
    return large && *((BOOL *)platform + ivar_getOffset(large));
}
static BOOL window_is_zoomed(id self, SEL selector) { return is_large(SEND(id, self, "_platformWindow")) || zoomed_before(self, selector); }
static void window_zoom(id self, SEL selector, id sender) {
    id platform = SEND(id, self, "_platformWindow"), delegate = SEND(id, self, "delegate");
    void *(*ask)(void *, unsigned, const void *, unsigned, void *) = NULL;
    Method top = platform ? class_getInstanceMethod(object_getClass(platform), sel_registerName("toplevel")) : NULL;
    Dl_info its;
    // What sends it is in the part of the layer that the window's own class is from.
    if (top && dladdr((void *)method_getImplementation(top), &its) && its.dli_fname) {
        void *part = dlopen(its.dli_fname, RTLD_LAZY | RTLD_NOLOAD);
        if (part) *(void **)&ask = dlsym(part, "WaylandMarshal");
    }
    void *window = ask ? SEND(void *, platform, "toplevel") : NULL;
    if (!window) { zoom_before(self, selector, sender); return; }
    SEL may = sel_registerName("windowShouldZoom:toFrame:");
    if (delegate && class_getInstanceMethod(object_getClass(delegate), may) &&
        !((BOOL (*)(id, SEL, id, Rectangle))objc_msgSend)(delegate, may, self, rectangle(SEND(id, self, "screen"), "visibleFrame"))) return;
    void *nothing_more[1] = {NULL};
    ask(window, is_large(platform) ? RESTORE : MAXIMIZE, NULL, 0, nothing_more);
}

// A view that fills its layer by itself (displayLayer:) is asked for that whenever it needs to be drawn again.
static void ask_layer(id view) {
    SEL display = sel_registerName("displayLayer:");
    Method own = class_getInstanceMethod(object_getClass(view), display);
    if (!own || own == class_getInstanceMethod(objc_getClass("NSView"), display)) return;
    id layer = SEND(id, view, "layer");
    if (layer) SEND(void, layer, "setNeedsDisplay");
}
static void (*needs_before)(id, SEL, BOOL);
static void view_needs(id self, SEL selector, BOOL needs) {
    // One that is still being made is in no window yet, and has nothing to say about how it looks.
    if (needs && !SEND(id, self, "superview") && !SEND(id, self, "window")) return;
    needs_before(self, selector, needs);
    if (needs) ask_layer(self);
}
static void (*needs_rect_before)(id, SEL, Rectangle);
static void view_needs_rect(id self, SEL selector, Rectangle rect) {
    needs_rect_before(self, selector, rect);
    ask_layer(self);
}
static IMP replace(const char *class, const char *selector, IMP method) {
    Method found = class_getInstanceMethod(objc_getClass(class), sel_registerName(selector));
    return found ? method_setImplementation(found, method) : NULL;
}

// On macOS another process puts the layers on the screen. Here it happens inside of the program, with a drawing context of the layer's
// own. The program has to find its own context in use, afterwards and also when a layer asks it for new contents in the middle of that.
extern void *CGLGetCurrentContext(void);
extern int CGLSetCurrentContext(void *context);
static _Thread_local void *programs_context;
static _Thread_local int depth;
static void use(void *context) { if (CGLGetCurrentContext() != context) CGLSetCurrentContext(context); }
static void wrap(const char *class, const char *selector, void *(^around)(void *(^)(void))) {
    Method method = class_getInstanceMethod(objc_getClass(class), sel_registerName(selector));
    if (!method) return;
    SEL name = method_getName(method);
    IMP before = method_getImplementation(method);
    around = ((id (*)(id, SEL))objc_msgSend)((id)around, sel_registerName("copy"));
    method_setImplementation(method, imp_implementationWithBlock(^void *(id self, void *argument) {
        return around(^void *(void) { return ((void *(*)(id, SEL, void *))before)(self, name, argument); });
    }));
}
static void keep_contexts(void) {
    const char *drawing[] = {"render", "renderLayer:", "renderLayerTree:", "renderPendingPresents", "flush", "timer:", "updateDrawable",
                             "setSubwindow:", "invalidate", "setLayer:"};
    for (unsigned i = 0; i < sizeof(drawing) / sizeof(*drawing); i++)
        wrap("CALayerContext", drawing[i], ^void *(void *(^draw)(void)) {
            void *context = CGLGetCurrentContext();
            if (depth++ == 0) programs_context = context;
            void *result = draw();
            depth--;
            use(context);
            return result;
        });
    const char *asking[] = {"display", "layoutSublayers"};
    for (unsigned i = 0; i < sizeof(asking) / sizeof(*asking); i++)
        wrap("CALayer", asking[i], ^void *(void *(^ask)(void)) {
            if (!depth) return ask();
            void *layers = CGLGetCurrentContext();
            int inside = depth;
            use(programs_context);
            depth = 0;
            void *result = ask();
            depth = inside;
            use(layers);
            return result;
        });
}

// A drawing context looks at its view when it gets it, which is often before the view is shown and before the window has its title bar.
// So it looks again whenever something about that has changed.
typedef struct { Rectangle view, window; id shown; } Place;
static char place_key;
static void (*flush_before)(id, SEL);
static void flush_context(id self, SEL selector) {
    id view = SEND(id, self, "view"), window = view ? SEND(id, view, "window") : nil;
    if (window) {
        Rectangle bounds = rectangle(view, "bounds");
        Place now = {((Rectangle (*)(id, SEL, Rectangle, id))objc_msgSend_stret)(view, sel_registerName("convertRect:toView:"), bounds, nil),
                     rectangle(window, "frame"), SEND(BOOL, view, "isHidden") ? nil : view};
        now.window.x = now.window.y = 0;
        id last = objc_getAssociatedObject(self, &place_key);
        const void *bytes = last ? SEND(const void *, last, "bytes") : NULL;
        if (!bytes || memcmp(bytes, &now, sizeof(now))) {
            id kept = ((id (*)(id, SEL, const void *, unsigned long))objc_msgSend)((id)objc_getClass("NSData"), sel_registerName("dataWithBytes:length:"), &now, sizeof(now));
            objc_setAssociatedObject(self, &place_key, kept, OBJC_ASSOCIATION_RETAIN);
            SEND(void, self, "updateViewParameters");
        }
    }
    flush_before(self, selector);
}

// A window notes the views whose areas for the mouse pointer have to be made again, and does that a moment later. A view that is gone by
// then ended the program (all made with SDL, such as many games). So the list keeps its views until it is done with them.
typedef const struct __CFSet *CFSetRef;
typedef struct { long version; const void *(*retain)(void *, const void *); void (*release)(void *, const void *); void *text, *equal, *hash; } SetCallBacks;
extern CFSetRef CFSetCreateMutable(void *allocator, long capacity, const SetCallBacks *callbacks);
extern void CFSetAddValue(CFSetRef set, const void *value), CFRelease(const void *object);
extern id objc_initWeakOrNil(id *place, id object);
extern void objc_destroyWeak(id *place);
static const void *keep_view(void *allocator, const void *view) { return SEND(const void *, (id)view, "retain"); }
static void leave_view(void *allocator, const void *view) { SEND(void, (id)view, "release"); }
static void (*invalidate_before)(id, SEL, id);
static ptrdiff_t noted;
static void invalidate_rects(id self, SEL selector, id view) {
    static const SetCallBacks keeping = {0, keep_view, leave_view, NULL, NULL, NULL};
    id place = nil;
    // One that is on its way out cannot be kept, and needs no pointer any more.
    BOOL is_leaving = view && !objc_initWeakOrNil(&place, view);
    if (view && !is_leaving) objc_destroyWeak(&place);
    if (is_leaving) return;
    CFSetRef *views = (CFSetRef *)((char *)self + noted), before = *views;
    invalidate_before(self, selector, view);
    if (before || !*views) return;
    CFSetRef kept = CFSetCreateMutable(NULL, 0, &keeping);
    CFSetAddValue(kept, view);
    CFRelease(*views);
    *views = kept;
}

// The pictures of a film come as brightness and color apart (4:2:0, eight or ten bits). The layer shows nothing for those, so films were
// empty places in browsers that draw with the graphics chip. They get the kind of picture that it does show.
#include <pthread.h>
#include <stdint.h>
#include <mach-o/dyld.h>
typedef struct __IOSurface *Surface;
static struct {
    unsigned long (*type)(void);
    uint32_t (*format)(Surface);
    int (*lock)(Surface, uint32_t, uint32_t *), (*unlock)(Surface, uint32_t, uint32_t *);
    uint8_t *(*plane)(Surface, size_t), *(*base)(Surface);
    size_t (*pitch)(Surface, size_t), (*row)(Surface), (*width)(Surface), (*height)(Surface);
    Surface (*create)(const void *);
    unsigned char (*in_use)(Surface);
    unsigned long (*type_of)(const void *);
} surfaces;
// Some of them come with a library that a program may load later: after each new one this looks again.
static BOOL find_surfaces(void) {
    enum { ALL_ARE_HERE = -1 };
    static pthread_mutex_t one_at_a_time = PTHREAD_MUTEX_INITIALIZER;
    static int looked_at;  // how many libraries there were
    int count = (int)_dyld_image_count(), before = __atomic_load_n(&looked_at, __ATOMIC_ACQUIRE);
    if (before == ALL_ARE_HERE || before == count) return before == ALL_ARE_HERE;
    void **places[] = {(void **)&surfaces.type, (void **)&surfaces.format, (void **)&surfaces.lock, (void **)&surfaces.unlock, (void **)&surfaces.plane,
                       (void **)&surfaces.base, (void **)&surfaces.pitch, (void **)&surfaces.row, (void **)&surfaces.width, (void **)&surfaces.height,
                       (void **)&surfaces.create, (void **)&surfaces.in_use, (void **)&surfaces.type_of};
    const char *names[] = {"IOSurfaceGetTypeID", "IOSurfaceGetPixelFormat", "IOSurfaceLock", "IOSurfaceUnlock", "IOSurfaceGetBaseAddressOfPlane",
                           "IOSurfaceGetBaseAddress", "IOSurfaceGetBytesPerRowOfPlane", "IOSurfaceGetBytesPerRow", "IOSurfaceGetWidth", "IOSurfaceGetHeight",
                           "IOSurfaceCreate", "IOSurfaceIsInUse", "CFGetTypeID"};
    pthread_mutex_lock(&one_at_a_time);
    BOOL are_here = YES;
    for (unsigned i = 0; i < sizeof(names) / sizeof(*names); i++)
        if (!(*places[i] = dlsym(RTLD_DEFAULT, names[i]))) are_here = NO;
    __atomic_store_n(&looked_at, are_here ? ALL_ARE_HERE : count, __ATOMIC_RELEASE);
    pthread_mutex_unlock(&one_at_a_time);
    return are_here;
}

static Surface new_surface(size_t width, size_t height) {
    id numbers = SEND(id, SEND(id, (id)objc_getClass("NSMutableDictionary"), "alloc"), "init");
    const struct { const void *name; long value; } words[] = {
        {__builtin___CFStringMakeConstantString("IOSurfaceWidth"), (long)width}, {__builtin___CFStringMakeConstantString("IOSurfaceHeight"), (long)height},
        {__builtin___CFStringMakeConstantString("IOSurfaceBytesPerElement"), 4}, {__builtin___CFStringMakeConstantString("IOSurfacePixelFormat"), 'BGRA'},
        {__builtin___CFStringMakeConstantString("IOSurfaceBytesPerRow"), (long)((width * 4 + 255) & ~255UL)},
    };
    for (unsigned i = 0; i < sizeof(words) / sizeof(*words); i++) {
        id number = ((id (*)(id, SEL, long))objc_msgSend)((id)objc_getClass("NSNumber"), sel_registerName("numberWithLong:"), words[i].value);
        ((void (*)(id, SEL, id, const void *))objc_msgSend)(numbers, sel_registerName("setObject:forKey:"), number, words[i].name);
    }
    Surface made = surfaces.create(numbers);
    SEND(void, numbers, "release");
    return made;
}

static inline uint8_t byte_of(int value) { value >>= 13; return (uint8_t)(value < 0 ? 0 : value > 255 ? 255 : value); }
// One row; `step` is 1 for eight bits and 2 for ten, whose upper eight are in the second byte.
static void make_row(uint32_t *restrict to, const uint8_t *restrict light, const uint8_t *restrict color, size_t width, int step, BOOL is_full, BOOL is_small) {
    // What the standards for small (BT.601) and large pictures (BT.709) say, times 2^13.
    const int black = is_full ? 0 : 16, bright = is_full ? 8192 : 9539, blue = is_small ? (is_full ? 14516 : 16525) : (is_full ? 15201 : 17305);
    const int red = is_small ? (is_full ? 11485 : 13075) : (is_full ? 12901 : 14686);
    const int green_u = is_small ? (is_full ? 2819 : 3209) : (is_full ? 1535 : 1747), green_v = is_small ? (is_full ? 5850 : 6660) : (is_full ? 3835 : 4366);
    size_t x = 0;
    // Eight points at a time, with what every processor of a Mac has; [pair] is a * [first] + b * [second] for each point.
    const __m128i none = _mm_setzero_si128(), half = _mm_set1_epi32(4096), middle = _mm_set1_epi16(128), dark = _mm_set1_epi16((short)black), full = _mm_set1_epi16(255);
    #define FACTORS(first, second) _mm_set1_epi32((int)((uint32_t)(uint16_t)(first) | (uint32_t)(uint16_t)(second) << 16))
    #define PAIRS(a, b, factors) _mm_madd_epi16(_mm_unpacklo_epi16(a, b), factors), _mm_madd_epi16(_mm_unpackhi_epi16(a, b), factors)
    const __m128i for_red = FACTORS(bright, red), for_blue = FACTORS(bright, blue), for_green = FACTORS(bright, -green_u), more_green = FACTORS(-green_v, 4096);
    const __m128i one = _mm_set1_epi16(1);
    for (; x + 8 <= width; x += 8) {
        __m128i y, c;
        if (step == 1) {
            y = _mm_unpacklo_epi8(_mm_loadl_epi64((const __m128i *)(light + x)), none);
            c = _mm_unpacklo_epi8(_mm_loadl_epi64((const __m128i *)(color + x)), none);
        } else {
            y = _mm_srli_epi16(_mm_loadu_si128((const __m128i *)(light + 2 * x)), 8);
            c = _mm_srli_epi16(_mm_loadu_si128((const __m128i *)(color + 2 * x)), 8);
        }
        y = _mm_sub_epi16(y, dark), c = _mm_sub_epi16(c, middle);
        const __m128i u = _mm_shufflehi_epi16(_mm_shufflelo_epi16(c, 0xA0), 0xA0), v = _mm_shufflehi_epi16(_mm_shufflelo_epi16(c, 0xF5), 0xF5);
        const __m128i yv0 = _mm_unpacklo_epi16(y, v), yv1 = _mm_unpackhi_epi16(y, v), yu0 = _mm_unpacklo_epi16(y, u), yu1 = _mm_unpackhi_epi16(y, u);
        const __m128i v0 = _mm_unpacklo_epi16(v, one), v1 = _mm_unpackhi_epi16(v, one);
        #define POINTS(low, high) _mm_packs_epi32(_mm_srai_epi32(low, 13), _mm_srai_epi32(high, 13))
        const __m128i r = POINTS(_mm_add_epi32(_mm_madd_epi16(yv0, for_red), half), _mm_add_epi32(_mm_madd_epi16(yv1, for_red), half));
        const __m128i b = POINTS(_mm_add_epi32(_mm_madd_epi16(yu0, for_blue), half), _mm_add_epi32(_mm_madd_epi16(yu1, for_blue), half));
        const __m128i g = POINTS(_mm_add_epi32(_mm_madd_epi16(yu0, for_green), _mm_madd_epi16(v0, more_green)), _mm_add_epi32(_mm_madd_epi16(yu1, for_green), _mm_madd_epi16(v1, more_green)));
        const __m128i bg = _mm_unpacklo_epi8(_mm_packus_epi16(b, b), _mm_packus_epi16(g, g)), ra = _mm_unpacklo_epi8(_mm_packus_epi16(r, r), _mm_packus_epi16(full, full));
        _mm_storeu_si128((__m128i *)(to + x), _mm_unpacklo_epi16(bg, ra));
        _mm_storeu_si128((__m128i *)(to + x + 4), _mm_unpackhi_epi16(bg, ra));
    }
    light += step - 1, color += step - 1;
    for (; x < width; x++) {
        int y = (light[x * step] - black) * bright + 4096, u = color[(x & ~1UL) * step] - 128, v = color[(x | 1UL) * step] - 128;
        to[x] = 0xFF000000u | (uint32_t)byte_of(y + red * v) << 16 | (uint32_t)byte_of(y - green_u * u - green_v * v) << 8 | byte_of(y + blue * u);
    }
}

static char pool_key;
enum { MOST_PICTURES = 8 };  // of one layer; a film in 4K needs 33 MB for each
// The picture itself, or a new one of the kind that can be shown. Each layer keeps a few of them for its next pictures. When all are still
// on their way to the screen, or one cannot be written, the picture before it stays for that moment.
static id shown_picture(id layer, id contents) {
    if (!contents || !find_surfaces() || surfaces.type_of(contents) != surfaces.type()) return contents;
    Surface film = (Surface)contents;
    uint32_t format = surfaces.format(film);
    BOOL is_ten = format == 'x420' || format == 'xf20', is_full = format == '420f' || format == 'xf20';
    if (!is_ten && !is_full && format != '420v') return contents;
    size_t width = surfaces.width(film), height = surfaces.height(film);
    id pool = objc_getAssociatedObject(layer, &pool_key);
    if (!pool) {
        pool = SEND(id, SEND(id, (id)objc_getClass("NSMutableArray"), "alloc"), "init");
        objc_setAssociatedObject(layer, &pool_key, pool, OBJC_ASSOCIATION_RETAIN);
        SEND(void, pool, "release");
    }
    Surface to = NULL;
    for (unsigned long i = SEND(unsigned long, pool, "count"); i-- > 0;) {
        Surface kept = ((Surface (*)(id, SEL, unsigned long))objc_msgSend)(pool, sel_registerName("objectAtIndex:"), i);
        if (surfaces.width(kept) != width || surfaces.height(kept) != height)
            ((void (*)(id, SEL, unsigned long))objc_msgSend)(pool, sel_registerName("removeObjectAtIndex:"), i);
        else if (!surfaces.in_use(kept)) to = kept;
    }
    if (!to) {
        if (SEND(unsigned long, pool, "count") >= MOST_PICTURES) return SEND(id, layer, "contents");
        if (!(to = new_surface(width, height))) return contents;
        ((void (*)(id, SEL, id))objc_msgSend)(pool, sel_registerName("addObject:"), (id)to);
        SEND(void, (id)to, "release");
    }
    if (surfaces.lock(film, 1, NULL)) return contents;
    BOOL is_ours = !surfaces.lock(to, 0, NULL);
    if (is_ours) {
        for (size_t y = 0; y < height; y++)
            make_row((uint32_t *)(surfaces.base(to) + y * surfaces.row(to)), surfaces.plane(film, 0) + y * surfaces.pitch(film, 0),
                     surfaces.plane(film, 1) + y / 2 * surfaces.pitch(film, 1), width, is_ten ? 2 : 1, is_full, height < 720);
        surfaces.unlock(to, 0, NULL);
    }
    surfaces.unlock(film, 1, NULL);
    return is_ours ? (id)to : SEND(id, layer, "contents");
}
static void (*contents_before)(id, SEL, id);
static void set_contents(id self, SEL selector, id contents) { contents_before(self, selector, shown_picture(self, contents)); }

// In full screen the three buttons of a window are only there while the pointer is at the top, as on macOS: they were in front of films.
#define IS_FULL (1UL << 14)
#define POINTER_MOVED (1UL << 5)
static void show_buttons(id window, BOOL are_shown) {
    for (long i = 0; i < 3; i++) {
        id button = ((id (*)(id, SEL, long))objc_msgSend)(window, sel_registerName("standardWindowButton:"), i);
        if (button && SEND(BOOL, button, "isHidden") == are_shown)
            ((void (*)(id, SEL, BOOL))objc_msgSend)(button, sel_registerName("setHidden:"), !are_shown);
    }
}
static void (*full_before)(id, SEL, id, BOOL);
static void window_full(id self, SEL selector, id platform, BOOL is_full) {
    static id watching;
    full_before(self, selector, platform, is_full);
    is_full = (SEND(unsigned long, self, "styleMask") & IS_FULL) != 0;
    show_buttons(self, !is_full);
    if (!is_full || watching) return;
    watching = ((id (*)(id, SEL, unsigned long, id))objc_msgSend)((id)objc_getClass("NSEvent"),
        sel_registerName("addLocalMonitorForEventsMatchingMask:handler:"), POINTER_MOVED, (id)^id(id event) {
            id window = SEND(id, event, "window");
            if (window && SEND(unsigned long, window, "styleMask") & IS_FULL)
                show_buttons(window, ((Point (*)(id, SEL))objc_msgSend)(event, sel_registerName("locationInWindow")).y > rectangle(window, "frame").height - 40);
            return event;
        });
    watching = SEND(id, watching, "retain");
}

// A method that the layer does not have ended the program. Now it does nothing, says that nothing is the answer, and the program goes on.
static struct { void *object; double number; } nothing(void) { return (typeof(nothing())){NULL, 0}; }
static void (*unknown_before[2])(id, SEL, SEL);
static void unknown(id self, SEL selector, SEL asked) {
    Class class = object_getClass(self);
    BOOL of_class = class_isMetaClass(class);
    // One that it does have calls this to say that only its heirs have it.
    if (class_getInstanceMethod(class, asked)) return unknown_before[of_class](self, selector, asked);
    fprintf(stderr, "%c[%s %s] is not there yet\n", of_class ? '+' : '-', class_getName(class), sel_getName(asked));
    class_addMethod(class, asked, (IMP)nothing, "@@:");
}

// Browsers change the menu of services that other programs offer, of which there are none here.
@interface NSObject @end
@interface _NSServiceEntry : NSObject @end
@implementation _NSServiceEntry
- (id)bundleIdentifier { return nil; }
@end
@interface _NSServicesMenuUpdater : NSObject @end
@implementation _NSServicesMenuUpdater
- (void)populateMenu:(id)menu withServiceEntries:(id)entries forDisplay:(BOOL)display {}
- (void)plugMenu:(id)menu intoMenu:(id)parent {}
@end

// Classes that programs are linked to, so that they do not start without them: the frame around a window and the small help texts, which
// the layer makes in another way, and the wish of a headset's button to play faster.
#define SHOW __attribute__((visibility("default")))
@interface NSView : NSObject @end
SHOW @interface NSFrameView : NSView @end
@implementation NSFrameView @end
SHOW @interface NSToolTipManager : NSObject @end
@implementation NSToolTipManager
+ (id)sharedToolTipManager {
    static id manager;
    if (!manager) manager = ((id (*)(id, SEL))objc_msgSend)((id)self, sel_registerName("new"));
    return manager;
}
@end
SHOW @interface MPChangePlaybackRateCommandEvent : NSObject
@property(nonatomic, readonly) float playbackRate;
@end
@implementation MPChangePlaybackRateCommandEvent
- (float)playbackRate { return 1; }
@end

__attribute__((objc_root_class)) @interface BarqKit @end
@implementation BarqKit
+ (void)load {
    keep_colors();
    add_methods();
    give_copies();
    fill_plain_frames();
    keep_contexts();
    SEL name = sel_registerName("doesNotRecognizeSelector:");
    Method methods[] = {class_getInstanceMethod(objc_getClass("NSObject"), name), class_getClassMethod(objc_getClass("NSObject"), name)};
    for (int i = 0; i < 2; i++)
        if (methods[i]) unknown_before[i] = (void (*)(id, SEL, SEL))method_setImplementation(methods[i], (IMP)unknown);
    Ivar list = class_getInstanceVariable(objc_getClass("NSWindow"), "_cursorRectRoots");
    if (list) {
        noted = ivar_getOffset(list);
        invalidate_before = (void (*)(id, SEL, id))replace("NSWindow", "invalidateCursorRectsForView:", (IMP)invalidate_rects);
    }
    contents_before = (void (*)(id, SEL, id))replace("CALayer", "setContents:", (IMP)set_contents);
    zoom_before = (void (*)(id, SEL, id))replace("NSWindow", "zoom:", (IMP)window_zoom);
    zoomed_before = (BOOL (*)(id, SEL))replace("NSWindow", "isZoomed", (IMP)window_is_zoomed);
    full_before = (void (*)(id, SEL, id, BOOL))replace("NSWindow", "platformWindow:didChangeFullScreen:", (IMP)window_full);
    flush_before = (void (*)(id, SEL))replace("NSOpenGLContext", "flushBuffer", (IMP)flush_context);
    needs_before = (void (*)(id, SEL, BOOL))replace("NSView", "setNeedsDisplay:", (IMP)view_needs);
    needs_rect_before = (void (*)(id, SEL, Rectangle))replace("NSView", "setNeedsDisplayInRect:", (IMP)view_needs_rect);
}
@end
