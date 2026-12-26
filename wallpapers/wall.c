// Barq OS' wallpapers, drawn from numbers. SPDX-License-Identifier: Apache-2.0
//   wall OUT.ppm WIDTH HEIGHT SCENE     SCENE: 0 to 22, in the order of `scenes` below
// Everything is worked out in linear light, with a little grain at the end so that smooth parts do not band.
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

typedef struct { float r, g, b; } C;
static float lin(unsigned v) { return powf((v & 255) / 255.f, 2.2f); }
static C hex(unsigned h) { C c = { lin(h >> 16), lin(h >> 8), lin(h) }; return c; }
static float clamp(float x) { return x < 0 ? 0 : x > 1 ? 1 : x; }
static C mix(C a, C b, float t) { t = clamp(t); C c = { a.r + (b.r - a.r) * t, a.g + (b.g - a.g) * t, a.b + (b.b - a.b) * t }; return c; }
static C mul(C a, float k) { C c = { a.r * k, a.g * k, a.b * k }; return c; }
static C add(C a, C b, float k) { C c = { a.r + b.r * k, a.g + b.g * k, a.b + b.b * k }; return c; }
static float sm(float a, float b, float x) { x = clamp((x - a) / (b - a)); return x * x * (3 - 2 * x); }
static float hash(int x, int y) { unsigned h = (unsigned)x * 374761393u + (unsigned)y * 668265263u; h = (h ^ (h >> 13)) * 1274126177u; return ((h ^ (h >> 16)) & 0xffff) / 65535.f; }
static float px; // the height of a pixel; the picture is 1 high

// ---- folded sheets of light ------------------------------------------------------------------------------
typedef struct { float off, a1, f1, p1, a2, f2, p2, width; unsigned lit, deep, tip; float rim, shade; } Sheet;
typedef struct { unsigned bg0, bg1, bg2; float angle, glow; unsigned glowc; int n; Sheet s[6]; } Folds;
static const Folds folds[] = {
  { 0x060C18, 0x0B1B37, 0x113A78, -0.50f, 0.50f, 0x1D7BFF, 6, { // night
    { -0.62f, .10f, 2.1f, 0.4f, .035f, 5.1f, 1.0f, .55f, 0x16366C, 0x0A1830, 0x2C6FD0, .22f, .55f },
    { -0.34f, .12f, 1.8f, 2.2f, .030f, 4.4f, 0.2f, .50f, 0x1A55C2, 0x0B2450, 0x2F8BFF, .38f, .62f },
    { -0.10f, .13f, 1.9f, 3.9f, .032f, 4.9f, 2.4f, .46f, 0x1E66E8, 0x0D2C66, 0x38BDF8, .60f, .70f },
    {  0.12f, .12f, 2.2f, 5.2f, .026f, 5.6f, 3.1f, .40f, 0x1F7AF5, 0x0E2A63, 0x22D3EE, .85f, .72f },
    {  0.36f, .10f, 2.0f, 0.9f, .030f, 4.7f, 4.4f, .44f, 0x1650CC, 0x0A1E48, 0x38BDF8, .50f, .70f },
    {  0.62f, .09f, 2.3f, 2.9f, .024f, 5.3f, 5.3f, .50f, 0x12305E, 0x070F20, 0x2479E8, .30f, .60f } } },
  { 0xF5FAFF, 0xDDECFF, 0xBCDAFF, -0.50f, 0.18f, 0xFFFFFF, 6, { // day
    { -0.62f, .10f, 2.1f, 0.4f, .035f, 5.1f, 1.0f, .55f, 0xEBF4FF, 0xD0E5FF, 0xFFFFFF, .35f, .20f },
    { -0.34f, .12f, 1.8f, 2.2f, .030f, 4.4f, 0.2f, .50f, 0xD0E5FF, 0xA6CFFF, 0xFFFFFF, .45f, .26f },
    { -0.10f, .13f, 1.9f, 3.9f, .032f, 4.9f, 2.4f, .46f, 0x86BEFF, 0x3F8EF5, 0xE6F8FF, .60f, .34f },
    {  0.12f, .12f, 2.2f, 5.2f, .026f, 5.6f, 3.1f, .40f, 0x3D8BF8, 0x1C60DC, 0x7FE7F7, .80f, .40f },
    {  0.36f, .10f, 2.0f, 0.9f, .030f, 4.7f, 4.4f, .44f, 0x7FDFF7, 0x3AA0EE, 0xFFFFFF, .60f, .34f },
    {  0.62f, .09f, 2.3f, 2.9f, .024f, 5.3f, 5.3f, .50f, 0xDDF5FF, 0x9AD0FF, 0xFFFFFF, .50f, .26f } } },
  { 0x03131A, 0x062B38, 0x0A5A70, -0.62f, 0.45f, 0x22D3EE, 6, { // sea
    { -0.60f, .11f, 1.9f, 1.4f, .030f, 4.8f, 1.7f, .55f, 0x0B4A5E, 0x052430, 0x1FA6C4, .28f, .55f },
    { -0.33f, .12f, 2.0f, 3.1f, .032f, 4.2f, 0.9f, .50f, 0x0E8FB0, 0x073B4E, 0x3FE0F5, .42f, .62f },
    { -0.09f, .12f, 1.7f, 4.7f, .028f, 5.2f, 2.9f, .46f, 0x14B8D4, 0x084A63, 0x9AF3FF, .62f, .66f },
    {  0.14f, .13f, 2.1f, 0.2f, .030f, 5.0f, 3.8f, .42f, 0x1A73EC, 0x0B2F68, 0x5FD6FF, .78f, .70f },
    {  0.38f, .10f, 2.2f, 1.9f, .026f, 4.5f, 4.9f, .44f, 0x0E7C9E, 0x06303F, 0x4FE3F2, .50f, .66f },
    {  0.63f, .09f, 2.0f, 3.6f, .026f, 5.5f, 5.8f, .50f, 0x083E4F, 0x03151C, 0x1FA6C4, .30f, .58f } } },
  { 0x0A1424, 0x15314F, 0x2C638F, -0.42f, 0.34f, 0xFFB27A, 6, { // sunrise
    { -0.60f, .10f, 2.0f, 2.4f, .032f, 4.9f, 0.7f, .55f, 0x1C3C61, 0x0B1829, 0x4F96D6, .28f, .55f },
    { -0.33f, .12f, 1.9f, 4.1f, .030f, 4.3f, 1.9f, .50f, 0xE86A48, 0x532B26, 0xFFC19B, .45f, .60f },
    { -0.09f, .12f, 1.8f, 5.7f, .030f, 5.0f, 3.2f, .46f, 0xFF9C50, 0x7C4022, 0xFFE3B4, .66f, .62f },
    {  0.14f, .12f, 2.2f, 1.2f, .026f, 5.5f, 4.1f, .42f, 0x1E6BE8, 0x0F2C5E, 0x7DD3FC, .75f, .70f },
    {  0.38f, .10f, 2.0f, 2.9f, .028f, 4.6f, 5.4f, .44f, 0x1B4F9E, 0x0B2040, 0x60C5FA, .48f, .66f },
    {  0.63f, .09f, 2.2f, 4.6f, .024f, 5.2f, 0.3f, .50f, 0x122B4C, 0x070F1D, 0x2F86E0, .30f, .58f } } },
};

static C draw_folds(float X, float Y, int way) {
  const Folds *t = &folds[way]; float ca = cosf(t->angle), sa = sinf(t->angle), u = X * ca + Y * sa, w = -X * sa + Y * ca;
  float g = (w + .9f) / 1.8f; C c = g < .5f ? mix(hex(t->bg0), hex(t->bg1), g * 2) : mix(hex(t->bg1), hex(t->bg2), g * 2 - 1);
  float gx = X - .28f, gy = Y + .30f; c = add(c, hex(t->glowc), t->glow * .5f * expf(-(gx * gx + gy * gy) * 3.2f));
  for (int i = 0; i < t->n; i++) {
    const Sheet *s = &t->s[i];
    float e = s->off + s->a1 * sinf(s->f1 * u + s->p1) + s->a2 * sinf(s->f2 * u + s->p2);
    float slope = s->a1 * s->f1 * cosf(s->f1 * u + s->p1) + s->a2 * s->f2 * cosf(s->f2 * u + s->p2), d = (w - e) / sqrtf(1 + slope * slope);
    if (d < 0) { c = mul(c, 1 - s->shade * .62f * expf(d / .085f)); continue; } // its shadow on what lies behind it
    float along = .5f + .5f * sinf(1.35f * u + s->p1 * 1.7f + d * 1.1f), into = d / s->width;
    C q = mix(hex(s->lit), hex(s->deep), sm(0.f, 1.f, powf(into, .8f)));
    q = mul(add(q, hex(s->tip), .85f * s->rim * along * expf(-d / .060f)), .80f + .34f * along); // light along the fold
    float fold = .5f + .5f * sinf(9.f * d - 2.2f * u + s->p2); q = mul(q, .93f + .12f * fold * expf(-d * 2.2f));
    q = add(q, hex(s->tip), s->rim * (.35f + .65f * along) * expf(-d / (2.2f * px + .0011f))); // the thin bright edge
    c = mix(c, q, sm(0, 1.6f * px, d));
  }
  return c;
}

// ---- the lightning of the logo ---------------------------------------------------------------------------
static const float bolt[][2] = { { .125f, -.40f }, { -.245f, .055f }, { -.035f, .055f }, { -.125f, .40f }, { .245f, -.085f }, { .035f, -.085f } };
static float bolt_distance(float x, float y) { // negative inside
  float d = 1e9f; int in = 0, n = 6;
  for (int i = 0, j = n - 1; i < n; j = i++) {
    float ex = bolt[j][0] - bolt[i][0], ey = bolt[j][1] - bolt[i][1], wx = x - bolt[i][0], wy = y - bolt[i][1];
    float t = clamp((wx * ex + wy * ey) / (ex * ex + ey * ey)), bx = wx - ex * t, by = wy - ey * t, q = bx * bx + by * by;
    if (q < d) d = q;
    if ((bolt[i][1] > y) != (bolt[j][1] > y) && x < (bolt[j][0] - bolt[i][0]) * (y - bolt[i][1]) / (bolt[j][1] - bolt[i][1]) + bolt[i][0]) in = !in;
  }
  d = sqrtf(d); return in ? -d : d;
}
typedef struct { unsigned a, b, top, bottom, glow, line; float glows, lines; } Bolt;
static const Bolt bolts[] = {
  { 0x0A1428, 0x0F2A55, 0x3FE3F7, 0x1E66E8, 0x1D8BFF, 0x38BDF8, .85f, .55f },
  { 0xF6FAFF, 0xCFE4FF, 0x35C6F4, 0x1F62E6, 0x7FB8FF, 0x2F86F0, .30f, .42f },
  { 0x0B4FCB, 0x18B6E2, 0xFFFFFF, 0xDDF3FF, 0x9BE8FF, 0xFFFFFF, .45f, .50f },
};
static C draw_bolt(float X, float Y, int way) {
  const Bolt *t = &bolts[way]; float g = clamp((X * .45f + Y) * .62f + .5f); C c = mix(hex(t->a), hex(t->b), g);
  float d = bolt_distance(X * 1.12f, Y * 1.12f) - .012f;
  c = add(c, hex(t->glow), t->glows * (.55f * expf(-fmaxf(d, 0) * 7.f) + .35f * expf(-fmaxf(d, 0) * 2.2f)));
  // outlines that go out from it, thinner and fainter
  for (int k = 1; k <= 7; k++) {
    float at = .030f + .060f * k + .006f * k * k, w = (1.6f - .12f * k) * .0011f, l = clamp((w - fabsf(d - at)) / px + .5f);
    c = mix(c, hex(t->line), l * t->lines * powf(.72f, k) * (.45f + .55f * clamp(.5f - Y + X * .4f)));
  }
  // its shadow, then the bolt with light from the top left
  float shade = way == 0 ? .35f : .22f, s = bolt_distance(X * 1.12f - .012f, Y * 1.12f - .022f); c = mul(c, 1 - shade * expf(-fmaxf(s, 0) * 26.f));
  C q = mix(hex(t->top), hex(t->bottom), sm(-.42f, .40f, Y + X * .35f)); q = mul(q, .94f + .20f * sm(.0f, .10f, -d) * clamp(.5f - X * 1.2f - Y * .6f));
  q = add(q, hex(0xFFFFFF), .22f * expf(-fabsf(d) / .0022f) * clamp(.6f - Y));
  return mix(c, q, clamp(-d / px + .5f));
}

// ---- curtains of light -----------------------------------------------------------------------------------
typedef struct { unsigned sky0, sky1, c[4]; float power; int light; } Aurora;
static const Aurora auroras[] = {
  { 0x050A16, 0x0B2042, { 0x22D3EE, 0x1E7BF5, 0x2DD4BF, 0x1E5FE0 }, .95f, 0 },
  { 0xF3F9FF, 0xCFE6FF, { 0x3FC9F5, 0x45A8FF, 0x7FE3EE, 0x2C8CF2 }, .62f, 1 },
  { 0x031019, 0x06303E, { 0x2DE0D0, 0x22C3EE, 0x7FF0E0, 0x1886D8 }, .90f, 0 },
};
static float ripple(float x, int k) { return .5f + .25f * sinf(x * 23.f + k * 1.7f) + .15f * sinf(x * 51.f + k * 4.1f + 1.3f * sinf(x * 7.f)) + .10f * sinf(x * 97.f + k); }
static C draw_aurora(float X, float Y, int way) {
  const Aurora *t = &auroras[way]; C c = mix(hex(t->sky0), hex(t->sky1), sm(-.55f, .75f, Y));
  for (int k = 0; k < 4; k++) {
    float bend = .16f * sinf(X * (1.7f + .35f * k) + k * 2.1f) + .06f * sinf(X * (4.1f - .5f * k) + k * 1.1f), edge = -.16f + .17f * k + bend;
    float up = edge - Y, h = .20f + .07f * k, ray = ripple(X * .55f + .10f * Y + bend * .8f, k);
    float i = up > 0 ? expf(-up / h) * (.45f + .75f * ray) : expf(up / .020f) * (.45f + .75f * ray);
    i *= t->power * (.55f + .45f * sinf(X * 1.3f + k * 1.9f));
    c = t->light ? mix(c, hex(t->c[k]), .75f * i) : add(c, hex(t->c[k]), .62f * i);
  }
  return c;
}

// ---- contour lines ---------------------------------------------------------------------------------------
typedef struct { unsigned a, b, low, high; float strong; } Lines;
static const Lines liness[] = {
  { 0x081124, 0x0E2A58, 0x1E66E8, 0x4FE0F7, .85f }, { 0xF8FCFF, 0xDBEDFF, 0x62C0FA, 0x1179DE, .90f }, { 0x0C57CF, 0x17B0DC, 0x9ADFFF, 0xFFFFFF, .70f },
};
static float height(float x, float y) {
  float h = .55f * sinf(x * 1.9f + 1.1f * sinf(y * 2.3f + .6f)) + .45f * sinf(y * 3.1f - x * 1.2f + 1.7f) + .22f * sinf(x * 4.3f + y * 2.9f + 2.4f);
  return h + 1.1f * expf(-((x - .42f) * (x - .42f) + (y + .10f) * (y + .10f)) * 7.f) - .8f * expf(-((x + .50f) * (x + .50f) + (y - .22f) * (y - .22f)) * 9.f);
}
static C draw_lines(float X, float Y, int way) {
  const Lines *t = &liness[way]; float e = .0015f, h = height(X, Y), hx = (height(X + e, Y) - h) / e, hy = (height(X, Y + e) - h) / e;
  float n = 11.f, v = h * n, slope = n * sqrtf(hx * hx + hy * hy) + 1e-4f, d = fabsf(v - floorf(v + .5f)) / slope;
  C c = mix(hex(t->a), hex(t->b), clamp(.5f + .45f * Y + .22f * X)); c = mul(c, 1 + (way == 1 ? .03f : .16f) * (h * .5f));
  int major = ((int)floorf(v + .5f) % 4 + 4) % 4 == 0; float w = major ? .0016f : .0008f, l = clamp((w - d) / px + .5f);
  float light = clamp(.5f + .5f * (-hx * .6f - hy * .8f) / (sqrtf(hx * hx + hy * hy) + .2f));
  return mix(c, mix(hex(t->low), hex(t->high), clamp(.5f + h * .45f)), l * t->strong * (major ? 1.f : .55f) * (.35f + .65f * light));
}

// ---- panes of glass --------------------------------------------------------------------------------------
typedef struct { float x, y, w, h, r, turn; } Pane;
static const Pane panes[] = { { -.62f, -.20f, .34f, .34f, .16f, .30f }, { .60f, .26f, .42f, .42f, .20f, -.22f }, { .18f, -.34f, .26f, .26f, .13f, .55f },
  { -.20f, .30f, .30f, .30f, .14f, -.40f }, { .92f, -.30f, .22f, .22f, .11f, .15f }, { -.95f, .34f, .20f, .20f, .10f, .62f }, { .20f, .06f, .24f, .24f, .12f, .10f } };
typedef struct { unsigned a, b, c1, c2, rim; float see; int light; } Glass;
static const Glass glasses[] = {
  { 0x07101F, 0x0F2F63, 0x1E7BF5, 0x22D3EE, 0xBDF3FF, .52f, 0 }, { 0xF7FBFF, 0xCFE5FF, 0x7DBBFF, 0x8FE6F7, 0xFFFFFF, .55f, 1 }, { 0x0A5FD6, 0x19BCE4, 0xB4F1FF, 0xA8EEFF, 0xFFFFFF, .34f, 0 },
};
static C draw_glass(float X, float Y, int way) {
  const Glass *t = &glasses[way]; C c = mix(hex(t->a), hex(t->b), clamp(.5f + .5f * Y + .25f * X));
  float gx = X - .35f, gy = Y + .20f; c = add(c, hex(t->c2), (t->light ? .10f : .22f) * expf(-(gx * gx + gy * gy) * 4.f));
  for (int i = 0; i < 7; i++) {
    const Pane *p = &panes[i]; float ca = cosf(p->turn), sa = sinf(p->turn), x = X - p->x, y = Y - p->y, u = x * ca + y * sa, v = -x * sa + y * ca;
    float qx = fabsf(u) - p->w + p->r, qy = fabsf(v) - p->h + p->r, d = hypotf(fmaxf(qx, 0), fmaxf(qy, 0)) + fminf(fmaxf(qx, qy), 0) - p->r;
    float lift = d + .012f; c = mul(c, 1 - (t->light ? .16f : .34f) * expf(-fmaxf(lift, 0) * 17.f) * (d > 0));
    float in = clamp(-d / px + .5f); if (in <= 0) continue;
    C q = mix(hex(t->c1), hex(t->c2), clamp(.5f + (u + v) / (2.2f * p->w))); q = mul(q, .72f + .42f * clamp(.5f - (u + v) / (2.f * p->w)));
    c = mix(c, q, in * t->see); c = add(c, hex(t->rim), in * (t->light ? .55f : .34f) * expf(d / .0028f) * clamp(.35f - (u + v) / (1.6f * p->w)));
  }
  return c;
}

// ---- cut stone -------------------------------------------------------------------------------------------
typedef struct { unsigned c[4]; float edge; } Stone;
static const Stone stones[] = {
  { { 0x07101F, 0x0F2C5C, 0x1B5BD0, 0x2FB4F2 }, .10f }, { { 0xFBFDFF, 0xE2EFFF, 0xB9D9FF, 0x6FB2FF }, .30f }, { { 0x0A4FC6, 0x1478E4, 0x1FB2E6, 0xA8EEFB }, .16f },
};
static C draw_stone(float X, float Y, int way) {
  const Stone *t = &stones[way]; float n = 5.2f, x = X * n, y = Y * n, f1 = 1e9f, f2 = 1e9f; int bx = 0, by = 0, cx = (int)floorf(x), cy = (int)floorf(y);
  for (int j = cy - 2; j <= cy + 2; j++) for (int i = cx - 2; i <= cx + 2; i++) {
    float sx = i + .12f + .76f * hash(i, j), sy = j + .12f + .76f * hash(i + 91, j + 17), q = (x - sx) * (x - sx) + (y - sy) * (y - sy);
    if (q < f1) { f2 = f1; f1 = q; bx = i; by = j; } else if (q < f2) f2 = q;
  }
  float sx = bx + .5f, sy = by + .5f, where = clamp(.50f + .22f * sinf(sx * .55f + sy * .40f) + .30f * (sx / n * .42f - sy / n * .80f) + .34f * (hash(bx + 7, by + 3) - .5f));
  float tilt = (hash(bx + 31, by + 5) - .5f) * (x - sx) + (hash(bx + 3, by + 77) - .5f) * (y - sy); where = clamp(where + .16f * tilt) * 3.f;
  int k = where >= 3 ? 2 : (int)where; C c = mix(hex(t->c[k]), hex(t->c[k + 1]), where - k);
  float border = (sqrtf(f2) - sqrtf(f1)) / n; return add(c, hex(0xDFF6FF), t->edge * expf(-border / .0032f) * (.3f + .7f * hash(bx + 2, by + 9)));
}

// ---- calm ------------------------------------------------------------------------------------------------
typedef struct { unsigned base, c[5]; } Calm;
static const Calm calms[] = {
  { 0x081226, { 0x1E66E8, 0x0E2F6A, 0x22B8E0, 0x0B1A33, 0x174FB8 } }, { 0xF2F8FF, { 0x9CCBFF, 0xFFFFFF, 0xA8ECF7, 0xD5E7FF, 0x6FAEFF } }, { 0x1488E8, { 0x0B57D0, 0x35D6F0, 0x1C6FEA, 0x8BEAF7, 0x1FA3EA } }, { 0x060D1B, { 0x0E2A5C, 0x081428, 0x0B3A5E, 0x060D1B, 0x0C2350 } }, // behind the logo
};
static C draw_calm(float X, float Y, int way) {
  static const float at[5][3] = { { -.70f, -.42f, 1.9f }, { .10f, .55f, 1.7f }, { .78f, -.22f, 2.3f }, { -.55f, .48f, 2.1f }, { .25f, -.55f, 2.4f } };
  const Calm *t = &calms[way]; float bx = X + .10f * sinf(Y * 3.1f + 1.f), by = Y + .10f * sinf(X * 2.3f), sum = .35f; C c = mul(hex(t->base), .35f);
  for (int i = 0; i < 5; i++) { float dx = bx - at[i][0], dy = by - at[i][1], w = expf(-(dx * dx + dy * dy) * at[i][2]) * 1.6f; c = add(c, hex(t->c[i]), w); sum += w; }
  return mul(c, 1 / sum);
}

static const struct { C (*draw)(float, float, int); int way; float corners; } scenes[] = {
  { draw_folds, 0, .20f }, { draw_folds, 1, .10f }, { draw_folds, 2, .20f }, { draw_folds, 3, .20f }, { draw_bolt, 0, .22f }, { draw_bolt, 1, .06f }, { draw_bolt, 2, .12f },
  { draw_aurora, 0, .20f }, { draw_aurora, 1, .05f }, { draw_aurora, 2, .20f }, { draw_lines, 0, .20f }, { draw_lines, 1, .05f }, { draw_lines, 2, .12f },
  { draw_glass, 0, .20f }, { draw_glass, 1, .05f }, { draw_glass, 2, .10f }, { draw_stone, 0, .24f }, { draw_stone, 1, .06f }, { draw_stone, 2, .14f },
  { draw_calm, 0, .16f }, { draw_calm, 1, .04f }, { draw_calm, 2, .08f }, { draw_calm, 3, .22f },
};

int main(int n, char **v) {
  int count = sizeof scenes / sizeof *scenes;
  if (n < 5 || atoi(v[4]) >= count) { fprintf(stderr, "wall OUT.ppm WIDTH HEIGHT SCENE (0 to %d)\n", count - 1); return 2; }
  int W = atoi(v[2]), H = atoi(v[3]), scene = atoi(v[4]); FILE *f = fopen(v[1], "wb"); if (!f) return 1;
  fprintf(f, "P6\n%d %d\n255\n", W, H); unsigned char *row = malloc(3 * W); unsigned seed = 12345; px = 1.f / H;
  for (int y = 0; y < H; y++) {
    for (int x = 0; x < W; x++) {
      float X = (x + .5f - W * .5f) / H, Y = (y + .5f - H * .5f) / H; C c = scenes[scene].draw(X, Y, scenes[scene].way);
      c = mul(c, 1.f - scenes[scene].corners * (X * X * .55f + Y * Y)); float ch[3] = { c.r, c.g, c.b };
      for (int k = 0; k < 3; k++) {
        float z = ch[k] < 0 ? 0 : ch[k]; z = z > .8f ? .8f + .2f * (1 - expf(-(z - .8f) / .2f)) : z; // a soft shoulder
        if (scenes[scene].way == 1) z = ch[k] > 1 ? 1 : ch[k] < 0 ? 0 : ch[k]; // light ones keep their white
        z = powf(z, 1 / 2.2f) * 255.f; seed = seed * 1664525u + 1013904223u; float a = (seed >> 16) / 65536.f; seed = seed * 1664525u + 1013904223u;
        z += (a + (seed >> 16) / 65536.f - 1.f) * 1.1f; row[3 * x + k] = z < 0 ? 0 : z > 255 ? 255 : (unsigned char)(z + .5f);
      }
    }
    fwrite(row, 3, W, f);
  }
  return fclose(f);
}
