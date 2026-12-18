package dev.nativeui.client.overlay;

/** Screen anchor for overlays. */
public enum Anchor {
	TOP_LEFT(0f, 0f), TOP_CENTER(0.5f, 0f), TOP_RIGHT(1f, 0f),
	CENTER_LEFT(0f, 0.5f), CENTER(0.5f, 0.5f), CENTER_RIGHT(1f, 0.5f),
	BOTTOM_LEFT(0f, 1f), BOTTOM_CENTER(0.5f, 1f), BOTTOM_RIGHT(1f, 1f);

	public final float fx;
	public final float fy;

	Anchor(float fx, float fy) {
		this.fx = fx;
		this.fy = fy;
	}

	/** Top-left corner of a box of size (w, h) anchored on a screen of size (sw, sh) with a margin. */
	public float x(float sw, float w, float margin) {
		return (sw - w) * fx + margin * (1f - 2f * fx);
	}

	public float y(float sh, float h, float margin) {
		return (sh - h) * fy + margin * (1f - 2f * fy);
	}
}
