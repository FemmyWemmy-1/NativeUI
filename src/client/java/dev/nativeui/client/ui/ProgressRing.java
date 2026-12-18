package dev.nativeui.client.ui;

import dev.nativeui.anim.AnimatedFloat;
import dev.nativeui.anim.SpringConfig;
import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.UIRenderer;
import net.minecraft.network.chat.Component;

/** Circular progress indicator (native anti-aliased arc) with a percentage in the middle. */
public class ProgressRing extends UIComponent {
	private final AnimatedFloat progress = AnimatedFloat.spring(0f, SpringConfig.GENTLE);
	private int color = Colors.CYAN;
	private float thickness = 3.5f;
	private boolean showLabel = true;

	public ProgressRing(float size) {
		prefWidth = size;
		prefHeight = size;
	}

	public ProgressRing progress(float p) {
		progress.to(clamp01(p));
		return this;
	}

	public ProgressRing color(int c) {
		this.color = c;
		return this;
	}

	public ProgressRing thickness(float t) {
		this.thickness = t;
		return this;
	}

	public ProgressRing showLabel(boolean s) {
		this.showLabel = s;
		return this;
	}

	@Override
	protected void draw(UIRenderer r, float mouseX, float mouseY, float delta) {
		float cx = x + width / 2f, cy = y + height / 2f;
		float radius = Math.min(width, height) / 2f - thickness / 2f - 1f;
		float p = clamp01(progress.get());
		r.arc(cx, cy, radius, thickness, 0f, 360f, 0x30FFFFFF);
		if (p > 0.001f) {
			r.arc(cx, cy, radius, thickness + 3f, 0f, 360f * p, Colors.withAlpha(color, 0.18f));
			r.arc(cx, cy, radius, thickness, 0f, 360f * p, color);
		}
		if (showLabel) {
			Component t = Component.literal(Math.round(p * 100) + "%");
			r.text(t, cx - r.textWidth(t) / 2f, cy - 3.5f, Colors.TEXT, true);
		}
	}

	@Override
	public void dispose() {
		super.dispose();
		progress.dispose();
	}
}
