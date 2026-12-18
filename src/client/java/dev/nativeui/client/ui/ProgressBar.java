package dev.nativeui.client.ui;

import dev.nativeui.anim.AnimatedFloat;
import dev.nativeui.anim.AnimationEngine;
import dev.nativeui.anim.Easing;
import dev.nativeui.anim.SpringConfig;
import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.Radii;
import dev.nativeui.client.render.Shadow;
import dev.nativeui.client.render.UIRenderer;

/** Pill progress bar with a gradient fill, a travelling shimmer, and an indeterminate mode. */
public class ProgressBar extends UIComponent {
	private final AnimatedFloat progress = AnimatedFloat.spring(0f, SpringConfig.GENTLE);
	private int colorStart = Colors.ACCENT;
	private int colorEnd = Colors.VIOLET;
	private boolean indeterminate;

	public ProgressBar() {
		prefHeight = 6f;
	}

	public ProgressBar colors(int start, int end) {
		this.colorStart = start;
		this.colorEnd = end;
		return this;
	}

	public ProgressBar progress(float p) {
		progress.to(clamp01(p));
		return this;
	}

	public ProgressBar indeterminate(boolean v) {
		this.indeterminate = v;
		return this;
	}

	@Override
	protected float measureWidth() {
		return 120f;
	}

	@Override
	protected void draw(UIRenderer r, float mouseX, float mouseY, float delta) {
		float rad = height / 2f;
		r.roundedRect(x, y, width, height, rad, 0x30FFFFFF, 0x20FFFFFF);
		float time = (float) AnimationEngine.get().time();
		float start, end;
		if (indeterminate) {
			float t = (time * 0.7f) % 1f;
			float head = Easing.IN_OUT_CUBIC.apply(Math.min(1f, t * 1.4f));
			float tail = Easing.IN_OUT_CUBIC.apply(Math.max(0f, t * 1.4f - 0.4f));
			start = tail;
			end = head;
		} else {
			start = 0f;
			end = clamp01(progress.get());
		}
		float fx = x + width * start, fw = width * (end - start);
		if (fw <= 0.5f) return;
		int c1 = Colors.mix(colorStart, colorEnd, start);
		int c2 = Colors.mix(colorStart, colorEnd, end);
		r.shadow(fx, y, fw, height, Radii.all(rad), Shadow.glow(Colors.withAlpha(c2, 0.4f), 6f), true);
		// horizontal gradient approximated by slicing (vertical gradients are native-exact)
		int slices = Math.max(1, Math.min(12, (int) (fw / 8)));
		r.scissor(fx, y - 1, fw, height + 2);
		for (int i = 0; i < slices; i++) {
			float a = i / (float) slices, b = (i + 1) / (float) slices;
			int col = Colors.mix(c1, c2, (a + b) / 2f);
			float sx = fx + fw * a;
			float sw = fw * (b - a) + 0.5f;
			Radii rr = new Radii(i == 0 ? rad : 0, i == slices - 1 ? rad : 0, i == slices - 1 ? rad : 0, i == 0 ? rad : 0);
			r.roundedRect(sx, y, sw, height, rr, Colors.lighten(col, 0.06f), col);
		}
		// shimmer
		float sh = ((time * 0.6f) % 1.4f) - 0.2f;
		float shX = fx + fw * sh;
		for (int i = 0; i < 6; i++) {
			float off = (i - 2.5f) * 3f;
			float a = 1f - Math.abs(i - 2.5f) / 3f;
			r.rect(shX + off, y, 3f, height, Colors.withAlpha(0xFFFFFF, 0.18f * a));
		}
		r.endScissor();
	}

	@Override
	public void dispose() {
		super.dispose();
		progress.dispose();
	}
}
