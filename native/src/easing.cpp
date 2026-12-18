#include "nativeui/core.hpp"

#include <cmath>

namespace nativeui {

namespace {
constexpr double PI = 3.14159265358979323846;
constexpr double C1 = 1.70158;
constexpr double C2 = C1 * 1.525;
constexpr double C3 = C1 + 1.0;
constexpr double C4 = (2.0 * PI) / 3.0;
constexpr double C5 = (2.0 * PI) / 4.5;

double outBounce(double x) {
    const double n1 = 7.5625, d1 = 2.75;
    if (x < 1.0 / d1) return n1 * x * x;
    if (x < 2.0 / d1) { x -= 1.5 / d1; return n1 * x * x + 0.75; }
    if (x < 2.5 / d1) { x -= 2.25 / d1; return n1 * x * x + 0.9375; }
    x -= 2.625 / d1;
    return n1 * x * x + 0.984375;
}
} // namespace

// Solves a CSS-style cubic-bezier timing function for x = t, returns y.
// Newton-Raphson with a bisection fallback, identical in the Java backend.
double cubicBezier(double x1, double y1, double x2, double y2, double t) {
    if (t <= 0.0) return 0.0;
    if (t >= 1.0) return 1.0;
    const double cx = 3.0 * x1, bx = 3.0 * (x2 - x1) - cx, ax = 1.0 - cx - bx;
    const double cy = 3.0 * y1, by = 3.0 * (y2 - y1) - cy, ay = 1.0 - cy - by;
    auto sampleX = [&](double s) { return ((ax * s + bx) * s + cx) * s; };
    auto sampleDX = [&](double s) { return (3.0 * ax * s + 2.0 * bx) * s + cx; };

    double s = t;
    bool solved = false;
    for (int i = 0; i < 8; ++i) {
        const double err = sampleX(s) - t;
        if (std::fabs(err) < 1e-7) { solved = true; break; }
        const double d = sampleDX(s);
        if (std::fabs(d) < 1e-6) break;
        s -= err / d;
    }
    if (!solved) {
        double lo = 0.0, hi = 1.0;
        s = t;
        for (int i = 0; i < 32; ++i) {
            const double x = sampleX(s);
            if (std::fabs(x - t) < 1e-7) break;
            if (x < t) lo = s; else hi = s;
            s = 0.5 * (lo + hi);
        }
    }
    return ((ay * s + by) * s + cy) * s;
}

double ease(int type, double x) {
    if (x <= 0.0) return 0.0;
    if (x >= 1.0) return 1.0;
    switch (type) {
        case LINEAR: return x;
        case IN_QUAD: return x * x;
        case OUT_QUAD: return 1.0 - (1.0 - x) * (1.0 - x);
        case IN_OUT_QUAD: return x < 0.5 ? 2.0 * x * x : 1.0 - std::pow(-2.0 * x + 2.0, 2.0) / 2.0;
        case IN_CUBIC: return x * x * x;
        case OUT_CUBIC: return 1.0 - std::pow(1.0 - x, 3.0);
        case IN_OUT_CUBIC: return x < 0.5 ? 4.0 * x * x * x : 1.0 - std::pow(-2.0 * x + 2.0, 3.0) / 2.0;
        case IN_QUART: return x * x * x * x;
        case OUT_QUART: return 1.0 - std::pow(1.0 - x, 4.0);
        case IN_OUT_QUART: return x < 0.5 ? 8.0 * x * x * x * x : 1.0 - std::pow(-2.0 * x + 2.0, 4.0) / 2.0;
        case IN_QUINT: return x * x * x * x * x;
        case OUT_QUINT: return 1.0 - std::pow(1.0 - x, 5.0);
        case IN_OUT_QUINT: return x < 0.5 ? 16.0 * x * x * x * x * x : 1.0 - std::pow(-2.0 * x + 2.0, 5.0) / 2.0;
        case IN_SINE: return 1.0 - std::cos((x * PI) / 2.0);
        case OUT_SINE: return std::sin((x * PI) / 2.0);
        case IN_OUT_SINE: return -(std::cos(PI * x) - 1.0) / 2.0;
        case IN_EXPO: return std::pow(2.0, 10.0 * x - 10.0);
        case OUT_EXPO: return 1.0 - std::pow(2.0, -10.0 * x);
        case IN_OUT_EXPO:
            return x < 0.5 ? std::pow(2.0, 20.0 * x - 10.0) / 2.0 : (2.0 - std::pow(2.0, -20.0 * x + 10.0)) / 2.0;
        case IN_CIRC: return 1.0 - std::sqrt(1.0 - x * x);
        case OUT_CIRC: return std::sqrt(1.0 - (x - 1.0) * (x - 1.0));
        case IN_OUT_CIRC:
            return x < 0.5 ? (1.0 - std::sqrt(1.0 - std::pow(2.0 * x, 2.0))) / 2.0
                           : (std::sqrt(1.0 - std::pow(-2.0 * x + 2.0, 2.0)) + 1.0) / 2.0;
        case IN_BACK: return C3 * x * x * x - C1 * x * x;
        case OUT_BACK: return 1.0 + C3 * std::pow(x - 1.0, 3.0) + C1 * std::pow(x - 1.0, 2.0);
        case IN_OUT_BACK:
            return x < 0.5 ? (std::pow(2.0 * x, 2.0) * ((C2 + 1.0) * 2.0 * x - C2)) / 2.0
                           : (std::pow(2.0 * x - 2.0, 2.0) * ((C2 + 1.0) * (x * 2.0 - 2.0) + C2) + 2.0) / 2.0;
        case IN_ELASTIC: return -std::pow(2.0, 10.0 * x - 10.0) * std::sin((x * 10.0 - 10.75) * C4);
        case OUT_ELASTIC: return std::pow(2.0, -10.0 * x) * std::sin((x * 10.0 - 0.75) * C4) + 1.0;
        case IN_OUT_ELASTIC:
            return x < 0.5 ? -(std::pow(2.0, 20.0 * x - 10.0) * std::sin((20.0 * x - 11.125) * C5)) / 2.0
                           : (std::pow(2.0, -20.0 * x + 10.0) * std::sin((20.0 * x - 11.125) * C5)) / 2.0 + 1.0;
        case IN_BOUNCE: return 1.0 - outBounce(1.0 - x);
        case OUT_BOUNCE: return outBounce(x);
        case IN_OUT_BOUNCE:
            return x < 0.5 ? (1.0 - outBounce(1.0 - 2.0 * x)) / 2.0 : (1.0 + outBounce(2.0 * x - 1.0)) / 2.0;
        case SMOOTHSTEP: return x * x * (3.0 - 2.0 * x);
        case SMOOTHERSTEP: return x * x * x * (x * (x * 6.0 - 15.0) + 10.0);
        case EMPHASIZED: return cubicBezier(0.2, 0.0, 0.0, 1.0, x);
        case FLUENT: return cubicBezier(0.1, 0.9, 0.2, 1.0, x);
        default: return x;
    }
}

} // namespace nativeui
