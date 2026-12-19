package dev.nativeui.dashboard.ui;

import dev.nativeui.anim.AnimatedFloat;
import dev.nativeui.anim.SpringConfig;
import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.UIRenderer;
import dev.nativeui.client.ui.UIComponent;
import dev.nativeui.dashboard.Stats;

import java.util.function.Function;

/**
 * A live line graph of a {@link Stats.Series}: title and latest value on top, the history drawn
 * as a native polyline over a soft area fill. The vertical scale springs to fit the data.
 * Hovering shows the sample under the mouse.
 */
public final class Sparkline extends UIComponent {
	private final String title;
	private final Stats.Series series;
	private final int color;
	private final Function<Float, String> format;
	private final AnimatedFloat scale = AnimatedFloat.spring(30f, SpringConfig.GENTLE);
	private float floorMax = 30f;
	private float[] points = new float[0];

	public Sparkline(String title, Stats.Series series, int color, Function<Float, String> format) {
		this.title = title;
		this.series = series;
		this.color = color;
		this.format = format;
		prefHeight = 40f;
	}

	/** The smallest top of the scale, so a flat line does not fill the whole height. */
	public Sparkline minScale(float max) {
		floorMax = max;
		scale.snap(max);
		return this;
	}

	@Override
	protected float measureWidth() {
		return 110f;
	}

	@Override
	protected void draw(UIRenderer r, float mouseX, float mouseY, float delta) {
		int n = series.size();
		r.text(title, x, y, Theme.KEY);
		String latest = n == 0 ? "\u2014" : format.apply(series.latest());
		float lw = r.textWidth(latest, Theme.VALUE);
		r.text(latest, x + width - lw, y, Theme.VALUE.withColor(color));

		float gx = x, gy = y + 11f, gw = width, gh = height - 11f;
		r.roundedRect(gx, gy, gw, gh, 4f, 0x14FFFFFF, 0x08FFFFFF);
		// quarter grid lines
		for (int i = 1; i < 4; i++) {
			r.rect(gx + 2, gy + gh * i / 4f, gw - 4, 0.5f, 0x10FFFFFF);
		}
		if (n < 2) {
			r.text("collecting\u2026", gx + 4, gy + gh / 2f - 3f, Theme.SMALL);
			return;
		}

		scale.to(Math.max(floorMax, series.max() * 1.15f));
		float top = Math.max(1f, scale.get());
		int cap = series.capacity();
		float step = gw / (cap - 1);
		float startX = gx + gw - step * (n - 1);
		if (points.length != n * 2) points = new float[n * 2];
		for (int i = 0; i < n; i++) {
			float v = Math.min(1f, series.get(i) / top);
			points[i * 2] = startX + step * i;
			points[i * 2 + 1] = gy + gh - 2f - v * (gh - 4f);
		}
		// area: thin columns fading towards the bottom
		r.scissor(gx, gy, gw, gh);
		for (int i = 0; i < n; i++) {
			float px = points[i * 2], py = points[i * 2 + 1];
			r.roundedRect(px - step / 2f, py, step + 0.3f, gy + gh - py, 0f, Colors.withAlpha(color, 0.28f), Colors.withAlpha(color, 0.02f));
		}
		r.stroke(points, 1.2f, color);
		float ex = points[(n - 1) * 2], ey = points[(n - 1) * 2 + 1];
		r.circle(ex, ey, 1.8f, Colors.WHITE);

		// hover readout
		if (isMouseOver(mouseX, mouseY) && mouseX >= startX - step / 2f) {
			int i = Math.max(0, Math.min(n - 1, Math.round((mouseX - startX) / step)));
			float px = points[i * 2], py = points[i * 2 + 1];
			r.rect(px - 0.25f, gy + 1, 0.5f, gh - 2, 0x60FFFFFF);
			r.circle(px, py, 2.2f, color);
			float ago = (n - 1 - i) * 0.5f;
			String label = format.apply(series.get(i)) + (ago > 0 ? "  \u00B7  " + trim(ago) + "s ago" : "  \u00B7  now");
			float tw = r.textWidth(label, Theme.SMALL) + 6f;
			float tx = Math.max(gx + 2, Math.min(gx + gw - tw - 2, px - tw / 2f));
			r.roundedRect(tx, gy + 2, tw, 9f, 3f, 0xE0161A24);
			r.text(label, tx + 3, gy + 3.5f, Theme.SMALL.withColor(Colors.TEXT));
		}
		r.endScissor();
	}

	private static String trim(float f) {
		return f == Math.floor(f) ? String.valueOf((int) f) : String.valueOf(f);
	}

	@Override
	public void dispose() {
		super.dispose();
		scale.dispose();
	}
}
