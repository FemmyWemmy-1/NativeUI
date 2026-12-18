package dev.nativeui.math;

import dev.nativeui.nativebridge.NativeBridge;

/** {@link MathBackend} running in {@code libnativeui} through JNI. */
public final class NativeMathBackend implements MathBackend {
	private final String info = NativeBridge.buildInfo();

	@Override
	public String name() {
		return info;
	}

	@Override
	public boolean isNative() {
		return true;
	}

	@Override
	public double ease(int type, double t) {
		return NativeBridge.ease(type, t);
	}

	@Override
	public void easeBatch(int type, float[] in, float[] out, int count) {
		NativeBridge.easeBatch(type, in, out, count);
	}

	@Override
	public double cubicBezier(double x1, double y1, double x2, double y2, double t) {
		return NativeBridge.cubicBezier(x1, y1, x2, y2, t);
	}

	@Override
	public void tickAnimations(float[] state, int slots, float dt) {
		NativeBridge.tickAnimations(state, slots, dt);
	}

	@Override
	public int lerpColor(int a, int b, float t, int space) {
		return NativeBridge.lerpColor(a, b, t, space);
	}

	@Override
	public void gradient(int[] colors, float[] stops, int n, int[] out, int samples, int space) {
		NativeBridge.gradient(colors, stops, n, out, samples, space);
	}

	@Override
	public int adjustColor(int argb, float dLightness, float chromaScale, float alphaScale) {
		return NativeBridge.adjustColor(argb, dLightness, chromaScale, alphaScale);
	}

	@Override
	public float signedDistance(float px, float py, float[] rect) {
		return NativeBridge.signedDistance(px, py, rect);
	}

	@Override
	public int roundedRect(float[] params, float[] out) {
		return NativeBridge.roundedRect(params, out);
	}

	@Override
	public int roundedRing(float[] params, float[] out) {
		return NativeBridge.roundedRing(params, out);
	}

	@Override
	public int arc(float[] params, float[] out) {
		return NativeBridge.arc(params, out);
	}

	@Override
	public void sampleKeyframes(int kind, float[] times, float[] values, int n, float[] ease, float[] queries, float[] out, int count) {
		NativeBridge.sampleKeyframes(kind, times, values, n, ease, queries, out, count);
	}

	@Override
	public int flattenPath(int kind, float[] points, int n, boolean closed, int samplesPerSegment, float[] out) {
		return NativeBridge.flattenPath(kind, points, n, closed, samplesPerSegment, out);
	}

	@Override
	public int polyline(float[] params, float[] out) {
		return NativeBridge.polyline(params, out);
	}

	@Override
	public int shadow(float[] params, float[] out) {
		return NativeBridge.shadow(params, out);
	}

	@Override
	public void flexLayout(float[] container, float[] items, int count, float[] out) {
		NativeBridge.flexLayout(container, items, count, out);
	}

	@Override
	public void blurImage(int[] argb, int width, int height, float sigma) {
		NativeBridge.blurImage(argb, width, height, sigma);
	}
}
