package dev.nativeui.client.ui;

import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.UIRenderer;
import dev.nativeui.client.text.TextRenderer;
import dev.nativeui.client.text.TextStyle;
import dev.nativeui.client.text.UIFont;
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
	private TextStyle style;
	private boolean ellipsis;
	private String fitSource, fitResult;
	private float fitWidth;
	private TextStyle fitStyle;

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

	/**
	 * Renders with a custom font style instead of the vanilla font. The style's colour is used as
	 * is ({@link #color} and {@link #scale} apply only to vanilla text).
	 */
	public Label style(TextStyle s) {
		this.style = s;
		return this;
	}

	/** Shorthand for {@code style(TextStyle.of(font, size, color))}. */
	public Label font(UIFont font, float size) {
		return style(TextStyle.of(font, size, color));
	}

	/**
	 * Shortens styled text that is wider than the label with an ellipsis instead of letting it
	 * overflow. Use it with a width the layout limits (for example {@code width(0).grow(1)}).
	 */
	public Label ellipsis(boolean e) {
		this.ellipsis = e;
		return this;
	}

	public Label align(TextAlign a) {
		this.textAlign = a;
		return this;
	}

	@Override
	protected float measureWidth() {
		if (style != null) return TextRenderer.width(text.get().getString(), style);
		return Minecraft.getInstance().font.width(text.get()) * scale;
	}

	@Override
	protected float measureHeight() {
		if (style != null) return TextRenderer.boxHeight(style);
		return (Minecraft.getInstance().font.lineHeight - 1) * scale;
	}

	@Override
	protected void draw(UIRenderer r, float mouseX, float mouseY, float delta) {
		Component t = text.get();
		if (style != null) {
			String str = t.getString();
			TextStyle st = enabled ? style : style.withColor(Colors.TEXT_DISABLED).withoutEffects();
			if (ellipsis) {
				if (!str.equals(fitSource) || width != fitWidth || !st.equals(fitStyle)) {
					fitSource = str;
					fitWidth = width;
					fitStyle = st;
					fitResult = TextRenderer.ellipsize(str, width, st);
				}
				str = fitResult;
			}
			float sw = r.textWidth(str, st);
			float sx = switch (textAlign) {
				case LEFT -> x;
				case CENTER -> x + (width - sw) / 2f;
				case RIGHT -> x + width - sw;
			};
			r.text(str, sx, y + (height - r.textHeight(st)) / 2f, st);
			return;
		}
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
