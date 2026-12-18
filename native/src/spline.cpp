// Spline maths for animation: keyframe curves (1D, value over time) and 2D motion paths.
//
// Keyframes interpolate with cubic Hermite segments whose tangents come from either
// finite differences (Catmull-Rom style, smooth but may overshoot between keys) or the
// Fritsch-Carlson method (monotone: never overshoots, so a value that only rises between
// keys never dips). Each segment can also remap its local time through a cubic-bezier curve,
// like per-keyframe timing functions in CSS.
//
// Paths are flattened into evenly spaced parameter samples carrying cumulative arc length,
// which lets callers move along them at constant speed. Catmull-Rom paths are centripetal
// (alpha = 0.5), which never forms cusps or self-intersections within a segment.
#include "nativeui/core.hpp"

#include <algorithm>
#include <cmath>
#include <vector>

namespace nativeui {

namespace {

double slope(const float* t, const float* v, int a, int b) {
    const double h = static_cast<double>(t[b]) - t[a];
    return h > 0.0 ? (static_cast<double>(v[b]) - v[a]) / h : 0.0;
}

void computeTangents(int kind, const float* t, const float* v, int n, std::vector<double>& m) {
    m.assign(static_cast<std::size_t>(n), 0.0);
    if (n < 2) return;
    if (kind == KEYS_CATMULL_ROM) {
        m[0] = slope(t, v, 0, 1);
        m[n - 1] = slope(t, v, n - 2, n - 1);
        for (int i = 1; i < n - 1; ++i) m[i] = slope(t, v, i - 1, i + 1);
        return;
    }
    // Fritsch-Carlson monotone cubic interpolation.
    std::vector<double> delta(static_cast<std::size_t>(n - 1));
    for (int i = 0; i < n - 1; ++i) delta[i] = slope(t, v, i, i + 1);
    m[0] = delta[0];
    m[n - 1] = delta[n - 2];
    for (int i = 1; i < n - 1; ++i) {
        m[i] = (delta[i - 1] * delta[i] <= 0.0) ? 0.0 : (delta[i - 1] + delta[i]) * 0.5;
    }
    for (int i = 0; i < n - 1; ++i) {
        if (delta[i] == 0.0) {
            m[i] = 0.0;
            m[i + 1] = 0.0;
            continue;
        }
        const double a = m[i] / delta[i], b = m[i + 1] / delta[i];
        const double s = a * a + b * b;
        if (s > 9.0) {
            const double tau = 3.0 / std::sqrt(s);
            m[i] = tau * a * delta[i];
            m[i + 1] = tau * b * delta[i];
        }
    }
}

struct Vec { double x, y; };

Vec lerp(Vec a, Vec b, double ta, double tb, double t) {
    const double span = tb - ta;
    const double wa = (tb - t) / span, wb = (t - ta) / span;
    return {a.x * wa + b.x * wb, a.y * wa + b.y * wb};
}

double knot(Vec a, Vec b) {
    const double dx = b.x - a.x, dy = b.y - a.y;
    return std::max(std::pow(dx * dx + dy * dy, 0.25), 1e-4);  // |b - a|^0.5 (centripetal)
}

// Barry-Goldman pyramid for a centripetal Catmull-Rom segment between p1 and p2.
Vec catmullRom(Vec p0, Vec p1, Vec p2, Vec p3, double u) {
    const double t0 = 0.0, t1 = t0 + knot(p0, p1), t2 = t1 + knot(p1, p2), t3 = t2 + knot(p2, p3);
    const double t = t1 + (t2 - t1) * u;
    const Vec a1 = lerp(p0, p1, t0, t1, t), a2 = lerp(p1, p2, t1, t2, t), a3 = lerp(p2, p3, t2, t3, t);
    const Vec b1 = lerp(a1, a2, t0, t2, t), b2 = lerp(a2, a3, t1, t3, t);
    return lerp(b1, b2, t1, t2, t);
}

Vec bezier(Vec p0, Vec c1, Vec c2, Vec p1, double u) {
    const double v = 1.0 - u;
    const double w0 = v * v * v, w1 = 3.0 * v * v * u, w2 = 3.0 * v * u * u, w3 = u * u * u;
    return {w0 * p0.x + w1 * c1.x + w2 * c2.x + w3 * p1.x, w0 * p0.y + w1 * c1.y + w2 * c2.y + w3 * p1.y};
}

} // namespace

void sampleKeyframes(int kind, const float* times, const float* values, int n, const float* ease, const float* queries,
                     float* out, int count) {
    if (count <= 0) return;
    if (n <= 0) {
        for (int k = 0; k < count; ++k) out[k] = 0.0f;
        return;
    }
    std::vector<double> m;
    if (kind == KEYS_CATMULL_ROM || kind == KEYS_MONOTONE) computeTangents(kind, times, values, n, m);
    for (int k = 0; k < count; ++k) {
        const double q = queries[k];
        if (n == 1 || !(q > times[0])) { out[k] = values[0]; continue; }
        if (q >= times[n - 1]) { out[k] = values[n - 1]; continue; }
        int lo = 0, hi = n - 1;  // times[lo] <= q < times[hi]
        while (hi - lo > 1) {
            const int mid = (lo + hi) >> 1;
            if (times[mid] <= q) lo = mid; else hi = mid;
        }
        const double h = static_cast<double>(times[hi]) - times[lo];
        if (!(h > 0.0)) { out[k] = values[hi]; continue; }
        double u = (q - times[lo]) / h;
        if (ease != nullptr) {
            const float* e = ease + 4 * static_cast<std::ptrdiff_t>(lo);
            u = cubicBezier(e[0], e[1], e[2], e[3], u);
        }
        const double v0 = values[lo], v1 = values[hi];
        double r;
        switch (kind) {
            case KEYS_STEP: r = u >= 1.0 ? v1 : v0; break;
            case KEYS_CATMULL_ROM:
            case KEYS_MONOTONE: {
                const double u2 = u * u, u3 = u2 * u;
                const double h00 = 2.0 * u3 - 3.0 * u2 + 1.0, h10 = u3 - 2.0 * u2 + u;
                const double h01 = -2.0 * u3 + 3.0 * u2, h11 = u3 - u2;
                r = h00 * v0 + h10 * h * m[lo] + h01 * v1 + h11 * h * m[hi];
                break;
            }
            default: r = v0 + (v1 - v0) * u; break;
        }
        out[k] = static_cast<float>(r);
    }
}

int pathSegments(int kind, int n, bool closed) {
    if (n < 2) return 0;
    if (kind == PATH_BEZIER) return (n - 1) / 3;
    return closed && n > 2 ? n : n - 1;
}

int flattenPath(int kind, const float* points, int n, bool closed, int samplesPerSegment, float* out, int capacity) {
    n = std::min(n, MAX_PATH_POINTS);
    const int segments = pathSegments(kind, n, closed);
    if (segments <= 0) {
        if (n == 1 && capacity >= 1) { out[0] = points[0]; out[1] = points[1]; out[2] = 0.0f; }
        return n == 1 ? 1 : 0;
    }
    const int per = std::min(std::max(samplesPerSegment, 1), 1024);
    const bool wrap = closed && kind != PATH_BEZIER && n > 2;
    auto pt = [&](int i) -> Vec {
        if (wrap) i = ((i % n) + n) % n;
        return {points[2 * i], points[2 * i + 1]};
    };
    const int total = segments * per + 1;
    double length = 0.0;
    Vec prev{0.0, 0.0};
    for (int k = 0; k < total; ++k) {
        const int seg = std::min(k / per, segments - 1);
        const double u = static_cast<double>(k - seg * per) / per;
        Vec p;
        if (kind == PATH_BEZIER) {
            const int b = seg * 3;
            p = bezier(pt(b), pt(b + 1), pt(b + 2), pt(b + 3), u);
        } else if (kind == PATH_CATMULL_ROM) {
            const Vec p1 = pt(seg), p2 = pt(seg + 1);
            const Vec p0 = (seg > 0 || wrap) ? pt(seg - 1) : Vec{2.0 * p1.x - p2.x, 2.0 * p1.y - p2.y};
            const Vec p3 = (seg + 2 < n || wrap) ? pt(seg + 2) : Vec{2.0 * p2.x - p1.x, 2.0 * p2.y - p1.y};
            p = catmullRom(p0, p1, p2, p3, u);
        } else {
            const Vec a = pt(seg), b = pt(seg + 1);
            p = {a.x + (b.x - a.x) * u, a.y + (b.y - a.y) * u};
        }
        if (k > 0) length += std::hypot(p.x - prev.x, p.y - prev.y);
        prev = p;
        if (k < capacity) {
            out[3 * k] = static_cast<float>(p.x);
            out[3 * k + 1] = static_cast<float>(p.y);
            out[3 * k + 2] = static_cast<float>(length);
        }
    }
    return total;
}

} // namespace nativeui
