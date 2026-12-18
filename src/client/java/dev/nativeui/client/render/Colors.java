package dev.nativeui.client.render;

import dev.nativeui.math.NativeMath;

/** ARGB helpers. Perceptual operations (lighten, mix) run in native code via {@link NativeMath}. */
public final class Colors {
	public static final int WHITE = 0xFFFFFFFF;
	public static final int BLACK = 0xFF000000;
	public static final int TRANSPARENT = 0x00000000;

	// A small modern palette.
	public static final int TEXT = 0xFFF5F7FB;
	public static final int TEXT_MUTED = 0xFFA9B1C2;
	public static final int TEXT_DISABLED = 0xFF6B7280;
	public static final int ACCENT = 0xFF7C9CFF;
	public static final int VIOLET = 0xFFA78BFA;
	public static final int CYAN = 0xFF5EEAD4;
	public static final int SUCCESS = 0xFF34D399;
	public static final int WARNING = 0xFFFBBF24;
	public static final int DANGER = 0xFFF87171;

	private Colors() {
	}

	public static int argb(int a, int r, int g, int b) {
		return (a & 0xFF) << 24 | (r & 0xFF) << 16 | (g & 0xFF) << 8 | (b & 0xFF);
	}

	public static int alpha(int argb) {
		return argb >>> 24;
	}

	/** Replaces the alpha channel. */
	public static int withAlpha(int argb, float alpha) {
		int a = Math.round(Math.max(0f, Math.min(1f, alpha)) * 255f);
		return (a << 24) | (argb & 0x00FFFFFF);
	}

	/** Multiplies the alpha channel. */
	public static int mulAlpha(int argb, float factor) {
		if (factor >= 1f) {
			return argb;
		}
		int a = Math.round((argb >>> 24) * Math.max(0f, factor));
		return (a << 24) | (argb & 0x00FFFFFF);
	}

	/** Perceptual (OKLab) mix, computed natively. */
	public static int mix(int a, int b, float t) {
		return NativeMath.lerpColor(a, b, t);
	}

	/** Plain per-channel sRGB lerp, for cheap per-frame tints where perceptual accuracy is irrelevant. */
	public static int lerpFast(int a, int b, float t) {
		t = Math.max(0f, Math.min(1f, t));
		int r = 0;
		for (int shift = 0; shift < 32; shift += 8) {
			int ca = (a >>> shift) & 0xFF, cb = (b >>> shift) & 0xFF;
			r |= (Math.round(ca + (cb - ca) * t) & 0xFF) << shift;
		}
		return r;
	}

	public static int lighten(int argb, float amount) {
		return NativeMath.lighten(argb, amount);
	}

	public static int darken(int argb, float amount) {
		return NativeMath.darken(argb, amount);
	}
}
