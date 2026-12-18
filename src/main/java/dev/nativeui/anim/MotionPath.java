package dev.nativeui.anim;

import dev.nativeui.math.NativeMath;

import java.util.Arrays;

/**
 * A 2D curve to move things along at constant speed. The curve is flattened natively once, with
 * its arc length, so {@link #at} maps progress to a point at an even pace however the control
 * points are spaced. Drive the progress with any animation:
 *
 * <pre>{@code
 * MotionPath path = MotionPath.through(20, 80, 60, 20, 120, 60, 160, 10);   // Catmull-Rom through points
 * AnimatedFloat t = AnimatedFloat.tween(0f, 900, CubicBezier.EASE_IN_OUT).to(1f);
 * float[] p = path.at(t.get());        // {x, y, angle in degrees}
 * r.stroke(path.polyline(0f, t.get()), 1.5f, color);                       // draw the trail
 * }</pre>
 *
 * Coordinates are whatever you pass (GUI units with y down for screens). Immutable.
 */
public final class MotionPath {
	private static final int KIND_LINEAR = 0, KIND_CATMULL_ROM = 1, KIND_BEZIER = 2;
	/** Most points {@link #polyline} returns, matching {@code UIRenderer.stroke}'s limit. */
	public static final int MAX_POLYLINE_POINTS = NativeMath.MAX_POLYLINE_POINTS;

	private final float[] samples;  // x, y, cumulative length
	private final int count;

	private MotionPath(int kind, float[] xy, boolean closed, int perSegment) {
		if (xy.length < 4 || (xy.length & 1) != 0) throw new IllegalArgumentException("need at least two x, y pairs");
		int n = xy.length / 2;
		if (n > NativeMath.MAX_PATH_POINTS) throw new IllegalArgumentException("too many points (max " + NativeMath.MAX_PATH_POINTS + ")");
		if (kind == KIND_BEZIER && (n - 1) % 3 != 0) {
			throw new IllegalArgumentException("a Bézier chain needs 3k + 1 points (start, then control, control, end per segment)");
		}
		for (float v : xy) if (!Float.isFinite(v)) throw new IllegalArgumentException("points must be finite");
		int expected = NativeMath.flattenPath(kind, xy, n, closed, perSegment, new float[0]);
		float[] out = new float[expected * 3];
		this.count = NativeMath.flattenPath(kind, xy, n, closed, perSegment, out);
		this.samples = out;
	}

	/** A smooth (centripetal Catmull-Rom) curve through every point. */
	public static MotionPath through(float... xy) {
		return new MotionPath(KIND_CATMULL_ROM, xy.clone(), false, 24);
	}

	/** A smooth closed loop through every point. */
	public static MotionPath loopThrough(float... xy) {
		return new MotionPath(KIND_CATMULL_ROM, xy.clone(), true, 24);
	}

	/**
	 * A chain of cubic Bézier segments: start point, then (control 1, control 2, end point) for
	 * each segment, as in SVG's {@code M x y C ...}.
	 */
	public static MotionPath bezier(float... xy) {
		return new MotionPath(KIND_BEZIER, xy.clone(), false, 32);
	}

	/** Straight lines between the points. */
	public static MotionPath lines(float... xy) {
		return new MotionPath(KIND_LINEAR, xy.clone(), false, 1);
	}

	public float length() {
		return samples[3 * (count - 1) + 2];
	}

	/** Index of the last sample at or before arc length {@code s}. */
	private int sampleBefore(float s) {
		int lo = 0, hi = count - 1;
		while (hi - lo > 1) {
			int mid = (lo + hi) >>> 1;
			if (samples[3 * mid + 2] <= s) lo = mid;
			else hi = mid;
		}
		return lo;
	}

	/**
	 * The point at {@code progress} (0 = start, 1 = end, by distance travelled, clamped) as
	 * {@code {x, y, angle}}; the angle is the direction of travel in degrees (0 = +x, clockwise
	 * with y down).
	 */
	public float[] at(float progress) {
		float[] out = new float[3];
		at(progress, out);
		return out;
	}

	/** Like {@link #at(float)} without allocating; {@code out} needs 3 entries. */
	public void at(float progress, float[] out) {
		if (count == 1) {
			out[0] = samples[0];
			out[1] = samples[1];
			out[2] = 0f;
			return;
		}
		float p = Float.isNaN(progress) ? 0f : Math.max(0f, Math.min(1f, progress));
		float s = p * length();
		int i = Math.min(sampleBefore(s), count - 2);
		float l0 = samples[3 * i + 2], l1 = samples[3 * i + 5];
		float f = l1 > l0 ? (s - l0) / (l1 - l0) : 0f;
		float x0 = samples[3 * i], y0 = samples[3 * i + 1], x1 = samples[3 * i + 3], y1 = samples[3 * i + 4];
		out[0] = x0 + (x1 - x0) * f;
		out[1] = y0 + (y1 - y0) * f;
		out[2] = (float) Math.toDegrees(Math.atan2(y1 - y0, x1 - x0));
	}

	/** The whole path as {@code x0, y0, x1, y1, ...} for {@code UIRenderer.stroke}. */
	public float[] polyline() {
		return polyline(0f, 1f);
	}

	/**
	 * The part of the path between two progress values (by distance), as {@code x0, y0, ...};
	 * at most {@link #MAX_POLYLINE_POINTS} points. Animate {@code to} to draw the path on.
	 */
	public float[] polyline(float from, float to) {
		float a = Math.max(0f, Math.min(1f, from)), b = Math.max(0f, Math.min(1f, to));
		if (b < a) {
			float t = a;
			a = b;
			b = t;
		}
		float len = length();
		float sa = a * len, sb = b * len;
		int first = sampleBefore(sa) + 1, last = sampleBefore(sb);  // whole samples strictly inside
		int inner = Math.max(0, last - first + 1);
		int stride = Math.max(1, (int) Math.ceil(inner / (double) (MAX_POLYLINE_POINTS - 2)));
		float[] out = new float[2 * (2 + (inner + stride - 1) / stride)];
		float[] p = new float[3];
		int k = 0;
		at(a, p);
		out[k++] = p[0];
		out[k++] = p[1];
		for (int i = first; i <= last; i += stride) {
			out[k++] = samples[3 * i];
			out[k++] = samples[3 * i + 1];
		}
		at(b, p);
		out[k++] = p[0];
		out[k++] = p[1];
		return k == out.length ? out : Arrays.copyOf(out, k);
	}
}
