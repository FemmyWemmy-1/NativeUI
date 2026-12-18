package dev.nativeui.client.ui;

import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.UIRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.function.Supplier;

/** Text, static or live ({@link Supplier}), optionally scaled. Vertically centred in its bounds. */
public class Label extends UIComponent {
	public enum TextAlign { LEFT, CENTER, RIGHT }

	private Supplier<Component> text;
	private int color = Colors.TEXT;
	private float scale = 1f;
	private boolean shadow;
	private TextAlign textAlign = TextAlign.LEFT;

	public Label(Component text) {
		this(() -> text);
	}

	public Label(Supplier<Component> text) {
		this.text = text;
	}

	public static Label of(String text) {
		return new Label(Component.literal(text));
	}

	public static Label title(String text) {
		return new Label(Component.literal(text)).scale(1.5f).shadow(true);
	}

	public static Label muted(String text) {
		return new Label(Component.literal(text)).color(Colors.TEXT_MUTED);
	}

	public Label text(Component t) {
		this.text = () -> t;
		return this;
	}

	public Label color(int c) {
		this.color = c;
		return this;
	}

	public Label scale(float s) {
		this.scale = s;
		return this;
	}

	public Label shadow(boolean s) {
		this.shadow = s;
		return this;
	}

	public Label align(TextAlign a) {
		this.textAlign = a;
		return this;
	}

	@Override
	protected float measureWidth() {
		return Minecraft.getInstance().font.width(text.get()) * scale;
	}

	@Override
	protected float measureHeight() {
		return (Minecraft.getInstance().font.lineHeight - 1) * scale;
	}

	@Override
	protected void draw(UIRenderer r, float mouseX, float mouseY, float delta) {
		Component t = text.get();
		float w = r.textWidth(t) * scale;
		float tx = switch (textAlign) {
			case LEFT -> x;
			case CENTER -> x + (width - w) / 2f;
			case RIGHT -> x + width - w;
		};
		float ty = y + (height - (r.lineHeight() - 1) * scale) / 2f;
		r.textScaled(t, tx, ty, scale, enabled ? color : Colors.TEXT_DISABLED, shadow);
	}
}
