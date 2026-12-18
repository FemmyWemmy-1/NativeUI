package dev.nativeui.client.ui;

import dev.nativeui.client.render.UIRenderer;

/** Empty, flexible space. */
public class Spacer extends UIComponent {
	public static Spacer flexible() {
		return new Spacer().grow(1f);
	}

	public static Spacer fixed(float size) {
		return new Spacer().size(size, size);
	}

	@Override
	protected void draw(UIRenderer r, float mouseX, float mouseY, float delta) {
	}
}
