package dev.nativeui.anim;

import java.lang.ref.Cleaner;

/**
 * A float that animates towards its target, either with a physical spring (retargeting keeps
 * momentum, ideal for hover / drag / layout) or a timed tween with an {@link Easing}.
 *
 * <pre>{@code
 * AnimatedFloat hover = AnimatedFloat.spring(0f, SpringConfig.SNAPPY);
 * hover.to(mouseOver ? 1f : 0f);
 * float h = hover.get();
 *
 * AnimatedFloat fade = AnimatedFloat.tween(0f, 250, Easing.OUT_CUBIC).to(1f);
 * }</pre>
 *
 * State lives in the shared {@link AnimationEngine} buffer and is advanced natively once per
 * frame. Instances are reclaimed automatically when garbage collected; {@link #dispose()} frees
 * the slot immediately.
 */
public final class AnimatedFloat {
	private static final Cleaner CLEANER = Cleaner.create();

	private final AnimationEngine engine = AnimationEngine.get();
	private final int slot;
	private final Cleaner.Cleanable cleanable;
	private boolean disposed;

	private AnimatedFloat(float initial) {
		this.slot = engine.allocate();
		int s = slot;
		AnimationEngine e = engine;
		this.cleanable = CLEANER.register(this, () -> e.release(s));
		engine.write(slot, AnimationEngine.VALUE, initial);
		engine.write(slot, AnimationEngine.TARGET, initial);
		engine.write(slot, AnimationEngine.FROM, initial);
		engine.write(slot, AnimationEngine.FLAGS, 1f);
	}

	public static AnimatedFloat spring(float initial) {
		return spring(initial, SpringConfig.DEFAULT);
	}

	public static AnimatedFloat spring(float initial, SpringConfig config) {
		return new AnimatedFloat(initial).useSpring(config);
	}

	public static AnimatedFloat tween(float initial, long durationMs, Easing easing) {
		return new AnimatedFloat(initial).useTween(durationMs, easing);
	}

	/** Switches to spring mode; the next {@link #to} uses this spring. */
	public AnimatedFloat useSpring(SpringConfig c) {
		engine.write(slot, AnimationEngine.MODE, AnimationEngine.MODE_SPRING);
		engine.write(slot, AnimationEngine.STIFFNESS, c.stiffness());
		engine.write(slot, AnimationEngine.DAMPING, c.damping());
		engine.write(slot, AnimationEngine.MASS, c.mass());
		engine.write(slot, AnimationEngine.PRECISION, c.precision());
		return this;
	}

	/** Switches to tween mode; the next {@link #to} runs for {@code durationMs} with {@code easing}. */
	public AnimatedFloat useTween(long durationMs, Easing easing) {
		engine.write(slot, AnimationEngine.MODE, AnimationEngine.MODE_TWEEN);
		engine.write(slot, AnimationEngine.DURATION, durationMs / 1000f);
		engine.write(slot, AnimationEngine.EASING, easing.id());
		return this;
	}

	/** Animates to {@code target}. No-op if already heading there. */
	public AnimatedFloat to(float target) {
		if (engine.read(slot, AnimationEngine.TARGET) == target) {
			return this;
		}
		engine.write(slot, AnimationEngine.TARGET, target);
		engine.write(slot, AnimationEngine.FROM, engine.read(slot, AnimationEngine.VALUE));
		engine.write(slot, AnimationEngine.ELAPSED, 0f);
		engine.write(slot, AnimationEngine.FLAGS, 0f);
		return this;
	}

	/** Restarts the animation from {@code from} to {@code target}. */
	public AnimatedFloat from(float from, float target) {
		snap(from);
		return to(target);
	}

	/** Jumps to {@code value} with no animation. */
	public AnimatedFloat snap(float value) {
		engine.write(slot, AnimationEngine.VALUE, value);
		engine.write(slot, AnimationEngine.TARGET, value);
		engine.write(slot, AnimationEngine.FROM, value);
		engine.write(slot, AnimationEngine.VELOCITY, 0f);
		engine.write(slot, AnimationEngine.DELAY, 0f);
		engine.write(slot, AnimationEngine.FLAGS, 1f);
		return this;
	}

	/** Waits {@code ms} before moving (applies to the transition in progress or the next one). */
	public AnimatedFloat delay(long ms) {
		engine.write(slot, AnimationEngine.DELAY, ms / 1000f);
		return this;
	}

	/** Adds velocity (spring mode), e.g. for a "kick" on click. */
	public AnimatedFloat impulse(float velocity) {
		engine.write(slot, AnimationEngine.VELOCITY, engine.read(slot, AnimationEngine.VELOCITY) + velocity);
		engine.write(slot, AnimationEngine.FLAGS, 0f);
		return this;
	}

	public float get() {
		return engine.read(slot, AnimationEngine.VALUE);
	}

	public float target() {
		return engine.read(slot, AnimationEngine.TARGET);
	}

	public float velocity() {
		return engine.read(slot, AnimationEngine.VELOCITY);
	}

	public boolean isSettled() {
		return (((int) engine.read(slot, AnimationEngine.FLAGS)) & 1) != 0;
	}

	public void dispose() {
		if (!disposed) {
			disposed = true;
			cleanable.clean();
		}
	}
}
