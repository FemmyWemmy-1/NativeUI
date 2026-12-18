package dev.nativeui.anim;

import dev.nativeui.math.NativeMath;

/**
 * A CSS-style {@code cubic-bezier(x1, y1, x2, y2)} timing curve from (0, 0) to (1, 1), solved
 * natively. The x values must be within [0, 1]; y values may go outside it to overshoot
 * ({@link #OVERSHOOT}) or anticipate ({@link #ANTICIPATE}).
 *
 * <pre>{@code
 * AnimatedFloat a = AnimatedFloat.tween(0f, 400, CubicBezier.of(0.2f, 0.8f, 0.2f, 1f)).to(1f);
 * Keyframes.smooth().at(0, 0).at(300, 1, CubicBezier.EASE_OUT).at(600, 0);
 * }</pre>
 */
public record CubicBezier(float x1, float y1, float x2, float y2) {
	public static final CubicBezier LINEAR = new CubicBezier(0f, 0f, 1f, 1f);
	/** CSS {@code ease}. */
	public static final CubicBezier EASE = new CubicBezier(0.25f, 0.1f, 0.25f, 1f);
	public static final CubicBezier EASE_IN = new CubicBezier(0.42f, 0f, 1f, 1f);
	public static final CubicBezier EASE_OUT = new CubicBezier(0f, 0f, 0.58f, 1f);
	public static final CubicBezier EASE_IN_OUT = new CubicBezier(0.42f, 0f, 0.58f, 1f);
	/** Material 3 standard. */
	public static final CubicBezier STANDARD = new CubicBezier(0.2f, 0f, 0f, 1f);
	/** Material 3 emphasized decelerate: things entering the screen. */
	public static final CubicBezier EMPHASIZED_DECELERATE = new CubicBezier(0.05f, 0.7f, 0.1f, 1f);
	/** Material 3 emphasized accelerate: things leaving the screen. */
	public static final CubicBezier EMPHASIZED_ACCELERATE = new CubicBezier(0.3f, 0f, 0.8f, 0.15f);
	/** Shoots about 10 % past the target and settles back. */
	public static final CubicBezier OVERSHOOT = new CubicBezier(0.34f, 1.56f, 0.64f, 1f);
	/** Pulls back a little before moving. */
	public static final CubicBezier ANTICIPATE = new CubicBezier(0.36f, 0f, 0.66f, -0.56f);

	public CubicBezier {
		if (!Float.isFinite(x1) || !Float.isFinite(y1) || !Float.isFinite(x2) || !Float.isFinite(y2)) {
			throw new IllegalArgumentException("control points must be finite");
		}
		if (x1 < 0f || x1 > 1f || x2 < 0f || x2 > 1f) {
			throw new IllegalArgumentException("x1 and x2 must be within [0, 1], got " + x1 + ", " + x2);
		}
	}

	public static CubicBezier of(float x1, float y1, float x2, float y2) {
		return new CubicBezier(x1, y1, x2, y2);
	}

	/** The eased progress for linear progress {@code t} in [0, 1]. */
	public float apply(float t) {
		return NativeMath.cubicBezier(x1, y1, x2, y2, t);
	}
}
