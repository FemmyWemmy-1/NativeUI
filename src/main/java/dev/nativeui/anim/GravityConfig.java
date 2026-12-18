package dev.nativeui.anim;

/**
 * A falling-and-bouncing motion for {@link AnimatedFloat#useGravity}: the value accelerates
 * towards its target and bounces off it like a dropped ball, losing speed on every bounce.
 *
 * <p>The presets suit values that travel about 1 unit (0 to 1). For pixel distances, scale
 * them with {@link #scaled}: {@code GravityConfig.BALL.scaled(40)} for a 40-pixel drop.
 *
 * @param gravity     acceleration towards the target, units per second squared
 * @param restitution share of the speed kept on each bounce (0 = no bounce, up to 0.98)
 * @param precision   bounces lower than this (in units) end the motion
 */
public record GravityConfig(float gravity, float restitution, float precision) {
	public static final GravityConfig BALL = new GravityConfig(12f, 0.5f, 0.001f);
	public static final GravityConfig RUBBER = new GravityConfig(10f, 0.72f, 0.001f);
	public static final GravityConfig HEAVY = new GravityConfig(18f, 0.25f, 0.001f);

	public GravityConfig {
		if (!(gravity > 0f) || Float.isInfinite(gravity)) throw new IllegalArgumentException("gravity must be > 0");
		if (!(restitution >= 0f && restitution <= 0.98f)) throw new IllegalArgumentException("restitution must be within [0, 0.98]");
		if (!(precision > 0f)) throw new IllegalArgumentException("precision must be > 0");
	}

	public static GravityConfig of(float gravity, float restitution) {
		return new GravityConfig(gravity, restitution, 0.001f);
	}

	/** The same motion for a value that travels {@code range} units instead of 1. */
	public GravityConfig scaled(float range) {
		return new GravityConfig(gravity * range, restitution, precision * range);
	}
}
