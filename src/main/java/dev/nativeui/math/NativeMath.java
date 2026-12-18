package dev.nativeui.math;

import dev.nativeui.anim.Easing;
import dev.nativeui.nativebridge.NativeLoader;

/**
 * Entry point to NativeUI's arithmetic. Loads {@code libnativeui} on first use and routes every
 * call through JNI; if the library is missing for this platform the same API transparently runs
 * on {@link JavaMathBackend}.
 *
 * <p>Geometry helpers fill a caller-owned {@link QuadBuffer}; they are meant for the render
 * thread (each buffer holds its own scratch parameters).
 */
public final class NativeMath {
	private static final MathBackend BACKEND = select();

	private NativeMath() {
	}

	private static MathBackend select() {
		if (NativeLoader.load()) {
			try {
				return new NativeMathBackend();
			} catch (Throwable ignored) {
				// fall through to Java
			}
		}
		return new JavaMathBackend();
	}

	public static MathBackend backend() {
		return BACKEND;
	}

	public static boolean isNative() {
		return BACKEND.isNative();
	}

	// ------------------------------------------------------------------ easing

	public static float ease(Easing easing, float t) {
		return (float) BACKEND.ease(easing.id(), t);
	}

	public static void ease(Easing easing, float[] in, float[] out, int count) {
		BACKEND.easeBatch(easing.id(), in, out, count);
	}

	public static float cubicBezier(float x1, float y1, float x2, float y2, float t) {
		return (float) BACKEND.cubicBezier(x1, y1, x2, y2, t);
	}

	// ------------------------------------------------------------------ colour

	public static int lerpColor(int from, int to, float t) {
		return BACKEND.lerpColor(from, to, t, ColorSpace.OKLAB.id());
	}

	public static int lerpColor(int from, int to, float t, ColorSpace space) {
		return BACKEND.lerpColor(from, to, t, space.id());
	}

	/** Samples a multi-stop gradient into {@code out} (stops are 0..1, ascending). */
	public static int[] gradient(int[] colors, float[] stops, int[] out, ColorSpace space) {
		BACKEND.gradient(colors, stops, colors.length, out, out.length, space.id());
		return out;
	}

	/** Shifts OKLCH lightness, scales chroma (saturation) and alpha. */
	public static int adjust(int argb, float dLightness, float chromaScale, float alphaScale) {
		return BACKEND.adjustColor(argb, dLightness, chromaScale, alphaScale);
	}

	public static int lighten(int argb, float amount) {
		return adjust(argb, amount, 1f, 1f);
	}

	public static int darken(int argb, float amount) {
		return adjust(argb, -amount, 1f, 1f);
	}

	// ------------------------------------------------------------------ geometry

	private static final ThreadLocal<float[]> RECT = ThreadLocal.withInitial(() -> new float[8]);

	/** Signed distance from a point to a rounded rectangle (negative inside). */
	public static float signedDistance(float px, float py, float x, float y, float w, float h, float tl, float tr, float br, float bl) {
		float[] r = RECT.get();
		r[0] = x; r[1] = y; r[2] = w; r[3] = h; r[4] = tl; r[5] = tr; r[6] = br; r[7] = bl;
		return BACKEND.signedDistance(px, py, r);
	}

	public static QuadBuffer roundedRect(QuadBuffer out, float x, float y, float w, float h, float tl, float tr, float br, float bl, float feather) {
		return out.fill(BACKEND::roundedRect, new float[]{x, y, w, h, tl, tr, br, bl, feather});
	}

	public static QuadBuffer roundedRing(QuadBuffer out, float x, float y, float w, float h, float tl, float tr, float br, float bl,
										 float thickness, float feather) {
		return out.fill(BACKEND::roundedRing, new float[]{x, y, w, h, tl, tr, br, bl, thickness, feather});
	}

	public static QuadBuffer arc(QuadBuffer out, float cx, float cy, float radius, float thickness, float startDeg, float sweepDeg, float feather) {
		return out.fill(BACKEND::arc, new float[]{cx, cy, radius, thickness, startDeg, sweepDeg, feather});
	}

	/** Maximum number of points in a path for {@link #flattenPath} (MAX_PATH_POINTS in core.hpp). */
	public static final int MAX_PATH_POINTS = 4096;

	/**
	 * Samples a keyframe curve at each query time. kind: 0 linear, 1 Catmull-Rom, 2 monotone
	 * cubic, 3 step. {@code ease} is null or holds a cubic-bezier (x1, y1, x2, y2) per segment.
	 * Prefer {@link dev.nativeui.anim.Keyframes}, which checks its input.
	 */
	public static void sampleKeyframes(int kind, float[] times, float[] values, int n, float[] ease, float[] queries, float[] out,
									   int count) {
		BACKEND.sampleKeyframes(kind, times, values, n, ease, queries, out, count);
	}

	/**
	 * Flattens a path into (x, y, cumulative length) samples; returns the sample count, writing
	 * at most {@code out.length / 3}. Prefer {@link dev.nativeui.anim.MotionPath}.
	 */
	public static int flattenPath(int kind, float[] points, int n, boolean closed, int samplesPerSegment, float[] out) {
		return BACKEND.flattenPath(kind, points, n, closed, samplesPerSegment, out);
	}

	/** Maximum number of points in a {@link #polyline} (must match MAX_POLYLINE_POINTS in core.hpp). */
	public static final int MAX_POLYLINE_POINTS = 256;

	/** Stroke through {@code points} (x0, y0, x1, y1, ...) with round caps and joins. */
	public static QuadBuffer polyline(QuadBuffer out, float[] points, float thickness, float feather) {
		float[] p = new float[points.length + 2];
		p[0] = thickness;
		p[1] = feather;
		System.arraycopy(points, 0, p, 2, points.length);
		return out.fill(BACKEND::polyline, p);
	}

	public static QuadBuffer shadow(QuadBuffer out, float x, float y, float w, float h, float tl, float tr, float br, float bl,
									float blur, float spread, float opacity, boolean cutout) {
		return out.fill(BACKEND::shadow, new float[]{x, y, w, h, tl, tr, br, bl, blur, spread, opacity, cutout ? 1f : 0f});
	}

	/** Runs a raw geometry call by shape id (see {@link Shape}) with prepared params. */
	public static QuadBuffer raster(Shape shape, float[] params, QuadBuffer out) {
		return switch (shape) {
			case ROUNDED_RECT -> out.fill(BACKEND::roundedRect, params);
			case ROUNDED_RING -> out.fill(BACKEND::roundedRing, params);
			case ARC -> out.fill(BACKEND::arc, params);
			case SHADOW -> out.fill(BACKEND::shadow, params);
			case POLYLINE -> out.fill(BACKEND::polyline, params);
		};
	}

	public enum Shape {
		ROUNDED_RECT, ROUNDED_RING, ARC, SHADOW, POLYLINE
	}

	// ------------------------------------------------------------------ layout

	public static void flexLayout(float[] container, float[] items, int count, float[] out) {
		BACKEND.flexLayout(container, items, count, out);
	}

	// ------------------------------------------------------------------ images

	/**
	 * Gaussian blur of a packed ARGB image ({@code width * height} pixels, row-major) in place.
	 * Colour is blurred premultiplied so transparent pixels never bleed black into edges.
	 */
	public static void blur(int[] argb, int width, int height, float sigma) {
		BACKEND.blurImage(argb, width, height, sigma);
	}

	/** One-line description of the active backend, e.g. for logs or {@code /nativeui info}. */
	public static String describe() {
		if (BACKEND.isNative()) {
			return "native (" + BACKEND.name() + ", " + NativeLoader.platform() + ")";
		}
		Throwable why = NativeLoader.failure();
		return "java fallback" + (why != null ? " (" + why.getMessage() + ")" : "");
	}
}
