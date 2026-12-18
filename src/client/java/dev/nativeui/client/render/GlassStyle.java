package dev.nativeui.client.render;

/**
 * How a glass surface looks: a translucent tinted body (vertical gradient), a specular sheen on
 * the upper part, a gradient hairline border catching the light, and a soft shadow that is cut
 * out under the body so it never darkens the glass itself.
 *
 * <p>Immutable; derive variants with the {@code with...} methods.
 */
public final class GlassStyle {
	public static final GlassStyle DARK = new GlassStyle(0xA0161A24, 0xA00B0D14, 10f, 0x66FFFFFF, 0x12FFFFFF, 1f, 0.10f,
			new Shadow(0x78000000, 22, 0, 0, 8), BackdropBlur.Level.MEDIUM);
	public static final GlassStyle LIGHT = new GlassStyle(0x40FFFFFF, 0x22FFFFFF, 10f, 0x90FFFFFF, 0x20FFFFFF, 1f, 0.16f,
			new Shadow(0x44000000, 20, 0, 0, 6), BackdropBlur.Level.MEDIUM);
	public static final GlassStyle FROSTED = new GlassStyle(0x70DDE5F2, 0x58B8C4D8, 12f, 0xB0FFFFFF, 0x30FFFFFF, 1f, 0.22f,
			new Shadow(0x50000000, 24, 0, 0, 10), BackdropBlur.Level.HEAVY);
	/**
	 * Floating surfaces such as menus and dropdown lists: nearly opaque so they read over
	 * anything, and without backdrop blur, which would show the world through the panel below.
	 */
	public static final GlassStyle MENU = new GlassStyle(0xF61C2130, 0xF6131722, 8f, 0x55FFFFFF, 0x14FFFFFF, 1f, 0.08f,
			new Shadow(0x90000000, 18, 0, 0, 6));
	public static final GlassStyle CHIP = new GlassStyle(0x30FFFFFF, 0x18FFFFFF, 6f, 0x50FFFFFF, 0x10FFFFFF, 1f, 0.12f,
			new Shadow(0x30000000, 8, 0, 0, 2));

	private final int tintTop;
	private final int tintBottom;
	private final float radius;
	private final int borderTop;
	private final int borderBottom;
	private final float borderWidth;
	private final float sheen;
	private final Shadow shadow;
	private final BackdropBlur.Level blur;

	public GlassStyle(int tintTop, int tintBottom, float radius, int borderTop, int borderBottom, float borderWidth, float sheen, Shadow shadow) {
		this(tintTop, tintBottom, radius, borderTop, borderBottom, borderWidth, sheen, shadow, BackdropBlur.Level.NONE);
	}

	/** @param blur how strongly the scene behind the surface is blurred ({@link BackdropBlur}) */
	public GlassStyle(int tintTop, int tintBottom, float radius, int borderTop, int borderBottom, float borderWidth, float sheen, Shadow shadow,
					  BackdropBlur.Level blur) {
		this.tintTop = tintTop;
		this.tintBottom = tintBottom;
		this.radius = radius;
		this.borderTop = borderTop;
		this.borderBottom = borderBottom;
		this.borderWidth = borderWidth;
		this.sheen = sheen;
		this.shadow = shadow;
		this.blur = blur;
	}

	/** Coloured glass: the accent shows through at {@code opacity}, darkening towards the bottom. */
	public static GlassStyle tinted(int accent, float opacity) {
		int top = Colors.withAlpha(accent, opacity);
		int bottom = Colors.withAlpha(Colors.darken(accent, 0.12f), opacity * 0.85f);
		return new GlassStyle(top, bottom, 10f, Colors.withAlpha(Colors.lighten(accent, 0.25f), 0.75f),
				Colors.withAlpha(accent, 0.15f), 1f, 0.14f, new Shadow(Colors.withAlpha(Colors.darken(accent, 0.3f), 0.45f), 18, 0, 0, 6));
	}

	public int tintTop() { return tintTop; }
	public int tintBottom() { return tintBottom; }
	public float radius() { return radius; }
	public int borderTop() { return borderTop; }
	public int borderBottom() { return borderBottom; }
	public float borderWidth() { return borderWidth; }
	public float sheen() { return sheen; }
	public Shadow shadow() { return shadow; }
	public BackdropBlur.Level blur() { return blur; }

	public GlassStyle withTint(int top, int bottom) {
		return new GlassStyle(top, bottom, radius, borderTop, borderBottom, borderWidth, sheen, shadow, blur);
	}

	public GlassStyle withRadius(float r) {
		return new GlassStyle(tintTop, tintBottom, r, borderTop, borderBottom, borderWidth, sheen, shadow, blur);
	}

	public GlassStyle withBorder(int top, int bottom, float width) {
		return new GlassStyle(tintTop, tintBottom, radius, top, bottom, width, sheen, shadow, blur);
	}

	public GlassStyle withSheen(float s) {
		return new GlassStyle(tintTop, tintBottom, radius, borderTop, borderBottom, borderWidth, s, shadow, blur);
	}

	public GlassStyle withShadow(Shadow s) {
		return new GlassStyle(tintTop, tintBottom, radius, borderTop, borderBottom, borderWidth, sheen, s, blur);
	}

	public GlassStyle withBlur(BackdropBlur.Level b) {
		return new GlassStyle(tintTop, tintBottom, radius, borderTop, borderBottom, borderWidth, sheen, shadow, b);
	}

	/** Blends two styles (fast sRGB colour lerp), e.g. for hover states. */
	public GlassStyle lerp(GlassStyle o, float t) {
		if (t <= 0f) return this;
		if (t >= 1f) return o;
		return new GlassStyle(Colors.lerpFast(tintTop, o.tintTop, t), Colors.lerpFast(tintBottom, o.tintBottom, t),
				radius + (o.radius - radius) * t, Colors.lerpFast(borderTop, o.borderTop, t), Colors.lerpFast(borderBottom, o.borderBottom, t),
				borderWidth + (o.borderWidth - borderWidth) * t, sheen + (o.sheen - sheen) * t, shadow.lerp(o.shadow, t),
				t < 0.5f ? blur : o.blur);
	}
}
