// What windows of programs for Mac expect from AppKit and the layer does in another way.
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
typedef struct { double x, y, width, height; } Rectangle;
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
static Rectangle rectangle(id object, const char *name) {
    return ((Rectangle (*)(id, SEL))objc_msgSend_stret)(object, sel_registerName(name));
}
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

__attribute__((objc_root_class)) @interface BarqKit @end
@implementation BarqKit
+ (void)load {
    keep_colors();
    add_methods();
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
    flush_before = (void (*)(id, SEL))replace("NSOpenGLContext", "flushBuffer", (IMP)flush_context);
    needs_before = (void (*)(id, SEL, BOOL))replace("NSView", "setNeedsDisplay:", (IMP)view_needs);
    needs_rect_before = (void (*)(id, SEL, Rectangle))replace("NSView", "setNeedsDisplayInRect:", (IMP)view_needs_rect);
}
@end
