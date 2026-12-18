// Gaussian blur approximated by three successive box blurs (Kutskir's "boxes for Gauss"),
// each separable and O(1) per pixel regardless of radius.
#include "nativeui/core.hpp"

#include <algorithm>
#include <cmath>
#include <vector>

namespace nativeui {

namespace {

void boxesForGauss(float sigma, int radii[3]) {
    const int n = 3;
    const double wIdeal = std::sqrt(12.0 * sigma * sigma / n + 1.0);
    int wl = static_cast<int>(std::floor(wIdeal));
    if (wl % 2 == 0) --wl;
    const int wu = wl + 2;
    const double mIdeal = (12.0 * sigma * sigma - n * wl * wl - 4.0 * n * wl - 3.0 * n) / (-4.0 * wl - 4.0);
    const long m = std::lround(mIdeal);
    for (int i = 0; i < n; ++i) radii[i] = ((i < m ? wl : wu) - 1) / 2;
}

// One box pass along a line. `clamp` repeats edge pixels; otherwise outside counts as zero.
void boxLine(const float* in, float* out, int n, std::ptrdiff_t step, int r, bool clamp) {
    if (r <= 0) {
        for (int i = 0; i < n; ++i) out[i * step] = in[i * step];
        return;
    }
    auto at = [&](int i) -> float {
        if (i < 0) return clamp ? in[0] : 0.0f;
        if (i >= n) return clamp ? in[(n - 1) * step] : 0.0f;
        return in[i * step];
    };
    const float inv = 1.0f / static_cast<float>(2 * r + 1);
    double acc = 0.0;
    for (int i = -r; i <= r; ++i) acc += at(i);
    for (int i = 0; i < n; ++i) {
        out[i * step] = static_cast<float>(acc * inv);
        acc += at(i + r + 1) - at(i - r);
    }
}

void blurPlane(float* plane, float* tmp, int w, int h, const int radii[3], bool clamp) {
    for (int pass = 0; pass < 3; ++pass) {
        for (int y = 0; y < h; ++y) boxLine(plane + static_cast<std::ptrdiff_t>(y) * w, tmp + static_cast<std::ptrdiff_t>(y) * w, w, 1, radii[pass], clamp);
        for (int x = 0; x < w; ++x) boxLine(tmp + x, plane + x, h, w, radii[pass], clamp);
    }
}

uint8_t toByte(float v) {
    const long r = std::lround(v);
    return static_cast<uint8_t>(r < 0 ? 0 : (r > 255 ? 255 : r));
}

// channels: pointers to bytes for R, G, B, A of pixel 0, all with the same pixel/row stride.
void blurChannels(uint8_t* r, uint8_t* g, uint8_t* b, uint8_t* a, int w, int h, int pixelStride, int rowStride,
                  float sigma, bool clamp) {
    if (w <= 0 || h <= 0 || sigma < 0.3f) return;
    int radii[3];
    boxesForGauss(sigma, radii);
    const std::size_t n = static_cast<std::size_t>(w) * static_cast<std::size_t>(h);
    std::vector<float> pr(n), pg(n), pb(n), pa(n), tmp(n);
    for (int y = 0; y < h; ++y) {
        for (int x = 0; x < w; ++x) {
            const std::ptrdiff_t o = static_cast<std::ptrdiff_t>(y) * rowStride + static_cast<std::ptrdiff_t>(x) * pixelStride;
            const std::size_t i = static_cast<std::size_t>(y) * w + x;
            const float alpha = a[o] / 255.0f;
            pa[i] = a[o];
            pr[i] = r[o] * alpha;  // premultiply
            pg[i] = g[o] * alpha;
            pb[i] = b[o] * alpha;
        }
    }
    blurPlane(pa.data(), tmp.data(), w, h, radii, clamp);
    blurPlane(pr.data(), tmp.data(), w, h, radii, clamp);
    blurPlane(pg.data(), tmp.data(), w, h, radii, clamp);
    blurPlane(pb.data(), tmp.data(), w, h, radii, clamp);
    for (int y = 0; y < h; ++y) {
        for (int x = 0; x < w; ++x) {
            const std::ptrdiff_t o = static_cast<std::ptrdiff_t>(y) * rowStride + static_cast<std::ptrdiff_t>(x) * pixelStride;
            const std::size_t i = static_cast<std::size_t>(y) * w + x;
            const float alpha = pa[i];
            const float un = alpha > 0.5f ? 255.0f / alpha : 0.0f;
            a[o] = toByte(alpha);
            r[o] = toByte(pr[i] * un);
            g[o] = toByte(pg[i] * un);
            b[o] = toByte(pb[i] * un);
        }
    }
}

} // namespace

void blurRGBA(uint8_t* rgba, int w, int h, int stride, float sigma) {
    blurChannels(rgba, rgba + 1, rgba + 2, rgba + 3, w, h, 4, stride, sigma, true);
}

void blurARGB(uint32_t* argb, int w, int h, float sigma) {
    // Work on a byte view; the channel order does not matter except for knowing which is alpha.
    std::vector<uint8_t> bytes(static_cast<std::size_t>(w) * h * 4);
    for (std::size_t i = 0; i < static_cast<std::size_t>(w) * h; ++i) {
        const uint32_t c = argb[i];
        bytes[i * 4] = static_cast<uint8_t>(c >> 16);
        bytes[i * 4 + 1] = static_cast<uint8_t>(c >> 8);
        bytes[i * 4 + 2] = static_cast<uint8_t>(c);
        bytes[i * 4 + 3] = static_cast<uint8_t>(c >> 24);
    }
    blurRGBA(bytes.data(), w, h, w * 4, sigma);
    for (std::size_t i = 0; i < static_cast<std::size_t>(w) * h; ++i) {
        argb[i] = (static_cast<uint32_t>(bytes[i * 4 + 3]) << 24) | (static_cast<uint32_t>(bytes[i * 4]) << 16) |
                  (static_cast<uint32_t>(bytes[i * 4 + 1]) << 8) | bytes[i * 4 + 2];
    }
}

void blurAlpha(uint8_t* a, int w, int h, int stride, float sigma) {
    if (w <= 0 || h <= 0 || sigma < 0.3f) return;
    int radii[3];
    boxesForGauss(sigma, radii);
    const std::size_t n = static_cast<std::size_t>(w) * h;
    std::vector<float> p(n), tmp(n);
    for (int y = 0; y < h; ++y)
        for (int x = 0; x < w; ++x) p[static_cast<std::size_t>(y) * w + x] = a[static_cast<std::ptrdiff_t>(y) * stride + x];
    blurPlane(p.data(), tmp.data(), w, h, radii, false);
    for (int y = 0; y < h; ++y)
        for (int x = 0; x < w; ++x) a[static_cast<std::ptrdiff_t>(y) * stride + x] = toByte(p[static_cast<std::size_t>(y) * w + x]);
}

} // namespace nativeui
