package dev.nativeui.anim;

import dev.nativeui.math.NativeMath;

import java.util.Arrays;

/**
 * A value over time defined by keyframes, interpolated by a spline (evaluated natively).
 *
 * <pre>{@code
 * // A "pop": grows past full size, dips, settles. MONOTONE never overshoots between keys.
 * Keyframes pop = Keyframes.smooth().at(0, 0f).at(180, 1.15f).at(300, 0.95f).at(420, 1f);
 * Keyframes.Player p = pop.play();
 * float scale = p.get();               // every frame
 *
 * // Per-segment timing like CSS keyframes: the curve applies from this key to the next.
 * Keyframes.linear().at(0, 0f, CubicBezier.EASE_OUT).at(400, 1f, CubicBezier.EASE_IN).at(800, 0f);
 * }</pre>
 *
 * <p>Curves:
 * <ul>
 *   <li>{@link Curve#LINEAR}: straight lines between keys (with optional per-segment easing);</li>
 *   <li>{@link Curve#SMOOTH}: a Catmull-Rom style cubic spline through every key, smooth but may
 *       swing past a key's value between keys;</li>
 *   <li>{@link Curve#MONOTONE}: a monotone cubic (Fritsch-Carlson), smooth and never overshoots,
 *       so it is safe for opacity or progress;</li>
 *   <li>{@link Curve#STEP}: holds each value until the next key.</li>
 * </ul>
 * Times are in milliseconds and must increase. Instances are not thread-safe.
 */
public final class Keyframes {
	public enum Curve { LINEAR, SMOOTH, MONOTONE, STEP }

	private final Curve curve;
	private float[] times = new float[4];
	private float[] values = new float[4];
	private float[] ease = new float[16];
	private boolean anyEase;
	private int n;
	private final float[] query = new float[1];
	private final float[] result = new float[1];

	private Keyframes(Curve curve) {
		this.curve = curve;
	}

	public static Keyframes of(Curve curve) {
		return new Keyframes(curve);
	}

	public static Keyframes linear() {
		return new Keyframes(Curve.LINEAR);
	}

	public static Keyframes smooth() {
		return new Keyframes(Curve.SMOOTH);
	}

	public static Keyframes monotone() {
		return new Keyframes(Curve.MONOTONE);
	}

	public static Keyframes step() {
		return new Keyframes(Curve.STEP);
	}

	/** Adds a key; {@code ms} must be later than the previous key's. */
	public Keyframes at(float ms, float value) {
		return at(ms, value, null);
	}

	/** Adds a key whose segment to the next key is timed by {@code easeToNext} (null = linear time). */
	public Keyframes at(float ms, float value, CubicBezier easeToNext) {
		if (!Float.isFinite(ms) || !Float.isFinite(value)) throw new IllegalArgumentException("keys must be finite");
		if (n > 0 && !(ms > times[n - 1])) throw new IllegalArgumentException("key times must increase: " + ms + " after " + times[n - 1]);
		if (n == times.length) {
			times = Arrays.copyOf(times, n * 2);
			values = Arrays.copyOf(values, n * 2);
			ease = Arrays.copyOf(ease, n * 2 * 4);
		}
		times[n] = ms;
		values[n] = value;
		CubicBezier e = easeToNext == null ? CubicBezier.LINEAR : easeToNext;
		ease[4 * n] = e.x1();
		ease[4 * n + 1] = e.y1();
		ease[4 * n + 2] = e.x2();
		ease[4 * n + 3] = e.y2();
		anyEase |= easeToNext != null;
		n++;
		return this;
	}

	public Curve curve() {
		return curve;
	}

	public int size() {
		return n;
	}

	/** Time of the last key (0 with fewer than two keys). */
	public float durationMs() {
		return n == 0 ? 0f : times[n - 1] - times[0];
	}

	/** The value at {@code ms} (clamped to the first and last key). */
	public float sample(float ms) {
		query[0] = ms;
		sample(query, result, 1);
		return result[0];
	}

	/** Samples many times in one native call. */
	public void sample(float[] ms, float[] out, int count) {
		if (count > ms.length || count > out.length) throw new IllegalArgumentException("count exceeds the arrays");
		NativeMath.sampleKeyframes(curve.ordinal(), times, values, n, anyEase ? ease : null, ms, out, count);
	}

	/** Starts playing now on the animation clock. */
	public Player play() {
		return new Player(this);
	}

	/**
	 * Plays {@link Keyframes} against the animation clock ({@link AnimationEngine#time()}),
	 * so it advances with every rendered frame and costs nothing while not read.
	 */
	public static final class Player {
		private final Keyframes keys;
		private double start;
		private float delayMs;
		private int repeats;  // extra plays; -1 = forever
		private boolean yoyo;
		private float speed = 1f;

		private Player(Keyframes keys) {
			this.keys = keys;
			this.start = AnimationEngine.get().time();
		}

		/** Plays again from the start. */
		public Player restart() {
			start = AnimationEngine.get().time();
			return this;
		}

		public Player delay(float ms) {
			this.delayMs = Math.max(0f, ms);
			return this;
		}

		/** Plays {@code times} more times after the first (or forever with -1). */
		public Player repeat(int times) {
			this.repeats = Math.max(-1, times);
			return this;
		}

		public Player loop() {
			return repeat(-1);
		}

		/** Every other play runs backwards. */
		public Player yoyo(boolean y) {
			this.yoyo = y;
			return this;
		}

		/** Playback rate (2 = twice as fast). */
		public Player speed(float s) {
			if (!(s > 0f) || Float.isInfinite(s)) throw new IllegalArgumentException("speed must be > 0");
			double now = AnimationEngine.get().time();
			double elapsed = (now - start) * speed;
			this.speed = s;
			this.start = now - elapsed / s;  // keep the current position
			return this;
		}

		/** Milliseconds into the keyframes' timeline for the current play. */
		public float position() {
			float dur = keys.durationMs();
			float first = keys.n == 0 ? 0f : keys.times[0];
			double elapsed = (AnimationEngine.get().time() - start) * 1000.0 * speed - delayMs;
			if (elapsed <= 0.0 || dur <= 0f) return first;
			long cycle = (long) Math.floor(elapsed / dur);
			double local;
			if (repeats >= 0 && cycle > repeats) {
				cycle = repeats;
				local = dur;
			} else {
				local = elapsed - cycle * (double) dur;
			}
			if (yoyo && (cycle & 1) == 1) local = dur - local;
			return first + (float) local;
		}

		public float get() {
			return keys.sample(position());
		}

		public boolean isFinished() {
			if (repeats < 0) return false;
			double elapsed = (AnimationEngine.get().time() - start) * 1000.0 * speed - delayMs;
			return elapsed >= keys.durationMs() * (repeats + 1.0);
		}
	}
}
