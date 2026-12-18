// NativeUI native core.
//
// Every function here is pure arithmetic: no allocation that outlives a call, no global state,
// no OpenGL. The JNI bridge (jni_bridge.cpp) forwards Java arrays into these functions and the
// Java side turns the results into Minecraft GuiGraphics draw calls.
//
// The Java fallback backend (dev.nativeui.math.JavaMathBackend) mirrors these algorithms 1:1;
// keep both in sync when changing anything here (the unit tests compare them).
#pragma once

#include <cstdint>
#include <cstddef>

namespace nativeui {

// ---------------------------------------------------------------- easing
// Ordinals match dev.nativeui.anim.Easing.
enum Easing : int {
    LINEAR = 0,
    IN_QUAD, OUT_QUAD, IN_OUT_QUAD,
    IN_CUBIC, OUT_CUBIC, IN_OUT_CUBIC,
    IN_QUART, OUT_QUART, IN_OUT_QUART,
    IN_QUINT, OUT_QUINT, IN_OUT_QUINT,
    IN_SINE, OUT_SINE, IN_OUT_SINE,
    IN_EXPO, OUT_EXPO, IN_OUT_EXPO,
    IN_CIRC, OUT_CIRC, IN_OUT_CIRC,
    IN_BACK, OUT_BACK, IN_OUT_BACK,
    IN_ELASTIC, OUT_ELASTIC, IN_OUT_ELASTIC,
    IN_BOUNCE, OUT_BOUNCE, IN_OUT_BOUNCE,
    SMOOTHSTEP, SMOOTHERSTEP,
    EMPHASIZED,   // cubic-bezier(0.2, 0.0, 0.0, 1.0)
    FLUENT,       // cubic-bezier(0.1, 0.9, 0.2, 1.0)
    EASING_COUNT
};

double ease(int type, double t);
double cubicBezier(double x1, double y1, double x2, double y2, double t);

// ---------------------------------------------------------------- animation
// One animation slot is ANIM_STRIDE floats inside a shared state array.
constexpr int ANIM_STRIDE = 16;
enum AnimField : int {
    A_MODE = 0,      // 0 = free, 1 = tween, 2 = spring
    A_VALUE,         // current value (output)
    A_VELOCITY,      // units / second (output)
    A_TARGET,
    A_FROM,          // tween start value
    A_ELAPSED,       // tween seconds elapsed
    A_DURATION,      // tween seconds
    A_DELAY,         // seconds left before the tween / spring starts moving
    A_EASING,        // easing ordinal (tween)
    A_STIFFNESS,     // spring k
    A_DAMPING,       // spring c
    A_MASS,          // spring m
    A_PRECISION,     // spring rest threshold
    A_FLAGS,         // bit 0: settled, bit 1: decay is bounded by [A_MIN, A_MAX]
    A_MIN,           // decay lower bound
    A_MAX,           // decay upper bound
};
// Fields 9..12 are mode parameters. Spring: stiffness, damping, mass, precision.
// Tween with easing EASE_CUSTOM_BEZIER: the curve's x1, y1, x2, y2.
// Decay: the spring that pulls the value back to a bound it overshot (A_DURATION holds the
// time constant). Gravity: acceleration, restitution, (unused), precision.
constexpr int A_BEZIER_X1 = A_STIFFNESS, A_BEZIER_Y1 = A_DAMPING, A_BEZIER_X2 = A_MASS, A_BEZIER_Y2 = A_PRECISION;
constexpr int A_GRAVITY = A_STIFFNESS, A_RESTITUTION = A_DAMPING;
constexpr int MODE_FREE = 0, MODE_TWEEN = 1, MODE_SPRING = 2, MODE_DECAY = 3, MODE_GRAVITY = 4;
constexpr int FLAG_SETTLED = 1, FLAG_BOUNDED = 2;
constexpr int EASE_CUSTOM_BEZIER = -1;

void tickAnimations(float* state, int slots, float dt);

// ---------------------------------------------------------------- splines
// Keyframe curves: values at strictly increasing times, sampled at arbitrary query times
// (clamped to the first / last key). ease, if not null, holds a cubic-bezier (x1, y1, x2, y2)
// per segment that remaps the segment's local time before interpolation.
enum KeyframeKind : int { KEYS_LINEAR = 0, KEYS_CATMULL_ROM = 1, KEYS_MONOTONE = 2, KEYS_STEP = 3 };
void sampleKeyframes(int kind, const float* times, const float* values, int n, const float* ease, const float* queries,
                     float* out, int count);

// 2D paths flattened into samples of (x, y, cumulative length), samplesPerSegment per segment.
// LINEAR and CATMULL_ROM (centripetal) pass through every point and may be closed; BEZIER takes a
// chain of cubic segments (n = 3k + 1 points: on-curve, control, control, on-curve, ...).
enum PathKind : int { PATH_LINEAR = 0, PATH_CATMULL_ROM = 1, PATH_BEZIER = 2 };
constexpr int MAX_PATH_POINTS = 4096;
int pathSegments(int kind, int n, bool closed);
// Returns the number of samples (segments * samplesPerSegment + 1); writes at most capacity of them.
int flattenPath(int kind, const float* points, int n, bool closed, int samplesPerSegment, float* out, int capacity);

// ---------------------------------------------------------------- colour
enum ColorSpace : int { SPACE_SRGB = 0, SPACE_LINEAR = 1, SPACE_OKLAB = 2, SPACE_OKLCH = 3 };

uint32_t lerpColor(uint32_t a, uint32_t b, float t, int space);
void gradient(const uint32_t* colors, const float* stops, int n, uint32_t* out, int samples, int space);
uint32_t adjustColor(uint32_t argb, float dLightness, float chromaScale, float alphaScale);

// ---------------------------------------------------------------- geometry
// Shapes are rasterised into coverage quads: (x0, y0, x1, y1, alpha) in pixel space.
// Adjacent pixels / rows with identical coverage are merged, so a plain rounded rectangle
// becomes a handful of quads plus a few per anti-aliased corner pixel run.
constexpr int QUAD_STRIDE = 5;

struct QuadSink {
    float* out;
    int capacity;   // in quads
    int count = 0;  // may exceed capacity: caller grows its buffer and retries
    void push(float x0, float y0, float x1, float y1, float a) {
        if (count < capacity) {
            float* q = out + static_cast<std::ptrdiff_t>(count) * QUAD_STRIDE;
            q[0] = x0; q[1] = y0; q[2] = x1; q[3] = y1; q[4] = a;
        }
        ++count;
    }
};

struct RectRadii { float tl, tr, br, bl; };

float sdRoundedRect(float px, float py, float x, float y, float w, float h, RectRadii r);

int rasterRoundedRect(float x, float y, float w, float h, RectRadii r, float feather, QuadSink& sink);
int rasterRoundedRing(float x, float y, float w, float h, RectRadii r, float thickness, float feather, QuadSink& sink);
int rasterArc(float cx, float cy, float radius, float thickness, float startDeg, float sweepDeg, float feather, QuadSink& sink);
// points: x0, y0, x1, y1, ... (count points, at most MAX_POLYLINE_POINTS); round caps and joins.
constexpr int MAX_POLYLINE_POINTS = 256;
int rasterPolyline(const float* points, int count, float thickness, float feather, QuadSink& sink);
int rasterShadow(float x, float y, float w, float h, RectRadii r, float blur, float spread, float opacity, bool cutout, QuadSink& sink);

// ---------------------------------------------------------------- layout
// container: [direction, mainSize, crossSize, gap, padMainStart, padMainEnd, padCrossStart, padCrossEnd, justify, align]
// items (stride 6): [basis, grow, shrink, crossSize, minMain, maxMain (<=0 = unbounded)]
// out (stride 4): [x, y, w, h] relative to the container origin.
constexpr int FLEX_CONTAINER_FIELDS = 10;
constexpr int FLEX_ITEM_STRIDE = 6;
constexpr int FLEX_OUT_STRIDE = 4;
void flexLayout(const float* container, const float* items, int count, float* out);

// ---------------------------------------------------------------- blur
// Gaussian blur (three box passes) on 8-bit RGBA, premultiplied internally so transparent
// pixels never bleed dark fringes. sigma in pixels. stride in bytes.
void blurRGBA(uint8_t* rgba, int w, int h, int stride, float sigma);
// Same on ARGB ints (Java int[] layout).
void blurARGB(uint32_t* argb, int w, int h, float sigma);
// Blur a single 8-bit channel (glyph coverage), stride in bytes.
void blurAlpha(uint8_t* a, int w, int h, int stride, float sigma);

// ---------------------------------------------------------------- fonts (stb_truetype)
// Checks that a TrueType / OpenType (glyf or CFF) blob is structurally sound before stb
// touches it: table directory, offsets and lengths, and the tables stb indexes into.
bool validateFont(const uint8_t* data, std::size_t size);

struct Font;
Font* fontLoad(const uint8_t* data, std::size_t size);     // copies data; nullptr if invalid
void fontFree(Font* font);
// out: ascent, descent (negative), lineGap, scale; all in pixels for this pixel height.
void fontVMetrics(const Font* font, float pixelHeight, float out[4]);
int fontGlyphIndex(const Font* font, int codepoint);
// Pen x for each codepoint (advance + kerning + tracking); out has count + 1 entries,
// the last being the total width.
void fontLayout(const Font* font, const int* codepoints, int count, float pixelHeight, float tracking, float* out);
// Bitmap box for a glyph, including blur padding: out = w, h, xoff, yoff (from pen / baseline).
void fontGlyphBox(const Font* font, int codepoint, float pixelHeight, float blur, int out[4]);
// Rasterises a glyph as white RGBA (alpha = coverage, optionally blurred and gamma adjusted)
// straight into an RGBA8 image at (dstX, dstY), clipped to the image.
void fontRasterize(const Font* font, int codepoint, float pixelHeight, float blur, float gamma,
                   uint8_t* image, int imageW, int imageH, int dstX, int dstY);

} // namespace nativeui
