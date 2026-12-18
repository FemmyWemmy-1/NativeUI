package dev.nativeui.client.ui;

import dev.nativeui.anim.AnimatedColor;
import dev.nativeui.anim.AnimatedFloat;
import dev.nativeui.anim.SpringConfig;
import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.Shadow;
import dev.nativeui.client.render.UIRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/** iOS-style switch with a springy knob and a colour cross-faded track. */
public class Toggle extends UIComponent {
	private static final float TRACK_W = 24f, TRACK_H = 13f;

	private final Component label;
	private boolean value;
	private int accent = Colors.ACCENT;
	private Consumer<Boolean> onChange = v -> { };
	private final AnimatedFloat knob;
	private final AnimatedFloat stretch = AnimatedFloat.spring(0f, SpringConfig.SNAPPY);
	private final AnimatedColor track;

	public Toggle(Component label, boolean initial) {
		this.label = label;
		this.value = initial;
		this.knob = AnimatedFloat.spring(initial ? 1f : 0f, SpringConfig.of(320f, 22f));
		this.track = AnimatedColor.of(initial ? accent : 0x40FFFFFF);
	}

	public static Toggle of(String label, boolean initial, Consumer<Boolean> onChange) {
		return new Toggle(Component.literal(label), initial).onChange(onChange);
	}

	public Toggle onChange(Consumer<Boolean> c) {
		this.onChange = c;
		return this;
	}

	public Toggle accent(int c) {
		this.accent = c;
		track.snap(value ? c : 0x40FFFFFF);
		return this;
	}

	public boolean value() {
		return value;
	}

	public Toggle value(boolean v) {
		if (v != value) {
			value = v;
			knob.to(v ? 1f : 0f);
			track.to(v ? accent : 0x40FFFFFF);
			onChange.accept(v);
		}
		return this;
	}

	@Override
	protected float measureWidth() {
		return Minecraft.getInstance().font.width(label) + 10f + TRACK_W;
	}

	@Override
	protected float measureHeight() {
		return 16f;
	}

	@Override
	protected void draw(UIRenderer r, float mouseX, float mouseY, float delta) {
		float h = clamp01(hover.get());
		r.text(label, x, y + (height - 8) / 2f, enabled ? Colors.TEXT : Colors.TEXT_DISABLED);

		float tx = x + width - TRACK_W, ty = y + (height - TRACK_H) / 2f;
		int trackColor = track.get();
		r.shadow(tx, ty, TRACK_W, TRACK_H, dev.nativeui.client.render.Radii.all(TRACK_H / 2f),
				Shadow.glow(Colors.withAlpha(accent, 0.45f * clamp01(knob.get()) * (0.6f + 0.4f * h)), 8f), true);
		r.roundedRect(tx, ty, TRACK_W, TRACK_H, TRACK_H / 2f, Colors.lighten(trackColor, 0.04f * h), trackColor);
		r.outline(tx, ty, TRACK_W, TRACK_H, TRACK_H / 2f, 1f, 0x30FFFFFF);

		float k = knob.get();
		float pad = 2f, d = TRACK_H - pad * 2f;
		float grow = 3f * stretch.get();
		float kx = tx + pad + (TRACK_W - pad * 2f - d - grow) * k;
		r.shadow(kx, ty + pad, d + grow, d, dev.nativeui.client.render.Radii.all(d / 2f), new Shadow(0x50000000, 4, 0, 0, 1), false);
		r.roundedRect(kx, ty + pad, d + grow, d, d / 2f, 0xFFFFFFFF, 0xFFE6EAF2);
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (button != 0) return false;
		pressed = true;
		stretch.to(1f);
		return true;
	}

	@Override
	public boolean mouseReleased(double mx, double my, int button) {
		if (!pressed) return false;
		pressed = false;
		stretch.to(0f);
		if (isMouseOver(mx, my)) {
			playClick();
			value(!value);
		}
		return true;
	}

	@Override
	public void dispose() {
		super.dispose();
		knob.dispose();
		stretch.dispose();
	}
}
