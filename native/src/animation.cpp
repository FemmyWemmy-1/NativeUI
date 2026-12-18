#include "nativeui/core.hpp"

#include <algorithm>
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
        const int easing = static_cast<int>(s[A_EASING]);
        const double eased = easing == EASE_CUSTOM_BEZIER
                                 ? cubicBezier(s[A_BEZIER_X1], s[A_BEZIER_Y1], s[A_BEZIER_X2], s[A_BEZIER_Y2], t)
                                 : ease(easing, t);
        s[A_VALUE] = static_cast<float>(from + (static_cast<double>(s[A_TARGET]) - from) * eased);
        s[A_FLAGS] = 0.0f;
    }
    s[A_ELAPSED] = static_cast<float>(elapsed);
    s[A_VELOCITY] = dt > 0.0 ? static_cast<float>((s[A_VALUE] - previous) / dt) : 0.0f;
}

// Decay hands over to the spring stored in the same slot to pull the value back to a bound.
void springToBound(float* s, double bound) {
    s[A_MODE] = static_cast<float>(MODE_SPRING);
    s[A_TARGET] = static_cast<float>(bound);
    s[A_FLAGS] = 0.0f;
}

// Inertia ("fling"): velocity decays exponentially with time constant tau, which has the exact
// solution x(t) = x0 + v0 * tau * (1 - e^(-t / tau)). The value comes to rest at x0 + v0 * tau.
// When bounded, crossing a bound switches to a spring back to it (rubber banding), carrying
// the velocity it had at the crossing.
void stepDecay(float* s, double dt) {
    const double tau = s[A_DURATION] > 0.0f ? s[A_DURATION] : 0.325;
    const bool bounded = (static_cast<int>(s[A_FLAGS]) & FLAG_BOUNDED) != 0;
    const double lo = s[A_MIN], hi = s[A_MAX];
    const double x0 = s[A_VALUE], v0 = s[A_VELOCITY];
    const double precision = s[A_PRECISION] > 0.0f ? s[A_PRECISION] : 1e-3;
    if (bounded && (x0 < lo || x0 > hi)) {
        springToBound(s, x0 < lo ? lo : hi);
        stepSpring(s, dt);
        return;
    }
    const double e = std::exp(-dt / tau);
    const double x = x0 + v0 * tau * (1.0 - e);
    const double v = v0 * e;
    if (bounded && (x < lo || x > hi)) {
        const double b = x < lo ? lo : hi;
        const double r = 1.0 - (b - x0) / (v0 * tau);  // e^(-tHit / tau)
        double tHit = r > 0.0 ? -tau * std::log(r) : dt;
        tHit = std::min(std::max(tHit, 0.0), dt);
        s[A_VALUE] = static_cast<float>(b);
        s[A_VELOCITY] = static_cast<float>(v0 * std::exp(-tHit / tau));
        springToBound(s, b);
        stepSpring(s, dt - tHit);
        return;
    }
    double rest = x + v * tau;
    if (bounded) rest = std::min(std::max(rest, lo), hi);
    const float flags = bounded ? static_cast<float>(FLAG_BOUNDED) : 0.0f;
    s[A_TARGET] = static_cast<float>(rest);
    if (std::fabs(v) < precision) {
        s[A_VALUE] = static_cast<float>(rest);
        s[A_VELOCITY] = 0.0f;
        s[A_FLAGS] = flags + static_cast<float>(FLAG_SETTLED);
    } else {
        s[A_VALUE] = static_cast<float>(x);
        s[A_VELOCITY] = static_cast<float>(v);
        s[A_FLAGS] = flags;
    }
}

// Falls towards the target under constant acceleration and bounces off it, losing speed by the
// restitution factor each time (a ball dropped on a floor). Each flight is solved exactly, so
// bounces are never missed however long the frame.
void stepGravity(float* s, double dt) {
    const double g = s[A_GRAVITY] > 0.0f ? s[A_GRAVITY] : 9.0;
    const double e = std::min(std::max(static_cast<double>(s[A_RESTITUTION]), 0.0), 0.98);
    const double precision = s[A_PRECISION] > 0.0f ? s[A_PRECISION] : 1e-3;
    const double target = s[A_TARGET];
    double dir = target > s[A_FROM] ? 1.0 : (target < s[A_FROM] ? -1.0 : 0.0);
    if (dir == 0.0) dir = s[A_VALUE] < target ? 1.0 : (s[A_VALUE] > target ? -1.0 : (s[A_VELOCITY] > 0.0f ? -1.0 : 1.0));
    double d = std::max(0.0, (target - s[A_VALUE]) * dir);  // height above the floor
    double u = s[A_VELOCITY] * dir;                         // speed towards the floor
    const double restSpeed = std::sqrt(2.0 * g * precision);
    double left = dt;
    bool settled = false;
    for (int bounce = 0; bounce < 64; ++bounce) {
        const double tHit = (-u + std::sqrt(u * u + 2.0 * g * d)) / g;
        if (tHit > left) {
            d -= u * left + 0.5 * g * left * left;
            u += g * left;
            left = 0.0;
            break;
        }
        left -= tHit;
        u = -e * (u + g * tHit);
        d = 0.0;
        if (-u < restSpeed) { settled = true; break; }
    }
    if (settled || left > 0.0) {
        s[A_VALUE] = static_cast<float>(target);
        s[A_VELOCITY] = 0.0f;
        s[A_FLAGS] = static_cast<float>(FLAG_SETTLED);
    } else {
        s[A_VALUE] = static_cast<float>(target - std::max(0.0, d) * dir);
        s[A_VELOCITY] = static_cast<float>(u * dir);
        s[A_FLAGS] = 0.0f;
    }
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
        else if (mode == MODE_DECAY) stepDecay(s, dt);
        else if (mode == MODE_GRAVITY) stepGravity(s, dt);
    }
}

} // namespace nativeui
