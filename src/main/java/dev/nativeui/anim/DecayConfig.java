package dev.nativeui.anim;

/**
 * Inertia for {@link AnimatedFloat#fling}: after a flick, velocity decays exponentially, like
 * a scrolled list coasting to a stop. The value comes to rest at
 * {@code value + velocity * timeConstant} ({@link #project}).
 *
 * <p>With bounds, a value that would coast past one is caught by the {@link #bounce} spring
 * and pulled back to it (rubber banding), keeping the speed it had when it crossed.
 *
 * @param timeConstant seconds for the velocity to drop to 1/e (about 37 %)
 * @param min          lower bound, or negative infinity
 * @param max          upper bound, or positive infinity
 * @param bounce       spring that pulls an overshooting value back to the bound; its precision is
 *                     also the speed below which the motion stops
 */
public record DecayConfig(float timeConstant, float min, float max, SpringConfig bounce) {
	/** Like a scroll view's normal deceleration (0.998 per millisecond). */
	public static final DecayConfig NORMAL = ofRate(0.998f);
	/** Stops quickly (0.99 per millisecond). */
	public static final DecayConfig FAST = ofRate(0.99f);

	public DecayConfig {
		if (!(timeConstant > 0f) || Float.isInfinite(timeConstant)) throw new IllegalArgumentException("timeConstant must be > 0");
		if (Float.isNaN(min) || Float.isNaN(max) || min > max) throw new IllegalArgumentException("invalid bounds " + min + ".." + max);
		if (bounce == null) throw new IllegalArgumentException("bounce spring is null");
	}

	/**
	 * A decay where the velocity is multiplied by {@code perMillisecond} every millisecond
	 * (0.998 is a typical scroll view; lower stops sooner).
	 */
	public static DecayConfig ofRate(float perMillisecond) {
		if (!(perMillisecond > 0f && perMillisecond < 1f)) throw new IllegalArgumentException("rate must be within (0, 1)");
		float tau = (float) (-1.0 / (1000.0 * Math.log(perMillisecond)));
		return new DecayConfig(tau, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, SpringConfig.of(260f, 30f));
	}

	public DecayConfig withBounds(float lo, float hi) {
		return new DecayConfig(timeConstant, lo, hi, bounce);
	}

	public DecayConfig withBounce(SpringConfig spring) {
		return new DecayConfig(timeConstant, min, max, spring);
	}

	/** Same decay, rest threshold suited to values measured in pixels. */
	public DecayConfig forPixels() {
		return withBounce(bounce.forPixels());
	}

	public boolean isBounded() {
		return min > Float.NEGATIVE_INFINITY || max < Float.POSITIVE_INFINITY;
	}

	/** Where a fling from {@code value} at {@code velocity} (units per second) comes to rest. */
	public float project(float value, float velocity) {
		return Math.max(min, Math.min(max, value + velocity * timeConstant));
	}
}
