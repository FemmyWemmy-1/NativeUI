// Signed-distance-field rasteriser that turns UI shapes into anti-aliased coverage quads.
//
// Minecraft's GUI pipeline is happiest with axis-aligned coloured rectangles, so instead of
// shipping custom shaders NativeUI evaluates the shape's SDF here (in native code) and emits
// the minimal set of rectangles that reproduce it at pixel precision:
//   * rows are walked top to bottom; for every row only the "bands" where a boundary can lie
//     are sampled per pixel, the long runs between them get a single SDF sample;
//   * neighbouring pixels with equal coverage are merged horizontally;
//   * consecutive rows that produce identical runs are merged vertically.
// A 300x200 rounded panel typically turns into ~100 quads.
#include "nativeui/core.hpp"

#include <algorithm>
#include <cmath>
#include <vector>

namespace nativeui {

namespace {

constexpr float COVERAGE_LEVELS = 128.0f;
constexpr double DEG = 3.14159265358979323846 / 180.0;

struct Band { float a, b; };

class Shape {
public:
    float minX = 0, minY = 0, maxX = 0, maxY = 0;
    virtual ~Shape() = default;
    virtual float sd(float x, float y) const = 0;
    // Appends x-intervals in which a non-horizontal boundary may lie for y in [ya, yb].
    virtual void bands(float ya, float yb, std::vector<Band>& out) const = 0;
};

RectRadii clampRadii(float w, float h, RectRadii r) {
    const float m = std::max(0.0f, std::min(w, h) * 0.5f);
    auto c = [m](float v) { return v < 0.0f ? 0.0f : (v > m ? m : v); };
    return {c(r.tl), c(r.tr), c(r.br), c(r.bl)};
}

class RoundRect final : public Shape {
public:
    float x, y, w, h;
    RectRadii r;

    RoundRect(float x_, float y_, float w_, float h_, RectRadii r_)
        : x(x_), y(y_), w(std::max(0.0f, w_)), h(std::max(0.0f, h_)), r(clampRadii(std::max(0.0f, w_), std::max(0.0f, h_), r_)) {
        minX = x; minY = y; maxX = x + w; maxY = y + h;
    }

    float sd(float px, float py) const override { return sdRoundedRect(px, py, x, y, w, h, r); }

    void bands(float ya, float yb, std::vector<Band>& out) const override {
        if (w <= 0.0f || h <= 0.0f) return;
        const float top = y, bottom = y + h;
        const float y0 = std::max(ya, top), y1 = std::min(yb, bottom);
        if (y0 > y1) return;
        float ys[6] = {y0, y1, top + r.tl, bottom - r.bl, top + r.tr, bottom - r.br};
        float lMin = 1e30f, lMax = -1e30f, rMin = 1e30f, rMax = -1e30f;
        for (float s : ys) {
            if (s < y0 || s > y1) continue;
            const float l = leftAt(s), rr = rightAt(s);
            lMin = std::min(lMin, l); lMax = std::max(lMax, l);
            rMin = std::min(rMin, rr); rMax = std::max(rMax, rr);
        }
        out.push_back({lMin, lMax});
        out.push_back({rMin, rMax});
    }

private:
    static float arcInset(float radius, float dy) {
        return radius - std::sqrt(std::max(0.0f, radius * radius - dy * dy));
    }
    float leftAt(float py) const {
        if (r.tl > 0.0f && py < y + r.tl) return x + arcInset(r.tl, y + r.tl - py);
        if (r.bl > 0.0f && py > y + h - r.bl) return x + arcInset(r.bl, py - (y + h - r.bl));
        return x;
    }
    float rightAt(float py) const {
        if (r.tr > 0.0f && py < y + r.tr) return x + w - arcInset(r.tr, y + r.tr - py);
        if (r.br > 0.0f && py > y + h - r.br) return x + w - arcInset(r.br, py - (y + h - r.br));
        return x + w;
    }
};

// A minus B (used for outlines and for shadows that must not darken the glass above them).
class Difference final : public Shape {
public:
    const Shape& a;
    const Shape& b;
    Difference(const Shape& a_, const Shape& b_) : a(a_), b(b_) {
        minX = a.minX; minY = a.minY; maxX = a.maxX; maxY = a.maxY;
    }
    float sd(float px, float py) const override { return std::max(a.sd(px, py), -b.sd(px, py)); }
    void bands(float ya, float yb, std::vector<Band>& out) const override {
        a.bands(ya, yb, out);
        b.bands(ya, yb, out);
    }
};

// Ring sector with round caps (after Inigo Quilez' sdArc). Angles: 0 = 12 o'clock, clockwise.
class Arc final : public Shape {
public:
    float cx, cy, radius, half;
    bool full;
    double midSin, midCos, apSin, apCos;

    Arc(float cx_, float cy_, float radius_, float thickness, float startDeg, float sweepDeg)
        : cx(cx_), cy(cy_), radius(radius_), half(std::max(0.0f, thickness) * 0.5f) {
        const double sweep = std::fabs(static_cast<double>(sweepDeg));
        full = sweep >= 360.0;
        const double start = sweepDeg < 0.0f ? startDeg + sweepDeg : startDeg;
        const double mid = (start + sweep * 0.5) * DEG;
        midSin = std::sin(mid); midCos = std::cos(mid);
        const double ap = sweep * 0.5 * DEG;
        apSin = std::sin(ap); apCos = std::cos(ap);
        minX = cx - radius - half; maxX = cx + radius + half;
        minY = cy - radius - half; maxY = cy + radius + half;
    }

    float sd(float px, float py) const override {
        const double dx = px - cx, dy = py - cy;
        if (full) return static_cast<float>(std::fabs(std::sqrt(dx * dx + dy * dy) - radius) - half);
        // Rotate so the arc's middle direction maps to +Y of the canonical frame.
        const double qy = dx * midSin - dy * midCos;
        const double qx = std::fabs(dx * midCos + dy * midSin);
        if (apCos * qx > apSin * qy) {
            const double ex = qx - apSin * radius, ey = qy - apCos * radius;
            return static_cast<float>(std::sqrt(ex * ex + ey * ey) - half);
        }
        return static_cast<float>(std::fabs(std::sqrt(qx * qx + qy * qy) - radius) - half);
    }

    void bands(float ya, float yb, std::vector<Band>& out) const override {
        if (yb < minY || ya > maxY) return;
        out.push_back({minX, maxX});
    }
};

// Open polyline stroke with round caps and joins: the union of one capsule per segment.
// A single point draws a dot.
class Polyline final : public Shape {
public:
    const float* pts;
    int n;
    float half;
    std::vector<float> boxes;  // per segment: minX, minY, maxX, maxY

    Polyline(const float* pts_, int n_, float thickness) : pts(pts_), n(n_), half(std::max(0.0f, thickness) * 0.5f) {
        minX = minY = 1e30f;
        maxX = maxY = -1e30f;
        for (int i = 0; i < n; ++i) {
            minX = std::min(minX, pts[2 * i]); maxX = std::max(maxX, pts[2 * i]);
            minY = std::min(minY, pts[2 * i + 1]); maxY = std::max(maxY, pts[2 * i + 1]);
        }
        minX -= half; minY -= half; maxX += half; maxY += half;
        const int segments = n > 1 ? n - 1 : 1;
        boxes.resize(4 * static_cast<std::size_t>(segments));
        for (int i = 0; i < segments; ++i) {
            const int j = n > 1 ? i + 1 : i;
            boxes[4 * i] = std::min(pts[2 * i], pts[2 * j]);
            boxes[4 * i + 1] = std::min(pts[2 * i + 1], pts[2 * j + 1]);
            boxes[4 * i + 2] = std::max(pts[2 * i], pts[2 * j]);
            boxes[4 * i + 3] = std::max(pts[2 * i + 1], pts[2 * j + 1]);
        }
    }

    float sd(float px, float py) const override {
        float best = 1e30f;
        const int segments = n > 1 ? n - 1 : 1;
        for (int i = 0; i < segments; ++i) {
            // Skip segments whose bounding box is already farther away than the best match.
            const float* b = &boxes[4 * static_cast<std::size_t>(i)];
            const float ox = std::max(std::max(b[0] - px, px - b[2]), 0.0f);
            const float oy = std::max(std::max(b[1] - py, py - b[3]), 0.0f);
            if (ox * ox + oy * oy >= best) continue;
            const float ax = pts[2 * i], ay = pts[2 * i + 1];
            const float bx = n > 1 ? pts[2 * i + 2] : ax, by = n > 1 ? pts[2 * i + 3] : ay;
            const float abx = bx - ax, aby = by - ay, apx = px - ax, apy = py - ay;
            const float len2 = abx * abx + aby * aby;
            float t = len2 > 0.0f ? (apx * abx + apy * aby) / len2 : 0.0f;
            t = t < 0.0f ? 0.0f : (t > 1.0f ? 1.0f : t);
            const float dx = apx - abx * t, dy = apy - aby * t;
            best = std::min(best, dx * dx + dy * dy);
        }
        return std::sqrt(best) - half;
    }

    void bands(float ya, float yb, std::vector<Band>& out) const override {
        const int segments = n > 1 ? n - 1 : 1;
        for (int i = 0; i < segments; ++i) {
            const int j = n > 1 ? i + 1 : i;
            const float y0 = std::min(pts[2 * i + 1], pts[2 * j + 1]) - half;
            const float y1 = std::max(pts[2 * i + 1], pts[2 * j + 1]) + half;
            if (yb < y0 || ya > y1) continue;
            out.push_back({std::min(pts[2 * i], pts[2 * j]) - half, std::max(pts[2 * i], pts[2 * j]) + half});
        }
    }
};

struct Run { int x0, x1; float a; };

class Rasterizer {
public:
    Rasterizer(QuadSink& sink, float feather, float alphaScale)
        : sink_(sink), feather_(feather), alphaScale_(alphaScale) {}

    void raster(const Shape& s) {
        if (!(s.maxX > s.minX) || !(s.maxY > s.minY)) return;
        const float pad = feather_ > 0.0f ? feather_ : 0.0f;
        const float reach = 1.0f + pad;
        const int yStart = static_cast<int>(std::floor(s.minY - pad));
        const int yEnd = static_cast<int>(std::ceil(s.maxY + pad));
        const int xStart = static_cast<int>(std::floor(s.minX - pad));
        const int xEnd = static_cast<int>(std::ceil(s.maxX + pad));

        prev_.clear();
        prevY_ = yStart;
        for (int py = yStart; py < yEnd; ++py) {
            cur_.clear();
            bands_.clear();
            s.bands(static_cast<float>(py) - reach, static_cast<float>(py + 1) + reach, bands_);
            mergeBands(xStart, xEnd, reach);

            const float yc = static_cast<float>(py) + 0.5f;
            int x = xStart;
            for (const Band& b : bands_) {
                const int ba = static_cast<int>(b.a), bb = static_cast<int>(b.b);
                if (ba > x) emit(x, ba, coverage(s, x + (ba - x) / 2 + 0.5f, yc));
                for (int px = std::max(x, ba); px < bb; ++px) emit(px, px + 1, coverage(s, px + 0.5f, yc));
                x = std::max(x, bb);
            }
            if (xEnd > x) emit(x, xEnd, coverage(s, x + (xEnd - x) / 2 + 0.5f, yc));

            if (!sameRuns()) {
                flush(py);
                prev_.swap(cur_);
                prevY_ = py;
            }
        }
        flush(yEnd);
    }

private:
    QuadSink& sink_;
    float feather_, alphaScale_;
    std::vector<Band> bands_;
    std::vector<Run> prev_, cur_;
    int prevY_ = 0;

    float coverage(const Shape& s, float px, float py) const {
        const float d = s.sd(px, py);
        if (feather_ <= 0.0f) return d <= 0.0f ? 1.0f : 0.0f;
        float c = 0.5f - d / feather_;
        c = c < 0.0f ? 0.0f : (c > 1.0f ? 1.0f : c);
        return std::round(c * COVERAGE_LEVELS) / COVERAGE_LEVELS;
    }

    void emit(int x0, int x1, float a) {
        if (a <= 0.0f || x1 <= x0) return;
        if (!cur_.empty() && cur_.back().x1 == x0 && cur_.back().a == a) { cur_.back().x1 = x1; return; }
        cur_.push_back({x0, x1, a});
    }

    // Expand raw boundary extents by `reach`, snap outward to pixels, clip and merge overlaps.
    void mergeBands(int xStart, int xEnd, float reach) {
        for (Band& b : bands_) {
            b.a = std::max(static_cast<float>(xStart), std::floor(b.a - reach));
            b.b = std::min(static_cast<float>(xEnd), std::ceil(b.b + reach));
        }
        std::sort(bands_.begin(), bands_.end(), [](const Band& l, const Band& r) { return l.a < r.a; });
        std::size_t n = 0;
        for (const Band& b : bands_) {
            if (b.b <= b.a) continue;
            if (n > 0 && b.a <= bands_[n - 1].b) bands_[n - 1].b = std::max(bands_[n - 1].b, b.b);
            else bands_[n++] = b;
        }
        bands_.resize(n);
    }

    bool sameRuns() const {
        if (prev_.size() != cur_.size()) return false;
        for (std::size_t i = 0; i < cur_.size(); ++i) {
            if (prev_[i].x0 != cur_[i].x0 || prev_[i].x1 != cur_[i].x1 || prev_[i].a != cur_[i].a) return false;
        }
        return true;
    }

    void flush(int yEnd) {
        for (const Run& r : prev_) {
            sink_.push(static_cast<float>(r.x0), static_cast<float>(prevY_), static_cast<float>(r.x1),
                       static_cast<float>(yEnd), r.a * alphaScale_);
        }
        prev_.clear();
    }
};

} // namespace

float sdRoundedRect(float px, float py, float x, float y, float w, float h, RectRadii rr) {
    const RectRadii r = clampRadii(w, h, rr);
    const float hw = w * 0.5f, hh = h * 0.5f;
    const float qx0 = px - (x + hw), qy0 = py - (y + hh);
    const float rad = qx0 > 0.0f ? (qy0 > 0.0f ? r.br : r.tr) : (qy0 > 0.0f ? r.bl : r.tl);
    const float qx = std::fabs(qx0) - hw + rad, qy = std::fabs(qy0) - hh + rad;
    const float ox = std::max(qx, 0.0f), oy = std::max(qy, 0.0f);
    return std::min(std::max(qx, qy), 0.0f) + std::sqrt(ox * ox + oy * oy) - rad;
}

int rasterRoundedRect(float x, float y, float w, float h, RectRadii r, float feather, QuadSink& sink) {
    RoundRect shape(x, y, w, h, r);
    Rasterizer(sink, feather, 1.0f).raster(shape);
    return sink.count;
}

int rasterRoundedRing(float x, float y, float w, float h, RectRadii r, float thickness, float feather, QuadSink& sink) {
    RoundRect outer(x, y, w, h, r);
    const float t = std::max(0.0f, thickness);
    RoundRect inner(x + t, y + t, w - 2 * t, h - 2 * t,
                    {std::max(0.0f, outer.r.tl - t), std::max(0.0f, outer.r.tr - t),
                     std::max(0.0f, outer.r.br - t), std::max(0.0f, outer.r.bl - t)});
    if (inner.w <= 0.0f || inner.h <= 0.0f) {
        Rasterizer(sink, feather, 1.0f).raster(outer);
    } else {
        Difference ring(outer, inner);
        Rasterizer(sink, feather, 1.0f).raster(ring);
    }
    return sink.count;
}

int rasterArc(float cx, float cy, float radius, float thickness, float startDeg, float sweepDeg, float feather, QuadSink& sink) {
    if (sweepDeg == 0.0f || thickness <= 0.0f) return sink.count;
    Arc arc(cx, cy, radius, thickness, startDeg, sweepDeg);
    Rasterizer(sink, feather, 1.0f).raster(arc);
    return sink.count;
}

int rasterPolyline(const float* points, int count, float thickness, float feather, QuadSink& sink) {
    if (count <= 0 || count > MAX_POLYLINE_POINTS || !(thickness > 0.0f)) return sink.count;
    for (int i = 0; i < count * 2; ++i) {
        if (!std::isfinite(points[i])) return sink.count;
    }
    Polyline line(points, count, thickness);
    Rasterizer(sink, feather, 1.0f).raster(line);
    return sink.count;
}

// Soft drop shadow as a stack of hard-edged, expanding rounded rectangles whose individual
// alphas are solved so that the composited opacity follows a Gaussian falloff
// (0.5 * erfc(d / (sigma * sqrt 2)), sigma = blur / 2), i.e. what CSS box-shadow looks like.
int rasterShadow(float x, float y, float w, float h, RectRadii r, float blur, float spread, float opacity, bool cutout,
                 QuadSink& sink) {
    const RoundRect base(x, y, w, h, r);
    const RoundRect hole(x + 1, y + 1, w - 2, h - 2,
                         {std::max(0.0f, base.r.tl - 1), std::max(0.0f, base.r.tr - 1),
                          std::max(0.0f, base.r.br - 1), std::max(0.0f, base.r.bl - 1)});
    opacity = opacity < 0.0f ? 0.0f : (opacity > 1.0f ? 1.0f : opacity);

    auto layer = [&](float e, float alpha) {
        if (alpha <= 0.0f) return;
        RoundRect shape(x - e, y - e, w + 2 * e, h + 2 * e,
                        {std::max(0.0f, base.r.tl + e), std::max(0.0f, base.r.tr + e),
                         std::max(0.0f, base.r.br + e), std::max(0.0f, base.r.bl + e)});
        if (shape.w <= 0.0f || shape.h <= 0.0f) return;
        if (cutout && hole.w > 0.0f && hole.h > 0.0f) {
            Difference d(shape, hole);
            Rasterizer(sink, 0.0f, alpha).raster(d);
        } else {
            Rasterizer(sink, 0.0f, alpha).raster(shape);
        }
    };

    if (blur <= 0.5f) {
        layer(spread, opacity);
        return sink.count;
    }

    const int layers = std::max(2, std::min(16, static_cast<int>(std::lround(blur / 2.0f))));
    const double sigma = blur * 0.5;
    const double step = 2.0 * blur / layers;
    std::vector<double> edge(layers), target(layers), alpha(layers);
    for (int k = 0; k < layers; ++k) {
        edge[k] = spread - blur + step * (k + 1);
        const double mid = edge[k] - step * 0.5 - spread;
        target[k] = opacity * 0.5 * std::erfc(mid / (sigma * 1.4142135623730951));
    }
    alpha[layers - 1] = target[layers - 1];
    for (int k = layers - 2; k >= 0; --k) {
        const double outer = target[k + 1];
        alpha[k] = outer >= 1.0 ? 0.0 : std::max(0.0, 1.0 - (1.0 - target[k]) / (1.0 - outer));
    }
    for (int k = 0; k < layers; ++k) {
        if (cutout && edge[k] <= 0.0) continue;  // fully hidden under the cut-out
        layer(static_cast<float>(edge[k]), static_cast<float>(alpha[k]));
    }
    return sink.count;
}

} // namespace nativeui
