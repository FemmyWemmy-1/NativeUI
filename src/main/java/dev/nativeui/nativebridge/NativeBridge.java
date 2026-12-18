package dev.nativeui.nativebridge;

/**
 * Raw JNI entry points into {@code libnativeui} (C++, see {@code native/}).
 *
 * <p>Do not call these directly: go through {@link dev.nativeui.math.NativeMath}, which picks
 * the native backend when the library loaded and the pure-Java fallback otherwise.
 * Array layouts are documented in {@code native/include/nativeui/core.hpp}.
 */
public final class NativeBridge {
	/** Must equal {@code ABI_VERSION} in jni_bridge.cpp. */
	public static final int EXPECTED_ABI = 4;

	private NativeBridge() {
	}

	public static native int abiVersion();

	public static native String buildInfo();

	// ---- easing
	public static native double ease(int type, double t);

	public static native void easeBatch(int type, float[] in, float[] out, int count);

	public static native double cubicBezier(double x1, double y1, double x2, double y2, double t);

	// ---- animation
	public static native void tickAnimations(float[] state, int slots, float dt);

	// ---- splines
	public static native void sampleKeyframes(int kind, float[] times, float[] values, int n, float[] ease, float[] queries,
											  float[] out, int count);

	public static native int flattenPath(int kind, float[] points, int n, boolean closed, int samplesPerSegment, float[] out);

	// ---- colour
	public static native int lerpColor(int a, int b, float t, int space);

	public static native void gradient(int[] colors, float[] stops, int n, int[] out, int samples, int space);

	public static native int adjustColor(int argb, float dLightness, float chromaScale, float alphaScale);

	// ---- geometry
	public static native float signedDistance(float px, float py, float[] rect);

	public static native int roundedRect(float[] params, float[] out);

	public static native int roundedRing(float[] params, float[] out);

	public static native int arc(float[] params, float[] out);

	/** params = [thickness, feather, x0, y0, x1, y1, ...] */
	public static native int polyline(float[] params, float[] out);

	public static native int shadow(float[] params, float[] out);

	// ---- layout
	public static native void flexLayout(float[] container, float[] items, int count, float[] out);

	// ---- blur
	public static native void blurImage(int[] argb, int width, int height, float sigma);

	/** Blurs an RGBA8 image in place at a native address (e.g. a NativeImage's pixels). */
	public static native void blurImagePointer(long pointer, int width, int height, float sigma);

	// ---- fonts (stb_truetype behind structural validation)
	public static native boolean fontValidate(byte[] data);

	/** @return an opaque handle, or 0 if the data is not a valid TrueType / OpenType font */
	public static native long fontLoad(byte[] data);

	public static native void fontFree(long handle);

	public static native void fontVMetrics(long handle, float pixelHeight, float[] out);

	public static native int fontGlyphIndex(long handle, int codepoint);

	public static native void fontLayout(long handle, int[] codepoints, int count, float pixelHeight, float tracking, float[] out);

	public static native void fontGlyphBox(long handle, int codepoint, float pixelHeight, float blur, int[] out);

	public static native void fontRasterize(long handle, int codepoint, float pixelHeight, float blur, float gamma,
											long image, int imageWidth, int imageHeight, int dstX, int dstY);
}
