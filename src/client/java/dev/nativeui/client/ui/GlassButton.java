package dev.nativeui.client.ui;

import dev.nativeui.anim.AnimatedFloat;
import dev.nativeui.anim.Easing;
import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.GlassStyle;
import dev.nativeui.client.render.Radii;
import dev.nativeui.client.render.Shadow;
import dev.nativeui.client.render.UIRenderer;
import dev.nativeui.client.text.TextRenderer;
import dev.nativeui.client.text.TextStyle;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/**
 * Glass button with spring hover lift, press squash and a material-style ripple from the click
 * point.
 */
public class GlassButton extends UIComponent {
	private Component text;
	private Consumer<GlassButton> onClick = b -> { };
	private GlassStyle style;
	private GlassStyle hoverStyle;
	private int textColor = Colors.TEXT;
	private TextStyle textStyle;
	private final AnimatedFloat ripple = AnimatedFloat.tween(1f, 550, Easing.OUT_CUBIC);
	private float rippleX, rippleY;

	public GlassButton(Component text) {
		this.text = text;
		style(GlassStyle.CHIP);
	}

	public static GlassButton of(String text, Consumer<GlassButton> onClick) {
		return new GlassButton(Component.literal(text)).onClick(onClick);
	}

	/** A button tinted with an accent colour. */
	public static GlassButton accent(String text, int accent, Consumer<GlassButton> onClick) {
		return of(text, onClick).style(GlassStyle.tinted(accent, 0.55f).withRadius(6f));
	}

	public GlassButton text(Component t) {
		this.text = t;
		return this;
	}

	public Component text() {
		return text;
	}

	public GlassButton onClick(Consumer<GlassButton> c) {
		this.onClick = c;
		return this;
	}

	/** Draws the label with a custom font style (its colour overrides {@link #textColor}). */
	public GlassButton textStyle(TextStyle s) {
		this.textStyle = s;
		return this;
	}

	public GlassButton textColor(int c) {
		this.textColor = c;
		return this;
	}

	public GlassButton style(GlassStyle s) {
		this.style = s;
		this.hoverStyle = s.withTint(Colors.lighten(s.tintTop(), 0.08f), Colors.lighten(s.tintBottom(), 0.06f))
				.withBorder(Colors.mulAlpha(s.borderTop() | 0xFF000000, Math.min(1f, Colors.alpha(s.borderTop()) / 255f * 1.5f)),
						s.borderBottom(), s.borderWidth())
				.withShadow(new Shadow(s.shadow().color(), s.shadow().blur() * 1.6f + 4, 0, 0, s.shadow().offsetY() + 2));
		return this;
	}

	@Override
	protected float measureWidth() {
		if (textStyle != null) return TextRenderer.width(text.getString(), textStyle) + 24f;
		return net.minecraft.client.Minecraft.getInstance().font.width(text) + 24f;
	}

	@Override
	protected float measureHeight() {
		return 20f;
	}

	@Override
	protected void draw(UIRenderer r, float mouseX, float mouseY, float delta) {
		float h = clamp01(hover.get());
		float p = press.get();
		float s = 1f - 0.05f * p + 0.02f * h;
		float cx = x + width / 2f, cy = y + height / 2f;

		r.push().scale(s, cx, cy);
		r.translate(0, -1.0f * h);
		GlassStyle st = enabled ? style.lerp(hoverStyle, h) : style.withTint(0x20FFFFFF, 0x10FFFFFF);
		r.glass(x, y, width, height, st);

		float rp = ripple.get();
		if (rp < 1f) {
			float maxR = (float) Math.hypot(Math.max(rippleX - x, x + width - rippleX), Math.max(rippleY - y, y + height - rippleY));
			r.scissor(x, y, width, height);
			r.circle(rippleX, rippleY, Math.max(0.5f, maxR * rp), Colors.withAlpha(0xFFFFFF, 0.28f * (1f - rp)));
			r.endScissor();
		}

		int tc = enabled ? textColor : Colors.TEXT_DISABLED;
		if (textStyle != null) {
			TextStyle ts = enabled ? textStyle : textStyle.withColor(Colors.TEXT_DISABLED).withoutEffects();
			r.textCentered(text.getString(), cx, cy - r.textHeight(ts) / 2f, ts);
		} else {
			r.text(text, cx - r.textWidth(text) / 2f, cy - (r.lineHeight() - 1) / 2f, tc, true);
		}
		r.pop();
	}

	/** Radii of the button, for subclasses drawing extra decorations. */
	protected Radii radii() {
		return Radii.all(style.radius());
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (button != 0 || !enabled) return false;
		pressed = true;
		press.to(1f);
		rippleX = (float) mx;
		rippleY = (float) my;
		ripple.from(0f, 1f);
		playClick();
		return true;
	}

	@Override
	public boolean mouseReleased(double mx, double my, int button) {
		if (!pressed || button != 0) return false;
		pressed = false;
		press.to(0f);
		if (isMouseOver(mx, my)) {
			onClick.accept(this);
		}
		return true;
	}

	@Override
	public void dispose() {
		super.dispose();
		ripple.dispose();
	}
}
