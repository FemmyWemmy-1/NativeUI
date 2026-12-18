package dev.nativeui.anim;

/**
 * Physical spring parameters. The solver is the exact closed-form damped oscillator, so any
 * combination is stable regardless of frame rate.
 *
 * @param stiffness spring constant k (higher = faster)
 * @param damping   damping coefficient c (critical damping is 2 * sqrt(k * m))
 * @param mass      mass m
 * @param precision value and velocity below which the spring snaps to rest
 */
public record SpringConfig(float stiffness, float damping, float mass, float precision) {
	public static final SpringConfig DEFAULT = new SpringConfig(170f, 26f, 1f, 0.001f);
	public static final SpringConfig GENTLE = new SpringConfig(120f, 14f, 1f, 0.001f);
	public static final SpringConfig WOBBLY = new SpringConfig(180f, 12f, 1f, 0.001f);
	public static final SpringConfig STIFF = new SpringConfig(210f, 20f, 1f, 0.001f);
	public static final SpringConfig SNAPPY = new SpringConfig(400f, 34f, 1f, 0.001f);
	public static final SpringConfig SLOW = new SpringConfig(280f, 60f, 1f, 0.001f);
	public static final SpringConfig MOLASSES = new SpringConfig(280f, 120f, 1f, 0.001f);

	public static SpringConfig of(float stiffness, float damping) {
		return new SpringConfig(stiffness, damping, 1f, 0.001f);
	}

	/** Same spring, rest threshold suited to values measured in pixels rather than 0..1. */
	public SpringConfig forPixels() {
		return new SpringConfig(stiffness, damping, mass, 0.05f);
	}

	public SpringConfig withPrecision(float p) {
		return new SpringConfig(stiffness, damping, mass, p);
	}
}
