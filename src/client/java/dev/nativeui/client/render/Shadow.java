package dev.nativeui.client.render;

/**
 * Soft drop shadow (CSS box-shadow semantics). The colour's alpha is the peak opacity.
 *
 * @param blur   blur radius in GUI units (Gaussian sigma = blur / 2)
 * @param spread grows (or shrinks, if negative) the shadow before blurring
 */
public record Shadow(int color, float blur, float spread, float offsetX, float offsetY) {
	public static final Shadow NONE = new Shadow(0, 0, 0, 0, 0);
	public static final Shadow SOFT = new Shadow(0x50000000, 12, 0, 0, 4);
	public static final Shadow ELEVATED = new Shadow(0x70000000, 20, 0, 0, 8);
	public static final Shadow GLOW = new Shadow(0x80FFFFFF, 10, 0, 0, 0);

	public static Shadow glow(int color, float blur) {
		return new Shadow(color, blur, 0, 0, 0);
	}

	public boolean isVisible() {
		return (color >>> 24) != 0;
	}

	public Shadow withColor(int c) {
		return new Shadow(c, blur, spread, offsetX, offsetY);
	}

	public Shadow lerp(Shadow other, float t) {
		return new Shadow(Colors.lerpFast(color, other.color, t), blur + (other.blur - blur) * t, spread + (other.spread - spread) * t,
				offsetX + (other.offsetX - offsetX) * t, offsetY + (other.offsetY - offsetY) * t);
	}
}
