package dev.nativeui.client.ui;

import dev.nativeui.anim.AnimatedFloat;
import dev.nativeui.anim.Easing;
import dev.nativeui.client.render.GlassStyle;
import dev.nativeui.client.render.UIRenderer;
import dev.nativeui.layout.FlexDirection;
import dev.nativeui.layout.Insets;

/** A flex container drawn as a glass surface. Styles can be morphed with {@link #animateStyle}. */
public class GlassPanel extends UIContainer {
	protected GlassStyle style;
	private GlassStyle morphFrom;
	private final AnimatedFloat morph = AnimatedFloat.tween(1f, 380, Easing.OUT_CUBIC);

	public GlassPanel(GlassStyle style) {
		this.style = style;
		this.padding = Insets.all(10);
		this.gap = 6;
	}

	public static GlassPanel of(GlassStyle style) {
		return new GlassPanel(style);
	}

	public static GlassPanel row(GlassStyle style) {
		GlassPanel p = new GlassPanel(style);
		p.direction(FlexDirection.ROW);
		return p;
	}

	/** Sets the style immediately. */
	public GlassPanel style(GlassStyle s) {
		this.style = s;
		this.morphFrom = null;
		morph.snap(1f);
		return this;
	}

	/** Cross-fades tint, border, sheen, radius and shadow to {@code target}. */
	public GlassPanel animateStyle(GlassStyle target) {
		morphFrom = currentStyle();
		style = target;
		morph.from(0f, 1f);
		return this;
	}

	/** Target style. */
	public GlassStyle style() {
		return style;
	}

	/** Style as drawn this frame (mid-morph while {@link #animateStyle} runs). */
	public GlassStyle currentStyle() {
		float t = morph.get();
		return morphFrom == null || t >= 1f ? style : morphFrom.lerp(style, t);
	}

	@Override
	protected void drawBackground(UIRenderer r, float mouseX, float mouseY, float delta) {
		r.glass(x, y, width, height, currentStyle());
	}

	@Override
	public void dispose() {
		super.dispose();
		morph.dispose();
	}
}
