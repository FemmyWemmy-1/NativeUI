package dev.nativeui.client.ui;

import dev.nativeui.anim.AnimationEngine;
import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.UIRenderer;

/** Material-style busy indicator: a rotating arc whose length breathes. */
public class Spinner extends UIComponent {
	private int color = Colors.ACCENT;
	private float thickness = 2.5f;

	public Spinner(float size) {
		prefWidth = size;
		prefHeight = size;
	}

	public Spinner color(int c) {
		this.color = c;
		return this;
	}

	@Override
	protected void draw(UIRenderer r, float mouseX, float mouseY, float delta) {
		float t = (float) AnimationEngine.get().time();
		float cx = x + width / 2f, cy = y + height / 2f;
		float radius = Math.min(width, height) / 2f - thickness / 2f - 0.5f;
		float sweep = 40f + 230f * (0.5f + 0.5f * (float) Math.sin(t * 3.2f));
		float start = (t * 300f) % 360f;
		r.arc(cx, cy, radius, thickness, 0f, 360f, Colors.withAlpha(color, 0.15f));
		r.arc(cx, cy, radius, thickness, start, sweep, color);
	}
}
