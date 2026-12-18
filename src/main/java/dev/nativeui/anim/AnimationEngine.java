package dev.nativeui.anim;

import dev.nativeui.math.NativeMath;

import java.util.Arrays;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Owns the state of every live {@link AnimatedFloat} in one flat {@code float[]} and advances
 * them all with a single native call per frame (springs and tweens are solved in C++).
 *
 * <p>NativeUI calls {@link #frame()} once per rendered frame (GameRenderer mixin). Outside
 * Minecraft, e.g. in tests, drive it with {@link #tick(float)}.
 */
public final class AnimationEngine {
	public static final int STRIDE = 16;
	static final int MODE = 0, VALUE = 1, VELOCITY = 2, TARGET = 3, FROM = 4, ELAPSED = 5, DURATION = 6,
			DELAY = 7, EASING = 8, STIFFNESS = 9, DAMPING = 10, MASS = 11, PRECISION = 12, FLAGS = 13, MIN = 14, MAX = 15;
	static final int MODE_TWEEN = 1, MODE_SPRING = 2, MODE_DECAY = 3, MODE_GRAVITY = 4;
	static final int FLAG_BOUNDED = 2, EASE_CUSTOM_BEZIER = -1;

	private static final AnimationEngine INSTANCE = new AnimationEngine();

	private float[] state = new float[128 * STRIDE];
	private int highWater;
	private int[] free = new int[32];
	private int freeCount;
	private final ConcurrentLinkedQueue<Integer> released = new ConcurrentLinkedQueue<>();
	private long lastFrameNanos = -1;
	private long frames;
	private double time;

	public static AnimationEngine get() {
		return INSTANCE;
	}

	/** Advances all animations by the real time elapsed since the previous call. */
	public synchronized void frame() {
		long now = System.nanoTime();
		float dt = lastFrameNanos < 0 ? 0f : (now - lastFrameNanos) / 1_000_000_000f;
		lastFrameNanos = now;
		tick(dt);
	}

	/** Advances all animations by {@code dt} seconds. */
	public synchronized void tick(float dt) {
		Integer slot;
		while ((slot = released.poll()) != null) {
			Arrays.fill(state, slot * STRIDE, (slot + 1) * STRIDE, 0f);
			if (freeCount == free.length) free = Arrays.copyOf(free, free.length * 2);
			free[freeCount++] = slot;
		}
		if (highWater > 0) {
			NativeMath.backend().tickAnimations(state, highWater, dt);
		}
		time += Math.max(0f, dt);
		frames++;
	}

	/** Seconds of animation time since start; handy for looping effects (spinners, shimmer). */
	public synchronized double time() {
		return time;
	}

	public synchronized long frames() {
		return frames;
	}

	/** Number of slots currently allocated (live animations). */
	public synchronized int liveCount() {
		return highWater - freeCount - released.size();
	}

	synchronized int allocate() {
		int slot;
		if (freeCount > 0) {
			slot = free[--freeCount];
		} else {
			slot = highWater++;
			if (highWater * STRIDE > state.length) {
				state = Arrays.copyOf(state, state.length * 2);
			}
		}
		Arrays.fill(state, slot * STRIDE, (slot + 1) * STRIDE, 0f);
		return slot;
	}

	/** Safe from any thread (used by the Cleaner); the slot is recycled on the next tick. */
	void release(int slot) {
		released.add(slot);
	}

	synchronized float read(int slot, int field) {
		return state[slot * STRIDE + field];
	}

	synchronized void write(int slot, int field, float value) {
		state[slot * STRIDE + field] = value;
	}
}
