package dev.nativeui.dashboard.ui;

import dev.nativeui.anim.AnimatedFloat;
import dev.nativeui.anim.SpringConfig;
import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.Radii;
import dev.nativeui.client.render.Shadow;
import dev.nativeui.client.render.UIRenderer;
import dev.nativeui.client.ui.UIComponent;

import java.util.function.Supplier;

/**
 * A labelled bar for a live value (health, food, ...): name on the left, value text on the
 * right, and a gradient bar below that springs to the new level. When the value drops, a pale
 * "damage" trail lingers and then catches up, as in fighting-game health bars.
 */
public final class Meter extends UIComponent {
	/** A reading: how full the bar is (0..1) and what to print. */
	public record Reading(float fraction, String text) {
	}

	private final String name;
	private final Supplier<Reading> source;
	private final int colorStart, colorEnd;
	private final AnimatedFloat level = AnimatedFloat.spring(0f, SpringConfig.of(180f, 22f));
	private final AnimatedFloat trail = AnimatedFloat.spring(0f, SpringConfig.of(40f, 14f));
	private boolean first = true;

	public Meter(String name, int colorStart, int colorEnd, Supplier<Reading> source) {
		this.name = name;
		this.source = source;
		this.colorStart = colorStart;
		this.colorEnd = colorEnd;
		prefHeight = 15f;
	}

	@Override
	protected float measureWidth() {
		return 100f;
	}

	@Override
	protected void draw(UIRenderer r, float mouseX, float mouseY, float delta) {
		Reading reading = source.get();
		float f = Math.max(0f, Math.min(1f, reading.fraction()));
		if (first) {
			level.snap(f);
			trail.snap(f);
			first = false;
		}
		level.to(f);
		// The trail only follows downwards slowly; upwards it jumps with the bar.
		if (f >= trail.get()) trail.snap(level.get());
		else trail.to(f);

		r.text(name, x, y, Theme.KEY);
		float tw = r.textWidth(reading.text(), Theme.VALUE);
		r.text(reading.text(), x + width - tw, y, Theme.VALUE);

		float by = y + height - 4f, bh = 4f, rad = 2f;
		r.roundedRect(x, by, width, bh, rad, 0x30FFFFFF, 0x1CFFFFFF);
		float t = Math.max(0f, Math.min(1f, trail.get()));
		float v = Math.max(0f, Math.min(1f, level.get()));
		if (t > v + 0.002f) {
			r.roundedRect(x, by, width * t, bh, rad, 0xC0FFFFFF, 0x80FFFFFF);
		}
		float fw = width * v;
		if (fw > 0.5f) {
			int end = Colors.mix(colorStart, colorEnd, v);
			r.shadow(x, by, fw, bh, Radii.all(rad), Shadow.glow(Colors.withAlpha(end, 0.35f), 5f), true);
			int slices = Math.max(1, Math.min(8, (int) (fw / 10)));
			r.scissor(x, by - 1, fw, bh + 2);
			for (int i = 0; i < slices; i++) {
				float a = i / (float) slices, b = (i + 1) / (float) slices;
				int c = Colors.mix(colorStart, end, (a + b) / 2f);
				Radii rr = new Radii(i == 0 ? rad : 0, i == slices - 1 ? rad : 0, i == slices - 1 ? rad : 0, i == 0 ? rad : 0);
				r.roundedRect(x + fw * a, by, fw * (b - a) + 0.5f, bh, rr, Colors.lighten(c, 0.08f), c);
			}
			r.endScissor();
		}
	}

	@Override
	public void dispose() {
		super.dispose();
		level.dispose();
		trail.dispose();
	}
}
