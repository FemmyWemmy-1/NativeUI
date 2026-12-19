package dev.nativeui.dashboard.ui;

import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.UIRenderer;
import dev.nativeui.client.text.TextRenderer;
import dev.nativeui.client.ui.UIComponent;

import java.util.function.Supplier;

/** "Key ........ value" on one line, the value read live every frame. Hover highlights it. */
public final class InfoRow extends UIComponent {
	private final String key;
	private final Supplier<String> value;
	private int valueColor = Colors.TEXT;

	public InfoRow(String key, Supplier<String> value) {
		this.key = key;
		this.value = value;
		prefHeight = 10f;
	}

	public InfoRow valueColor(int argb) {
		valueColor = argb;
		return this;
	}

	@Override
	protected float measureWidth() {
		return 100f;
	}

	@Override
	protected void draw(UIRenderer r, float mouseX, float mouseY, float delta) {
		float h = hover.get();
		if (h > 0.01f) {
			r.roundedRect(x - 3, y - 1, width + 6, height + 2, 3f, Colors.withAlpha(0xFFFFFF, 0.07f * h));
		}
		float ty = y + (height - r.textHeight(Theme.KEY)) / 2f;
		r.text(key, x, ty, Theme.KEY);
		float kw = r.textWidth(key, Theme.KEY) + 6f;
		String v = TextRenderer.ellipsize(value.get(), Math.max(0f, width - kw), Theme.VALUE);
		r.text(v, x + width - r.textWidth(v, Theme.VALUE), ty, Theme.VALUE.withColor(valueColor));
	}
}
