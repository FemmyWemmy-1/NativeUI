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
	public static final int EXPECTED_ABI = 1;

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

	// ---- colour
	public static native int lerpColor(int a, int b, float t, int space);

	public static native void gradient(int[] colors, float[] stops, int n, int[] out, int samples, int space);

	public static native int adjustColor(int argb, float dLightness, float chromaScale, float alphaScale);

	// ---- geometry
	public static native float signedDistance(float px, float py, float[] rect);

	public static native int roundedRect(float[] params, float[] out);

	public static native int roundedRing(float[] params, float[] out);

	public static native int arc(float[] params, float[] out);

	public static native int shadow(float[] params, float[] out);

	// ---- layout
	public static native void flexLayout(float[] container, float[] items, int count, float[] out);
}
