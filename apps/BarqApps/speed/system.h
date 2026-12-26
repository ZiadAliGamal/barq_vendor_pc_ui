/* What differs from system to system: threads, clocks, starting programs, folders, sound. Libraries are looked for while it runs, so
 * the program also starts where one is missing, and needs nothing but the compiler to be built. */
#ifdef _WIN32
#define COBJMACROS
#include <windows.h>
#include <mmsystem.h>

typedef HANDLE Thread;
typedef struct { void (*what)(void *); void *data; } Task;

static double seconds(void) {
    static LARGE_INTEGER rate;
    LARGE_INTEGER now;
    if (!rate.QuadPart) QueryPerformanceFrequency(&rate);
    QueryPerformanceCounter(&now);
    return (double)now.QuadPart / (double)rate.QuadPart;
}
static DWORD WINAPI thread_body(void *data) {
    Task task = *(Task *)data;
    free(data);
    task.what(task.data);
    return 0;
}
static Thread thread_start(void (*what)(void *), void *data) {
    Task *task = malloc(sizeof *task);
    if (!task) exit(3);
    *task = (Task){what, data};
    return CreateThread(NULL, 8 << 20, thread_body, task, STACK_SIZE_PARAM_IS_A_RESERVATION, NULL);
}
static void thread_join(Thread thread) { WaitForSingleObject(thread, INFINITE), CloseHandle(thread); }
static int cores(void) { return (int)GetActiveProcessorCount(ALL_PROCESSOR_GROUPS); }
static int run_nothing(const char *self) {
    char path[MAX_PATH], line[MAX_PATH + 16];
    STARTUPINFOA how = {.cb = sizeof how};
    PROCESS_INFORMATION it;
    (void)self;
    GetModuleFileNameA(NULL, path, sizeof path);
    snprintf(line, sizeof line, "\"%s\" nothing", path);
    if (!CreateProcessA(path, line, NULL, NULL, FALSE, 0, NULL, NULL, &how, &it)) return 0;
    WaitForSingleObject(it.hProcess, INFINITE);
    CloseHandle(it.hThread), CloseHandle(it.hProcess);
    return 1;
}
static int can_list(const char *folder) {
    WIN32_FIND_DATAA found;
    char all[MAX_PATH];
    snprintf(all, sizeof all, "%s\\*", folder);
    HANDLE search = FindFirstFileA(all, &found);
    return search != INVALID_HANDLE_VALUE && FindClose(search);
}
static void *library(const char *name) { return (void *)LoadLibraryA(name); }
static void *symbol(void *from, const char *name) { return from ? (void *)GetProcAddress(from, name) : NULL; }

static int can_play(void) {
    WAVEFORMATEX format = {WAVE_FORMAT_PCM, 2, 48000, 192000, 4, 16, 0};
    HWAVEOUT out;
    return waveOutOpen(&out, WAVE_MAPPER, &format, 0, 0, CALLBACK_NULL) == MMSYSERR_NOERROR && waveOutClose(out) == MMSYSERR_NOERROR;
}
#else
#include <dirent.h>
#include <dlfcn.h>
#include <pthread.h>
#include <spawn.h>
#include <sys/wait.h>
#include <time.h>
#include <unistd.h>

typedef pthread_t Thread;
typedef struct { void (*what)(void *); void *data; } Task;
extern char **environ;

static double seconds(void) {
    struct timespec now;
    clock_gettime(CLOCK_MONOTONIC, &now);
    return (double)now.tv_sec + (double)now.tv_nsec / 1e9;
}
static void *thread_body(void *data) {
    Task task = *(Task *)data;
    free(data);
    task.what(task.data);
    return NULL;
}
static Thread thread_start(void (*what)(void *), void *data) {
    Task *task = malloc(sizeof *task);
    Thread thread;
    pthread_attr_t how;
    if (!task) exit(3);
    *task = (Task){what, data};
    pthread_attr_init(&how);
    pthread_attr_setstacksize(&how, 8 << 20);
    if (pthread_create(&thread, &how, thread_body, task)) exit(3);
    return thread;
}
static void thread_join(Thread thread) { pthread_join(thread, NULL); }
static int cores(void) {
    long count = sysconf(_SC_NPROCESSORS_ONLN);
    return count > 0 ? (int)count : 1;
}
static int run_nothing(const char *self) {
    char nothing[] = "nothing", *words[] = {(char *)self, nothing, NULL};
    pid_t child;
    int status = -1;
    return !posix_spawn(&child, self, NULL, NULL, words, environ) && waitpid(child, &status, 0) == child && !status;
}
static int can_list(const char *path) {
    DIR *folder = opendir(path);
    return folder && !closedir(folder);
}
static void *library(const char *name) { return dlopen(name, RTLD_NOW | RTLD_LOCAL); }
static void *symbol(void *from, const char *name) { return from ? dlsym(from, name) : NULL; }

#if defined __APPLE__
static int can_play(void) {
    struct { uint32_t type, subtype, maker, flags, mask; } wanted = {'auou', 'def ', 'appl', 0, 0};
    void *audio = library("/System/Library/Frameworks/AudioUnit.framework/AudioUnit"), *unit = NULL, *part;
    void *(*find)(void *, const void *) = symbol(audio, "AudioComponentFindNext");
    int32_t (*make)(void *, void **) = symbol(audio, "AudioComponentInstanceNew"), (*begin)(void *) = symbol(audio, "AudioUnitInitialize");
    return find && make && begin && (part = find(NULL, &wanted)) && !make(part, &unit) && !begin(unit);
}
#elif defined __ANDROID__
static int can_play(void) {
    void *audio = library("libaaudio.so"), *builder = NULL, *stream = NULL;
    int32_t (*make)(void **) = symbol(audio, "AAudio_createStreamBuilder"), (*open)(void *, void **) = symbol(audio, "AAudioStreamBuilder_openStream");
    int32_t (*close)(void *) = symbol(audio, "AAudioStream_close");
    return make && open && close && !make(&builder) && !open(builder, &stream) && !close(stream);
}
#else
static int can_play(void) {
    struct { int format; uint32_t rate; uint8_t channels; } sound = {3, 48000, 2}; /* 16 bits, little end first */
    void *pulse = library("libpulse-simple.so.0"), *stream;
    int error = 0;
    void *(*open)(const char *, const char *, int, const char *, const char *, const void *, const void *, const void *, int *) = symbol(pulse, "pa_simple_new");
    void (*close)(void *) = symbol(pulse, "pa_simple_free");
    if (!open || !close || !(stream = open(NULL, "Barq OS", 1, NULL, "Test", &sound, NULL, NULL, &error))) return 0;
    close(stream);
    return 1;
}
#endif
#endif

static void say_word(const char *name, const char *word) {
    printf("@%s %s\n", name, word);
    fflush(stdout);
}
static void say_yes(const char *name, int is_true) { say_word(name, is_true ? "yes" : "no"); }

#include "graphics.h"
