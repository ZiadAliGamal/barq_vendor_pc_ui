/* The 3D test: 150 rings of 2,304 triangles each, lit for every pixel, into a picture of 1280 x 720 that nobody sees. And whether
 * OpenGL, Vulkan and DirectX are there, drawn by the graphics card ("yes") or by the processor ("slow"). */

enum { VERTEX = 0x8B31, FRAGMENT = 0x8B30, BUFFER = 0x8892, INDICES = 0x8893, FRAME = 0x8D40, STORE = 0x8D41, FLOATS = 0x1406, SHORTS = 0x1403, RGBA = 0x1908, BYTES = 0x1401 };
enum { ROUND = 48, THICK = 24, RINGS = 150, WIDTH_3D = 1280, HEIGHT_3D = 720 };

#ifdef _WIN32
#define GLAPI __stdcall
#else
#define GLAPI
#endif

#define FUNCTIONS(F) \
    F(const char *, GetString, (unsigned)) F(void, Viewport, (int, int, int, int)) F(void, ClearColor, (float, float, float, float)) F(void, Clear, (unsigned)) \
    F(void, Enable, (unsigned)) F(void, ReadPixels, (int, int, int, int, unsigned, unsigned, void *)) F(void, DrawElements, (unsigned, int, unsigned, const void *)) \
    F(void, TexImage2D, (unsigned, int, int, int, int, int, unsigned, unsigned, const void *)) F(void, GenTextures, (int, unsigned *)) \
    F(void, BindTexture, (unsigned, unsigned)) F(void, TexParameteri, (unsigned, unsigned, int)) F(unsigned, GetError, (void)) \
    F(unsigned, CreateShader, (unsigned)) F(void, ShaderSource, (unsigned, int, const char *const *, const int *)) F(void, CompileShader, (unsigned)) \
    F(unsigned, CreateProgram, (void)) F(void, AttachShader, (unsigned, unsigned)) F(void, LinkProgram, (unsigned)) F(void, UseProgram, (unsigned)) \
    F(void, GetProgramiv, (unsigned, unsigned, int *)) F(int, GetUniformLocation, (unsigned, const char *)) F(void, BindAttribLocation, (unsigned, unsigned, const char *)) \
    F(void, UniformMatrix4fv, (int, int, unsigned char, const float *)) F(void, Uniform3f, (int, float, float, float)) \
    F(void, GenBuffers, (int, unsigned *)) F(void, BindBuffer, (unsigned, unsigned)) F(void, BufferData, (unsigned, intptr_t, const void *, unsigned)) \
    F(void, VertexAttribPointer, (unsigned, int, unsigned, unsigned char, int, const void *)) F(void, EnableVertexAttribArray, (unsigned)) \
    F(void, GenFramebuffers, (int, unsigned *)) F(void, BindFramebuffer, (unsigned, unsigned)) F(void, FramebufferTexture2D, (unsigned, unsigned, unsigned, unsigned, int)) \
    F(void, GenRenderbuffers, (int, unsigned *)) F(void, BindRenderbuffer, (unsigned, unsigned)) F(void, RenderbufferStorage, (unsigned, unsigned, int, int)) \
    F(void, FramebufferRenderbuffer, (unsigned, unsigned, unsigned, unsigned)) F(unsigned, CheckFramebufferStatus, (unsigned))

#define DECLARE(type, name, takes) static type (GLAPI *gl##name) takes;
FUNCTIONS(DECLARE)

/* A context to draw with, without a window; where its functions are. */
#if defined _WIN32
static void *gl_library;
static void *GLAPI find_gl(const char *name) {
    void *(GLAPI *find)(const char *) = symbol(gl_library, "wglGetProcAddress"), *it = find(name);
    return it && (intptr_t)it != -1 && (uintptr_t)it > 3 ? it : symbol(gl_library, name);
}
static int open_gl(void) {
    gl_library = library("opengl32.dll");
    HGLRC (WINAPI *make)(HDC) = symbol(gl_library, "wglCreateContext");
    BOOL (WINAPI *use)(HDC, HGLRC) = symbol(gl_library, "wglMakeCurrent");
    PIXELFORMATDESCRIPTOR format = {.nSize = sizeof format, .nVersion = 1, .dwFlags = PFD_DRAW_TO_WINDOW | PFD_SUPPORT_OPENGL, .cColorBits = 24};
    HWND window = CreateWindowA("STATIC", "", WS_POPUP, 0, 0, 16, 16, NULL, NULL, NULL, NULL);
    HDC screen = GetDC(window);
    HGLRC context;
    return make && use && SetPixelFormat(screen, ChoosePixelFormat(screen, &format), &format) && (context = make(screen)) && use(screen, context);
}
#elif defined __APPLE__
static void *gl_library;
static void *find_gl(const char *name) { return symbol(gl_library, name); }
static int open_gl(void) {
    gl_library = library("/System/Library/Frameworks/OpenGL.framework/OpenGL");
    int (*choose)(const int *, void **, int *) = symbol(gl_library, "CGLChoosePixelFormat"), (*make)(void *, void *, void **) = symbol(gl_library, "CGLCreateContext");
    int (*use)(void *) = symbol(gl_library, "CGLSetCurrentContext"), wanted[] = {8, 24, 0}, count = 0;
    void *format = NULL, *context = NULL;
    return choose && make && use && !choose(wanted, &format, &count) && format && !make(format, NULL, &context) && !use(context);
}
#else
static void *(*egl_find)(const char *), *gl_library;
static void *find_gl(const char *name) {
    void *it = symbol(gl_library, name);
    return it ? it : egl_find(name);
}
static int open_gl(void) {
#ifdef __ANDROID__
    void *egl = library("libEGL.so");
    gl_library = library("libGLESv2.so");
#else
    void *egl = library("libEGL.so.1");
    gl_library = library("libGLESv2.so.2");
#endif
    egl_find = symbol(egl, "eglGetProcAddress");
    void *(*of_platform)(unsigned, void *, const int *) = symbol(egl, "eglGetPlatformDisplay"), *(*of_default)(void *) = symbol(egl, "eglGetDisplay"), *display = NULL;
    unsigned (*begin)(void *, int *, int *) = symbol(egl, "eglInitialize"), (*bind)(unsigned) = symbol(egl, "eglBindAPI");
    unsigned (*choose)(void *, const int *, void **, int, int *) = symbol(egl, "eglChooseConfig"), (*use)(void *, void *, void *, void *) = symbol(egl, "eglMakeCurrent");
    void *(*make)(void *, void *, void *, const int *) = symbol(egl, "eglCreateContext"), *(*surface)(void *, void *, const int *) = symbol(egl, "eglCreatePbufferSurface");
    int major, minor, count = 0, wanted[] = {0x3033, 1, 0x3040, 4, 0x3024, 8, 0x3038}, version[] = {0x3098, 2, 0x3038}, size[] = {0x3057, 16, 0x3056, 16, 0x3038};
    void *config = NULL, *context, *small;
    if (!egl_find || !of_default || !begin || !bind || !choose || !use || !make || !surface) return 0;
#ifndef __ANDROID__
    if (of_platform) display = of_platform(0x31DD, NULL, NULL); /* the graphics card itself, whatever shows the windows */
    if (display && !begin(display, &major, &minor)) display = NULL;
#endif
    (void)of_platform;
    if (!display) display = of_default(NULL);
    return display && begin(display, &major, &minor) && bind(0x30A0) && choose(display, wanted, &config, 1, &count) && count &&
        (context = make(display, config, NULL, version)) && (small = surface(display, config, size)) && use(display, small, small, context);
}
#endif

static int is_software(const char *name) {
    static const char *const names[] = {"llvmpipe", "softpipe", "swrast", "SwiftShader", "GDI Generic", "lavapipe", "Software"};
    for (size_t i = 0; i < sizeof names / sizeof *names; i++) if (strstr(name, names[i])) return 1;
    return 0;
}

static int has_gl(void) {
    static int answer = -1;
    if (answer >= 0) return answer;
    if (!open_gl()) return answer = 0;
#define LOOK(type, name, takes) if (!(*(void **)&gl##name = find_gl("gl" #name))) return answer = 0;
    FUNCTIONS(LOOK)
    return answer = glGetString(0x1F01) != NULL;
}

#ifdef _WIN32
#include <d3d11.h>
#include <d3d9.h>

static int directx_11(void) {
    HRESULT (WINAPI *make)(void *, int, void *, unsigned, void *, unsigned, unsigned, void *, void *, void *) = symbol(library("d3d11.dll"), "D3D11CreateDevice");
    ID3D11Device *device = NULL;
    return make && SUCCEEDED(make(NULL, D3D_DRIVER_TYPE_HARDWARE, NULL, 0, NULL, 0, D3D11_SDK_VERSION, &device, NULL, NULL));
}
/* DirectX draws through Vulkan or OpenGL, so [here] is how fast these are. */
static void directx_works(const char *here) {
    static const GUID device_12 = {0x189819f1, 0x1db6, 0x4b57, {0xbe, 0x54, 0x18, 0x21, 0x33, 0x9b, 0x85, 0xf7}};
    IDirect3D9 *(WINAPI *nine)(UINT) = symbol(library("d3d9.dll"), "Direct3DCreate9");
    HRESULT (WINAPI *twelve)(void *, int, const GUID *, void **) = symbol(library("d3d12.dll"), "D3D12CreateDevice");
    IDirect3D9 *first = nine ? nine(D3D_SDK_VERSION) : NULL;
    say_word("directx9", first && IDirect3D9_GetAdapterCount(first) ? here : "no");
    say_word("directx11", directx_11() ? here : "no");
    say_word("directx12", twelve && SUCCEEDED(twelve(NULL, D3D_FEATURE_LEVEL_11_0, &device_12, NULL)) ? here : "no");
}
#endif

static const char *vulkan(void) {
#if defined _WIN32
    void *it = library("vulkan-1.dll");
#elif defined __ANDROID__
    void *it = library("libvulkan.so");
#elif defined __APPLE__
    void *it = NULL;
#else
    void *it = library("libvulkan.so.1");
#endif
    int (GLAPI *make)(const void *, void *, void **) = symbol(it, "vkCreateInstance"), (GLAPI *list)(void *, uint32_t *, void **) = symbol(it, "vkEnumeratePhysicalDevices");
    void (GLAPI *about)(void *, void *) = symbol(it, "vkGetPhysicalDeviceProperties");
    const char *answer = "no";
    uint64_t wanted[8] = {1};
    uint32_t count = 8;
    void *instance = NULL, *cards[8];
    if (!make || !list || !about || make(wanted, NULL, &instance) || list(instance, &count, cards) < 0) return answer;
    for (uint32_t i = 0; i < count; i++) {
        uint32_t card[512] = {0};
        about(cards[i], card);
        if (card[4] == 4) answer = "slow"; /* the processor */
        else return "yes";
    }
    return answer;
}

static void graphics_works(void) {
    const char *opengl = !has_gl() ? "no" : is_software(glGetString(0x1F01)) ? "slow" : "yes";
    say_word("opengl", opengl);
#ifndef __APPLE__
    const char *with_vulkan = vulkan();
    say_word("vulkan", with_vulkan);
#endif
#ifdef _WIN32
    directx_works(!strcmp(opengl, "yes") || !strcmp(with_vulkan, "yes") ? "yes" : "slow");
#endif
}

/* ---- the test ---- */

static const char vertex_source[] =
    "attribute vec3 place; attribute vec3 side; uniform mat4 view; varying vec3 normal; varying vec3 at;"
    "void main() { normal = side; at = place; gl_Position = view * vec4(place, 1.0); }";
static const char fragment_source[] =
    "varying vec3 normal; varying vec3 at; uniform vec3 color;"
    "void main() { vec3 n = normalize(normal); vec3 light = normalize(vec3(0.4, 0.7, 0.6)); float shine = pow(max(dot(reflect(-light, n), vec3(0.0, 0.0, 1.0)), 0.0), 24.0);"
    "  float waves = 0.8 + 0.2 * sin(at.x * 40.0) * sin(at.y * 40.0); gl_FragColor = vec4(color * waves * (0.25 + 0.75 * max(dot(n, light), 0.0)) + shine, 1.0); }";

static unsigned shader(unsigned kind, const char *source, int is_es) {
    const char *parts[] = {is_es ? "#version 100\nprecision highp float;\n" : "#version 120\n", source};
    unsigned it = glCreateShader(kind);
    glShaderSource(it, 2, parts, NULL);
    glCompileShader(it);
    return it;
}

/* Where a ring stands and how it is turned, seen from the front. */
static void place_ring(float *m, int ring, float time) {
    float a = time + (float)ring * 0.7f, b = time * 0.6f + (float)ring, depth = 9 + (float)(ring % 5) * 2, scale = 1.7f / depth;
    float x = ((float)(ring % 15) - 7) * 0.13f, y = ((float)(ring / 15) - 4.5f) * 0.2f;
    float turn[9] = {cosf(a), 0, -sinf(a), sinf(a) * sinf(b), cosf(b), cosf(a) * sinf(b), sinf(a) * cosf(b), -sinf(b), cosf(a) * cosf(b)};
    memset(m, 0, 16 * sizeof *m);
    for (int column = 0; column < 3; column++) {
        m[column * 4] = turn[column * 3] * scale * 0.5625f, m[column * 4 + 1] = turn[column * 3 + 1] * scale;
        m[column * 4 + 2] = -turn[column * 3 + 2] * 0.05f;
    }
    m[12] = x, m[13] = y, m[14] = depth / 25 - 0.5f, m[15] = 1;
}

static double graphics(double limit) {
    static float points[(ROUND + 1) * (THICK + 1)][6];
    static uint16_t corners[ROUND * THICK * 6];
    unsigned names[2], frame, picture, depth, program, pixel;
    int is_ready = 0, at = 0;
    if (!has_gl()) return 0;
    const char *version = glGetString(0x1F02);
    int is_es = version && strstr(version, "OpenGL ES") != NULL;
    for (int i = 0, n = 0; i <= ROUND; i++)
        for (int j = 0; j <= THICK; j++, n++) {
            float a = 6.2831853f * (float)i / ROUND, b = 6.2831853f * (float)j / THICK, side[3] = {cosf(a) * cosf(b), sinf(a) * cosf(b), sinf(b)};
            points[n][0] = cosf(a) + 0.35f * side[0], points[n][1] = sinf(a) + 0.35f * side[1], points[n][2] = 0.35f * side[2];
            memcpy(points[n] + 3, side, sizeof side);
        }
    for (int i = 0; i < ROUND; i++)
        for (int j = 0; j < THICK; j++) {
            int first = i * (THICK + 1) + j, all[] = {first, first + THICK + 1, first + 1, first + 1, first + THICK + 1, first + THICK + 2};
            for (int k = 0; k < 6; k++) corners[at++] = (uint16_t)all[k];
        }
    program = glCreateProgram();
    glAttachShader(program, shader(VERTEX, vertex_source, is_es));
    glAttachShader(program, shader(FRAGMENT, fragment_source, is_es));
    glBindAttribLocation(program, 0, "place");
    glBindAttribLocation(program, 1, "side");
    glLinkProgram(program);
    glGetProgramiv(program, 0x8B82, &is_ready);
    if (!is_ready) return 0;
    glUseProgram(program);
    glGenBuffers(2, names);
    glBindBuffer(BUFFER, names[0]);
    glBufferData(BUFFER, sizeof points, points, 0x88E4);
    glBindBuffer(INDICES, names[1]);
    glBufferData(INDICES, sizeof corners, corners, 0x88E4);
    glVertexAttribPointer(0, 3, FLOATS, 0, 24, NULL);
    glVertexAttribPointer(1, 3, FLOATS, 0, 24, (const void *)12);
    glEnableVertexAttribArray(0);
    glEnableVertexAttribArray(1);
    glGenTextures(1, &picture);
    glBindTexture(0x0DE1, picture);
    glTexImage2D(0x0DE1, 0, RGBA, WIDTH_3D, HEIGHT_3D, 0, RGBA, BYTES, NULL);
    glTexParameteri(0x0DE1, 0x2801, 0x2600);
    glTexParameteri(0x0DE1, 0x2800, 0x2600);
    glGenRenderbuffers(1, &depth);
    glBindRenderbuffer(STORE, depth);
    glRenderbufferStorage(STORE, 0x81A5, WIDTH_3D, HEIGHT_3D);
    glGenFramebuffers(1, &frame);
    glBindFramebuffer(FRAME, frame);
    glFramebufferTexture2D(FRAME, 0x8CE0, 0x0DE1, picture, 0);
    glFramebufferRenderbuffer(FRAME, 0x8D00, STORE, depth);
    if (glCheckFramebufferStatus(FRAME) != 0x8CD5) return 0;
    glViewport(0, 0, WIDTH_3D, HEIGHT_3D);
    glEnable(0x0B71);
    glClearColor(0.06f, 0.09f, 0.16f, 1);
    int view = glGetUniformLocation(program, "view"), color = glGetUniformLocation(program, "color");
    double start = 0, now = 0, frames = 0;
    /* The first picture does not count: drivers prepare much while they draw it. */
    for (int first = 1; first || (now = seconds()) - start < limit; first = 0) {
        glClear(0x4100);
        for (int ring = 0; ring < RINGS; ring++) {
            float m[16];
            place_ring(m, ring, (float)frames * 0.02f);
            glUniformMatrix4fv(view, 1, 0, m);
            glUniform3f(color, 0.15f, 0.39f + (float)(ring % 7) * 0.05f, 0.92f);
            glDrawElements(4, ROUND * THICK * 6, SHORTS, NULL);
        }
        glReadPixels(0, 0, 1, 1, RGBA, BYTES, &pixel); /* waits until all is drawn */
        if (first) start = now = seconds();
        else frames++;
    }
#ifdef SHOW
    unsigned char *all = malloc(WIDTH_3D * HEIGHT_3D * 4);
    glReadPixels(0, 0, WIDTH_3D, HEIGHT_3D, RGBA, BYTES, all);
    FILE *out = fopen(SHOW, "wb");
    fwrite(all, 4, WIDTH_3D * HEIGHT_3D, out);
    fclose(out);
#endif
    return glGetError() ? 0 : frames / (now - start);
}
