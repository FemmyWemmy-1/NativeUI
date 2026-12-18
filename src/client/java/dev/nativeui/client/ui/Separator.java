package dev.nativeui.client.ui;

import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.UIRenderer;

/** A hairline that fades out towards both ends. */
public class Separator extends UIComponent {
	private int color = 0x40FFFFFF;

	public Separator() {
		prefHeight = 1f;
	}

	public Separator color(int c) {
		this.color = c;
		return this;
	}

	@Override
	protected void draw(UIRenderer r, float mouseX, float mouseY, float delta) {
		float cy = y + height / 2f;
		float h = 1f / r.guiScale();
		int steps = 8;
		float seg = width / (steps * 2f);
		for (int i = 0; i < steps * 2; i++) {
			float t = 1f - Math.abs((i + 0.5f) / steps - 1f);
			r.rect(x + seg * i, cy, seg + 0.01f, Math.max(h, 0.5f), Colors.mulAlpha(color, t));
		}
	}
}
