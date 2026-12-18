#include "nativeui/core.hpp"

#include <cmath>

namespace nativeui {

namespace {

struct Vec4 { double a, x, y, z; };  // alpha + three channels

double srgbToLinear(double c) {
    return c <= 0.04045 ? c / 12.92 : std::pow((c + 0.055) / 1.055, 2.4);
}
double linearToSrgb(double c) {
    c = c < 0.0 ? 0.0 : (c > 1.0 ? 1.0 : c);
    return c <= 0.0031308 ? c * 12.92 : 1.055 * std::pow(c, 1.0 / 2.4) - 0.055;
}

int clampByte(double v) {
    const long r = std::lround(v * 255.0);
    return static_cast<int>(r < 0 ? 0 : (r > 255 ? 255 : r));
}

Vec4 unpack(uint32_t argb) {
    return {((argb >> 24) & 0xFF) / 255.0, ((argb >> 16) & 0xFF) / 255.0,
            ((argb >> 8) & 0xFF) / 255.0, (argb & 0xFF) / 255.0};
}
uint32_t pack(const Vec4& c) {
    return (static_cast<uint32_t>(clampByte(c.a)) << 24) | (static_cast<uint32_t>(clampByte(c.x)) << 16) |
           (static_cast<uint32_t>(clampByte(c.y)) << 8) | static_cast<uint32_t>(clampByte(c.z));
}

// Björn Ottosson's OKLab (https://bottosson.github.io/posts/oklab/).
Vec4 linearToOklab(const Vec4& c) {
    const double l = 0.4122214708 * c.x + 0.5363325363 * c.y + 0.0514459929 * c.z;
    const double m = 0.2119034982 * c.x + 0.6806995451 * c.y + 0.1073969566 * c.z;
    const double s = 0.0883024619 * c.x + 0.2817188376 * c.y + 0.6299787005 * c.z;
    const double l_ = std::cbrt(l), m_ = std::cbrt(m), s_ = std::cbrt(s);
    return {c.a,
            0.2104542553 * l_ + 0.7936177850 * m_ - 0.0040720468 * s_,
            1.9779984951 * l_ - 2.4285922050 * m_ + 0.4505937099 * s_,
            0.0259040371 * l_ + 0.7827717662 * m_ - 0.8086757660 * s_};
}
Vec4 oklabToLinear(const Vec4& c) {
    const double l_ = c.x + 0.3963377774 * c.y + 0.2158037573 * c.z;
    const double m_ = c.x - 0.1055613458 * c.y - 0.0638541728 * c.z;
    const double s_ = c.x - 0.0894841775 * c.y - 1.2914855480 * c.z;
    const double l = l_ * l_ * l_, m = m_ * m_ * m_, s = s_ * s_ * s_;
    return {c.a,
            4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
            -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
            -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s};
}

Vec4 toSpace(uint32_t argb, int space) {
    Vec4 c = unpack(argb);
    if (space == SPACE_SRGB) return c;
    c = {c.a, srgbToLinear(c.x), srgbToLinear(c.y), srgbToLinear(c.z)};
    if (space == SPACE_LINEAR) return c;
    Vec4 lab = linearToOklab(c);
    if (space == SPACE_OKLAB) return lab;
    // OKLCH: x = L, y = C, z = hue (radians)
    return {lab.a, lab.x, std::sqrt(lab.y * lab.y + lab.z * lab.z), std::atan2(lab.z, lab.y)};
}

uint32_t fromSpace(Vec4 c, int space) {
    if (space == SPACE_SRGB) return pack(c);
    if (space == SPACE_OKLCH) c = {c.a, c.x, c.y * std::cos(c.z), c.y * std::sin(c.z)};
    if (space == SPACE_OKLCH || space == SPACE_OKLAB) c = oklabToLinear(c);
    return pack({c.a, linearToSrgb(c.x), linearToSrgb(c.y), linearToSrgb(c.z)});
}

constexpr double TAU = 6.28318530717958647692;

} // namespace

uint32_t lerpColor(uint32_t a, uint32_t b, float tf, int space) {
    const double t = tf < 0.0f ? 0.0 : (tf > 1.0f ? 1.0 : static_cast<double>(tf));
    if (t == 0.0) return a;
    if (t == 1.0) return b;
    const Vec4 ca = toSpace(a, space), cb = toSpace(b, space);
    Vec4 r{ca.a + (cb.a - ca.a) * t, ca.x + (cb.x - ca.x) * t, ca.y + (cb.y - ca.y) * t, 0.0};
    if (space == SPACE_OKLCH) {
        double dh = cb.z - ca.z;  // shortest way round the hue circle
        while (dh > TAU / 2) dh -= TAU;
        while (dh < -TAU / 2) dh += TAU;
        r.z = ca.z + dh * t;
    } else {
        r.z = ca.z + (cb.z - ca.z) * t;
    }
    return fromSpace(r, space);
}

void gradient(const uint32_t* colors, const float* stops, int n, uint32_t* out, int samples, int space) {
    if (samples <= 0) return;
    if (n <= 0) { for (int i = 0; i < samples; ++i) out[i] = 0; return; }
    for (int i = 0; i < samples; ++i) {
        const float p = samples == 1 ? 0.0f : static_cast<float>(i) / static_cast<float>(samples - 1);
        if (n == 1 || p <= stops[0]) { out[i] = colors[0]; continue; }
        if (p >= stops[n - 1]) { out[i] = colors[n - 1]; continue; }
        int k = 0;
        while (k < n - 2 && p > stops[k + 1]) ++k;
        const float span = stops[k + 1] - stops[k];
        const float t = span <= 0.0f ? 1.0f : (p - stops[k]) / span;
        out[i] = lerpColor(colors[k], colors[k + 1], t, space);
    }
}

uint32_t adjustColor(uint32_t argb, float dLightness, float chromaScale, float alphaScale) {
    Vec4 c = toSpace(argb, SPACE_OKLCH);
    c.a = c.a * alphaScale;
    c.x = c.x + dLightness;
    c.x = c.x < 0.0 ? 0.0 : (c.x > 1.0 ? 1.0 : c.x);
    c.y = c.y * (chromaScale < 0.0f ? 0.0 : chromaScale);
    return fromSpace(c, SPACE_OKLCH);
}

} // namespace nativeui
