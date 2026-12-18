package dev.nativeui.math;

/**
 * The arithmetic engine behind NativeUI. Implemented natively ({@link NativeMathBackend}, C++
 * over JNI) and in plain Java ({@link JavaMathBackend}) as a fallback for platforms without a
 * bundled library. Array layouts follow {@code native/include/nativeui/core.hpp}.
 */
public interface MathBackend {
	String name();

	boolean isNative();

	double ease(int type, double t);

	void easeBatch(int type, float[] in, float[] out, int count);

	double cubicBezier(double x1, double y1, double x2, double y2, double t);

	void tickAnimations(float[] state, int slots, float dt);

	int lerpColor(int a, int b, float t, int space);

	void gradient(int[] colors, float[] stops, int n, int[] out, int samples, int space);

	int adjustColor(int argb, float dLightness, float chromaScale, float alphaScale);

	/** rect = [x, y, w, h, tl, tr, br, bl] */
	float signedDistance(float px, float py, float[] rect);

	/** params = [x, y, w, h, tl, tr, br, bl, feather]; returns quad count. */
	int roundedRect(float[] params, float[] out);

	/** params = [x, y, w, h, tl, tr, br, bl, thickness, feather] */
	int roundedRing(float[] params, float[] out);

	/** params = [cx, cy, radius, thickness, startDeg, sweepDeg, feather] */
	int arc(float[] params, float[] out);

	/** params = [x, y, w, h, tl, tr, br, bl, blur, spread, opacity, cutout(0/1)] */
	int shadow(float[] params, float[] out);

	void flexLayout(float[] container, float[] items, int count, float[] out);

	/** Gaussian blur of a packed ARGB image in place (edges clamp; colour blurred premultiplied). */
	void blurImage(int[] argb, int width, int height, float sigma);
}
