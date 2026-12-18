package dev.nativeui.client.demo;

import dev.nativeui.anim.AnimationEngine;
import dev.nativeui.anim.Easing;
import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.GlassStyle;
import dev.nativeui.client.render.UIRenderer;
import dev.nativeui.client.ui.UIComponent;
import dev.nativeui.math.NativeMath;
import net.minecraft.network.chat.Component;

/** Plots an easing curve (sampled natively in one batch) and animates a dot along it. Click to cycle. */
final class EasingPreview extends UIComponent {
	private static final int SAMPLES = 36;
	private static final Easing[] SHOWCASE = {
			Easing.OUT_BACK, Easing.OUT_ELASTIC, Easing.OUT_BOUNCE, Easing.IN_OUT_CUBIC, Easing.EMPHASIZED,
			Easing.IN_OUT_EXPO, Easing.FLUENT, Easing.SMOOTHERSTEP, Easing.LINEAR
	};
	private final float[] in = new float[SAMPLES];
	private final float[] curve = new float[SAMPLES];
	private int index;

	EasingPreview() {
		prefHeight = 44f;
		for (int i = 0; i < SAMPLES; i++) in[i] = i / (SAMPLES - 1f);
		resample();
	}

	private Easing easing() {
		return SHOWCASE[index];
	}

	private void resample() {
		NativeMath.ease(easing(), in, curve, SAMPLES);
	}

	@Override
	protected float measureWidth() {
		return 200f;
	}

	@Override
	protected void draw(UIRenderer r, float mouseX, float mouseY, float delta) {
		float h = clamp01(hover.get());
		r.glass(x, y, width, height, GlassStyle.CHIP.lerp(GlassStyle.CHIP.withTint(0x40FFFFFF, 0x22FFFFFF), h));

		// curve plot
		float px = x + 6, py = y + 6, pw = 52, ph = height - 12;
		r.roundedRect(px, py, pw, ph, 4, 0x22000000);
		for (int i = 0; i < SAMPLES; i++) {
			float cx = px + 4 + (pw - 8) * in[i];
			float cy = py + ph - 6 - (ph - 12) * curve[i];
			r.circle(cx, cy, 0.9f, Colors.mix(Colors.CYAN, Colors.VIOLET, in[i]));
		}

		// moving dot
		float t = (float) (AnimationEngine.get().time() % 2.0) / 1.4f;
		float e = easing().apply(Math.min(1f, t));
		float tx = px + pw + 12, tw = x + width - 10 - tx, ty = y + height - 13;
		r.roundedRect(tx, ty, tw, 3, 1.5f, 0x30FFFFFF);
		float dx = tx + tw * e;
		r.circle(dx, ty + 1.5f, 6f, Colors.withAlpha(Colors.ACCENT, 0.25f));
		r.circle(dx, ty + 1.5f, 3.5f, Colors.WHITE);
		r.text(Component.literal(easing().name()), tx, y + 8, Colors.TEXT, true);
		r.text(Component.literal("click to cycle"), tx, y + 18, Colors.withAlpha(Colors.TEXT_MUTED, 0.5f + 0.5f * h));
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		index = (index + (button == 1 ? SHOWCASE.length - 1 : 1)) % SHOWCASE.length;
		resample();
		playClick();
		return true;
	}
}
