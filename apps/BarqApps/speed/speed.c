/*
 * barq-speed: the test program behind "Speed of the systems" in the App center. The same source becomes a program for Android
 * (x86_64 and ARM), Ubuntu, Windows and Mac (build.sh), does the same work in each, and prints what it reached:
 *
 *   barq-speed measure FOLDER [SECONDS]   "@single 812.4", "@multi …": more is faster. FOLDER is where it writes its files
 *   barq-speed works FOLDER               "@64 yes", "@sound no", …: what a program can do here. FOLDER is one of the person's
 *   barq-speed nothing                    ends at once: "@start" counts how often that works in a second
 */
#include <math.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "system.h"

#define H264E_ENABLE_PLAIN_C 0
#define H264E_MAX_THREADS 0
#define H264E_SVC_API 0
#define MINIH264_IMPLEMENTATION
#include "minih264e.h"

enum { MAX_THREADS = 256, MATRIX = 96, BODIES = 5, TEXT = 256 << 10, SORTED = 16384, WIDTH = 1280, HEIGHT = 720 };

static double limit = 1.5; /* seconds for each test */

static void say(const char *name, double value) {
    printf("@%s %.4g\n", name, value);
    fflush(stdout);
}

static uint32_t next_random(uint32_t *seed) { return *seed = *seed * 1664525u + 1013904223u; }

/* ---- calculating: four kinds of work that programs are made of, each a fixed amount ---- */

/* Finds repeated pieces, as every packer does: whole numbers, memory and unforeseeable jumps. */
static unsigned pack(const uint8_t *text, size_t size, int32_t *seen) {
    unsigned length = 0;
    memset(seen, -1, sizeof *seen << 14);
    for (size_t i = 0; i + 4 < size;) {
        uint32_t four;
        memcpy(&four, text + i, 4);
        uint32_t place = four * 2654435761u >> 18;
        int32_t before = seen[place];
        seen[place] = (int32_t)i;
        size_t same = 0;
        if (before >= 0) while (i + same < size && same < 255 && text[before + same] == text[i + same]) same++;
        length += same > 3 ? 3 : 1;
        i += same > 3 ? same : 1;
    }
    return length;
}

/* Planets that pull each other: long chains of exact fractions. */
static double planets(double state[BODIES][7], int steps) {
    for (; steps; steps--) {
        for (int a = 0; a < BODIES; a++) {
            for (int b = a + 1; b < BODIES; b++) {
                double x = state[a][0] - state[b][0], y = state[a][1] - state[b][1], z = state[a][2] - state[b][2];
                double square = x * x + y * y + z * z + 0.01, pull = 0.001 / (square * sqrt(square));
                double to_a = state[b][6] * pull, to_b = state[a][6] * pull;
                state[a][3] -= x * to_a, state[a][4] -= y * to_a, state[a][5] -= z * to_a;
                state[b][3] += x * to_b, state[b][4] += y * to_b, state[b][5] += z * to_b;
            }
        }
        for (int a = 0; a < BODIES; a++) for (int i = 0; i < 3; i++) state[a][i] += 0.001 * state[a][i + 3];
    }
    return state[0][0];
}

/* Matrices, as in pictures, sound and AI: many small fractions at once. */
static float matrices(const float *a, const float *b, float *out) {
    memset(out, 0, sizeof *out * MATRIX * MATRIX);
    for (int row = 0; row < MATRIX; row++)
        for (int k = 0; k < MATRIX; k++)
            for (int column = 0; column < MATRIX; column++) out[row * MATRIX + column] += a[row * MATRIX + k] * b[k * MATRIX + column];
    return out[MATRIX + 1];
}

/* Sorting, here and not with the system's qsort: the work has to be the same everywhere. */
static void sort(uint32_t *numbers, uint32_t *room, int count) {
    for (int width = 1; width < count; width *= 2) {
        for (int from = 0; from < count; from += 2 * width) {
            int a = from, middle = from + width < count ? from + width : count, b = middle, end = from + 2 * width < count ? from + 2 * width : count;
            for (int i = from; i < end; i++) room[i] = a < middle && (b >= end || numbers[a] <= numbers[b]) ? numbers[a++] : numbers[b++];
        }
        uint32_t *other = numbers;
        numbers = room, room = other;
    }
}

typedef struct {
    double until, rounds;
    int width, height;
    double volatile sink;
} Work;

static void calculate(void *data) {
    Work *work = data;
    uint8_t *text = malloc(TEXT);
    int32_t *seen = malloc(sizeof *seen << 14);
    float *a = malloc(3 * sizeof *a * MATRIX * MATRIX);
    uint32_t *numbers = malloc(2 * SORTED * sizeof *numbers), seed = 1;
    double state[BODIES][7];
    if (!text || !seen || !a || !numbers) exit(3);
    for (size_t i = 0; i < TEXT; i++) text[i] = i > 4096 && next_random(&seed) >> 28 ? text[i - 1 - (next_random(&seed) >> 29) * 64] : (uint8_t)(next_random(&seed) >> 25);
    for (int i = 0; i < 2 * MATRIX * MATRIX; i++) a[i] = (float)(next_random(&seed) >> 20) / 4096;
    double start = seconds(), now = start;
    for (work->rounds = 0; now < work->until; now = seconds(), work->rounds++) {
        work->sink += pack(text, TEXT / 4, seen);
        for (int i = 0; i < BODIES * 7; i++) state[i / 7][i % 7] = (next_random(&seed) >> 22) / 64.0 + 1;
        work->sink += planets(state, 3500);
        for (int i = 0; i < 6; i++) work->sink += matrices(a, a + MATRIX * MATRIX, a + 2 * MATRIX * MATRIX);
        for (int i = 0; i < SORTED; i++) numbers[i] = next_random(&seed);
        sort(numbers, numbers + SORTED, SORTED);
        work->sink += numbers[17];
    }
    work->rounds /= now - start;
    free(text), free(seen), free(a), free(numbers);
}

static double on_all(void (*what)(void *), int threads) {
    static Work work[MAX_THREADS];
    Thread thread[MAX_THREADS];
    double until = seconds() + limit, sum = 0;
    for (int i = 0; i < threads; i++) work[i].until = until;
    for (int i = 1; i < threads; i++) thread[i] = thread_start(what, &work[i]);
    what(&work[0]);
    for (int i = 1; i < threads; i++) thread_join(thread[i]);
    for (int i = 0; i < threads; i++) sum += work[i].rounds;
    return sum;
}

/* ---- memory: gigabytes copied in a second, in pieces larger than the processor's own memory ---- */

static double copying(void) {
    size_t size = (size_t)64 << 20;
    char *from = malloc(size), *to = malloc(size);
    if (!from || !to) return 0;
    memset(from, 1, size), memset(to, 2, size);
    double start = seconds(), now = start, rounds = 0;
    do memcpy(to, from, size), from[(size_t)rounds * 4096 % size] = to[(size_t)rounds * 64 % size], rounds++; while ((now = seconds()) - start < limit);
    free(from), free(to);
    return rounds * (double)size / 1e9 / (now - start);
}

/* ---- files: 32 MB in one file and 200 small ones, written and read again; gigabytes in a second ---- */

static double files(const char *folder) {
    size_t size = (size_t)1 << 20;
    char *piece = malloc(size), name[1024];
    if (!piece) return 0;
    for (size_t i = 0; i < size; i++) piece[i] = (char)(i * 31);
    double start = seconds(), now = start, bytes = 0;
    do {
        snprintf(name, sizeof name, "%s/barq-speed.tmp", folder);
        FILE *file = fopen(name, "wb");
        if (!file) { free(piece); return 0; }
        for (int i = 0; i < 32; i++) bytes += (double)fwrite(piece, 1, size, file);
        fclose(file);
        if ((file = fopen(name, "rb"))) {
            for (size_t count; (count = fread(piece, 1, size, file)); ) bytes += (double)count;
            fclose(file);
        }
        remove(name);
        for (int i = 0; i < 200; i++) {
            snprintf(name, sizeof name, "%s/barq-speed-%d.tmp", folder, i);
            if ((file = fopen(name, "wb"))) bytes += (double)fwrite(piece, 1, 4096, file), fclose(file);
        }
        for (int i = 0; i < 200; i++) {
            snprintf(name, sizeof name, "%s/barq-speed-%d.tmp", folder, i);
            if ((file = fopen(name, "rb"))) bytes += (double)fread(piece, 1, 4096, file), fclose(file);
            remove(name);
        }
    } while ((now = seconds()) - start < limit);
    free(piece);
    return bytes / 1e9 / (now - start);
}

/* ---- video: a moving 720p picture, softened and packed as H.264; every core packs a film of its own ---- */

static void draw(uint8_t *y, uint8_t *u, uint8_t *v, int at) {
    for (int row = 0; row < HEIGHT; row++)
        for (int column = 0; column < WIDTH; column++) {
            int x = column + at * 3, z = row + at;
            y[row * WIDTH + column] = (uint8_t)(40 + ((x ^ z) & 63) + (((x >> 5) + (z >> 5)) & 1) * 90);
        }
    for (int row = 0; row < HEIGHT / 2; row++)
        for (int column = 0; column < WIDTH / 2; column++) {
            u[row * WIDTH / 2 + column] = (uint8_t)(column / 3 + at);
            v[row * WIDTH / 2 + column] = (uint8_t)(row / 2 + at);
        }
}

static void soften(const uint8_t *from, uint8_t *to) {
    memcpy(to, from, WIDTH * HEIGHT);
    for (int row = 1; row < HEIGHT - 1; row++) {
        const uint8_t *over = from + (row - 1) * WIDTH, *here = over + WIDTH, *under = here + WIDTH;
        for (int column = 1; column < WIDTH - 1; column++)
            to[row * WIDTH + column] = (uint8_t)((over[column] + under[column] + here[column - 1] + here[column + 1] + 4 * here[column]) >> 3);
    }
}

static void film(void *data) {
    Work *work = data;
    H264E_create_param_t make = {.width = WIDTH, .height = HEIGHT, .gop = 30, .vbv_size_bytes = 0, .const_input_flag = 1, .enableNEON = 1};
    H264E_run_param_t run = {.encode_speed = 2, .desired_frame_bytes = 20000, .qp_min = 18, .qp_max = 40};
    int size = 0, scratch = 0, length, at = 0;
    work->rounds = 0;
    if (H264E_sizeof(&make, &size, &scratch)) return;
    size_t plane = WIDTH * HEIGHT;
    char *memory = calloc(1, (size_t)size + (size_t)scratch + 3 * plane + 256);
    if (!memory) return;
    uint8_t *y = (uint8_t *)(((uintptr_t)memory + 63) & ~(uintptr_t)63), *u = y + plane, *v = u + plane / 4, *soft = u + plane / 2;
    H264E_persist_t *state = (H264E_persist_t *)(((uintptr_t)(soft + plane) + 63) & ~(uintptr_t)63);
    H264E_scratch_t *helper = (H264E_scratch_t *)(((uintptr_t)state + (size_t)size + 63) & ~(uintptr_t)63);
    if (!H264E_init(state, &make)) {
        double start = seconds(), now = start;
        for (; now < work->until; now = seconds(), at++) {
            H264E_io_yuv_t picture = {{soft, u, v}, {WIDTH, WIDTH / 2, WIDTH / 2}};
            unsigned char *packed;
            draw(y, u, v, at);
            soften(y, soft);
            if (H264E_encode(state, helper, &run, &picture, &packed, &length)) break;
        }
        work->rounds = at / (now - start);
    }
    free(memory);
}

int main(int count, char **words) {
    const char *what = count > 1 ? words[1] : "", *folder = count > 2 ? words[2] : ".";
    if (!strcmp(what, "nothing")) return 0;
    if (!strcmp(what, "works")) {
        say_yes(sizeof(void *) == 8 ? "64" : "32", 1);
        say_yes("files", can_list(folder));
        say_yes("sound", can_play());
        graphics_works();
        return 0;
    }
    if (strcmp(what, "measure")) return fprintf(stderr, "barq-speed measure|works FOLDER\n"), 2;
    if (count > 3) limit = atof(words[3]);
    int threads = cores();
    if (threads > MAX_THREADS) threads = MAX_THREADS;
    say("single", on_all(calculate, 1));
    say("multi", on_all(calculate, threads));
    say("memory", copying());
    say("files", files(folder));
    say("video", on_all(film, threads));
    double start = seconds(), now = start, starts = 0;
    while (now - start < limit && run_nothing(words[0])) starts++, now = seconds();
    if (starts) say("start", starts / (now - start));
    double frames = graphics(limit);
    if (frames > 0) say("graphics", frames);
    printf("@done\n");
    return 0;
}
