package dev.nativeui.client.render;

/** Per-corner radii (top-left, top-right, bottom-right, bottom-left) in GUI units. */
public record Radii(float tl, float tr, float br, float bl) {
	public static final Radii NONE = new Radii(0, 0, 0, 0);

	public static Radii all(float r) {
		return new Radii(r, r, r, r);
	}

	public static Radii top(float r) {
		return new Radii(r, r, 0, 0);
	}

	public static Radii bottom(float r) {
		return new Radii(0, 0, r, r);
	}

	public static Radii left(float r) {
		return new Radii(r, 0, 0, r);
	}

	public static Radii right(float r) {
		return new Radii(0, r, r, 0);
	}

	public Radii scaled(float s) {
		return new Radii(tl * s, tr * s, br * s, bl * s);
	}

	public Radii inset(float d) {
		return new Radii(Math.max(0, tl - d), Math.max(0, tr - d), Math.max(0, br - d), Math.max(0, bl - d));
	}
}
