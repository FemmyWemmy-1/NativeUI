package dev.nativeui.client.ui;

import dev.nativeui.anim.AnimatedFloat;
import dev.nativeui.anim.SpringConfig;
import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.Radii;
import dev.nativeui.client.render.Shadow;
import dev.nativeui.client.render.UIRenderer;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.function.Consumer;
import java.util.function.Function;

/** Continuous or stepped slider. The knob follows the value through a spring. */
public class Slider extends UIComponent {
	private final Component label;
	private final float min, max;
	private float step;
	private float value;
	private int accent = Colors.ACCENT;
	private Function<Float, String> format = v -> String.format("%.2f", v);
	private Consumer<Float> onChange = v -> { };
	private final AnimatedFloat display;
	private final AnimatedFloat drag = AnimatedFloat.spring(0f, SpringConfig.SNAPPY);
	private boolean dragging;

	public Slider(Component label, float min, float max, float value) {
		this.label = label;
		this.min = min;
		this.max = max;
		this.value = clamp(value);
		this.display = AnimatedFloat.spring(fraction(this.value), SpringConfig.of(400f, 32f));
	}

	public static Slider of(String label, float min, float max, float value, Consumer<Float> onChange) {
		return new Slider(Component.literal(label), min, max, value).onChange(onChange);
	}

	public Slider step(float s) {
		this.step = s;
		return this;
	}

	public Slider format(Function<Float, String> f) {
		this.format = f;
		return this;
	}

	public Slider accent(int c) {
		this.accent = c;
		return this;
	}

	public Slider onChange(Consumer<Float> c) {
		this.onChange = c;
		return this;
	}

	public float value() {
		return value;
	}

	public Slider value(float v) {
		v = clamp(v);
		if (step > 0) v = min + Math.round((v - min) / step) * step;
		if (v != value) {
			value = v;
			display.to(fraction(v));
			onChange.accept(v);
		}
		return this;
	}

	private float clamp(float v) {
		return Math.max(min, Math.min(max, v));
	}

	private float fraction(float v) {
		return max > min ? (v - min) / (max - min) : 0f;
	}

	@Override
	protected float measureWidth() {
		return 140f;
	}

	@Override
	protected float measureHeight() {
		return 24f;
	}

	private float trackX() {
		return x + 5f;
	}

	private float trackW() {
		return width - 10f;
	}

	@Override
	protected void draw(UIRenderer r, float mouseX, float mouseY, float delta) {
		float h = clamp01(hover.get());
		float d = clamp01(drag.get());
		r.text(label, x, y, Colors.TEXT);
		Component val = Component.literal(format.apply(value));
		r.text(val, x + width - r.textWidth(val), y, Colors.mix(Colors.TEXT_MUTED, accent, Math.max(h, d)));

		float ty = y + 16f, th = 4f;
		float tx = trackX(), tw = trackW();
		float f = clamp01(display.get());
		r.roundedRect(tx, ty, tw, th, th / 2f, 0x38FFFFFF);
		if (f > 0f) {
			r.shadow(tx, ty, tw * f, th, Radii.all(th / 2f), Shadow.glow(Colors.withAlpha(accent, 0.35f + 0.3f * d), 6f), true);
			r.roundedRect(tx, ty, Math.max(th, tw * f), th, th / 2f, Colors.lighten(accent, 0.08f), accent);
		}
		float kr = 4.5f + 1.2f * h + 1.3f * d;
		float kx = tx + tw * f, ky = ty + th / 2f;
		r.shadow(kx - kr, ky - kr, kr * 2, kr * 2, Radii.all(kr), new Shadow(0x60000000, 5, 0, 0, 1.5f), false);
		r.circle(kx, ky, kr, 0xFFFFFFFF);
		r.circle(kx, ky, kr * 0.45f * d, accent);
	}

	private void setFromMouse(double mx) {
		value(min + (float) ((mx - trackX()) / trackW()) * (max - min));
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (button != 0) return false;
		dragging = true;
		drag.to(1f);
		setFromMouse(mx);
		return true;
	}

	@Override
	public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
		if (!dragging) return false;
		setFromMouse(mx);
		return true;
	}

	@Override
	public boolean mouseReleased(double mx, double my, int button) {
		if (!dragging) return false;
		setFromMouse(mx); // catches the final position even if no drag event arrived
		dragging = false;
		drag.to(0f);
		return true;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		float s = step > 0 ? step : (max - min) / 50f;
		value(value + (float) Math.signum(sy) * s);
		return true;
	}

	@Override
	public boolean keyPressed(int key, int scancode, int modifiers) {
		if (!hovered) return false;
		float s = step > 0 ? step : (max - min) / 50f;
		if (key == GLFW.GLFW_KEY_LEFT) { value(value - s); return true; }
		if (key == GLFW.GLFW_KEY_RIGHT) { value(value + s); return true; }
		return false;
	}

	@Override
	public void dispose() {
		super.dispose();
		display.dispose();
		drag.dispose();
	}
}
