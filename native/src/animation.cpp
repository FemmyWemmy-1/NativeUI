#include "nativeui/core.hpp"

#include <cmath>

namespace nativeui {

namespace {

// Exact closed-form step of a damped harmonic oscillator, so springs stay stable at any
// frame rate (no integrator blow-up when the game hitches).
void stepSpring(float* s, double dt) {
    const double k = s[A_STIFFNESS] > 0.0f ? s[A_STIFFNESS] : 1.0;
    const double c = s[A_DAMPING] >= 0.0f ? s[A_DAMPING] : 0.0;
    const double m = s[A_MASS] > 0.0f ? s[A_MASS] : 1.0;
    const double target = s[A_TARGET];
    const double x0 = static_cast<double>(s[A_VALUE]) - target;
    const double v0 = s[A_VELOCITY];

    const double w0 = std::sqrt(k / m);
    const double zeta = c / (2.0 * std::sqrt(k * m));
    double x, v;

    if (zeta < 1.0 - 1e-6) {
        const double wd = w0 * std::sqrt(1.0 - zeta * zeta);
        const double env = std::exp(-zeta * w0 * dt);
        const double a = x0;
        const double b = (v0 + zeta * w0 * x0) / wd;
        const double cs = std::cos(wd * dt), sn = std::sin(wd * dt);
        x = env * (a * cs + b * sn);
        v = env * ((b * wd - zeta * w0 * a) * cs - (a * wd + zeta * w0 * b) * sn);
    } else if (zeta > 1.0 + 1e-6) {
        const double sq = std::sqrt(zeta * zeta - 1.0);
        const double r1 = -w0 * (zeta - sq);
        const double r2 = -w0 * (zeta + sq);
        const double c2 = (v0 - r1 * x0) / (r2 - r1);
        const double c1 = x0 - c2;
        const double e1 = std::exp(r1 * dt), e2 = std::exp(r2 * dt);
        x = c1 * e1 + c2 * e2;
        v = c1 * r1 * e1 + c2 * r2 * e2;
    } else {
        const double a = x0;
        const double b = v0 + w0 * x0;
        const double env = std::exp(-w0 * dt);
        x = (a + b * dt) * env;
        v = (b - w0 * (a + b * dt)) * env;
    }

    const double precision = s[A_PRECISION] > 0.0f ? s[A_PRECISION] : 1e-3;
    if (std::fabs(x) < precision && std::fabs(v) < precision) {
        s[A_VALUE] = static_cast<float>(target);
        s[A_VELOCITY] = 0.0f;
        s[A_FLAGS] = static_cast<float>(FLAG_SETTLED);
    } else {
        s[A_VALUE] = static_cast<float>(target + x);
        s[A_VELOCITY] = static_cast<float>(v);
        s[A_FLAGS] = 0.0f;
    }
}

void stepTween(float* s, double dt) {
    const double previous = s[A_VALUE];
    const double duration = s[A_DURATION];
    double elapsed = static_cast<double>(s[A_ELAPSED]) + dt;
    const double t = duration <= 0.0 ? 1.0 : elapsed / duration;
    if (t >= 1.0) {
        elapsed = duration;
        s[A_VALUE] = s[A_TARGET];
        s[A_FLAGS] = static_cast<float>(FLAG_SETTLED);
    } else {
        const double from = s[A_FROM];
        const double eased = ease(static_cast<int>(s[A_EASING]), t);
        s[A_VALUE] = static_cast<float>(from + (static_cast<double>(s[A_TARGET]) - from) * eased);
        s[A_FLAGS] = 0.0f;
    }
    s[A_ELAPSED] = static_cast<float>(elapsed);
    s[A_VELOCITY] = dt > 0.0 ? static_cast<float>((s[A_VALUE] - previous) / dt) : 0.0f;
}

} // namespace

void tickAnimations(float* state, int slots, float dtIn) {
    // Clamp huge frame gaps (world load, alt-tab) so tweens don't skip invisibly far.
    const double frame = dtIn < 0.0f ? 0.0 : (dtIn > 0.25f ? 0.25 : static_cast<double>(dtIn));
    for (int i = 0; i < slots; ++i) {
        float* s = state + static_cast<std::ptrdiff_t>(i) * ANIM_STRIDE;
        const int mode = static_cast<int>(s[A_MODE]);
        if (mode == MODE_FREE) continue;
        if ((static_cast<int>(s[A_FLAGS]) & FLAG_SETTLED) != 0) continue;

        double dt = frame;
        if (s[A_DELAY] > 0.0f) {
            const double left = static_cast<double>(s[A_DELAY]) - dt;
            if (left > 0.0) { s[A_DELAY] = static_cast<float>(left); continue; }
            s[A_DELAY] = 0.0f;
            dt = -left;
        }
        if (mode == MODE_TWEEN) stepTween(s, dt);
        else if (mode == MODE_SPRING) stepSpring(s, dt);
    }
}

} // namespace nativeui
