package dev.nativeui.dashboard.ui;

import dev.nativeui.anim.AnimatedFloat;
import dev.nativeui.anim.SpringConfig;
import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.UIRenderer;
import dev.nativeui.client.ui.UIComponent;
import dev.nativeui.dashboard.DashboardData;
import dev.nativeui.dashboard.Stats;

import java.util.List;

/**
 * A live compass. In heading-up mode (the default) the dial turns as you look around and the
 * marker at the top is where you face; click to switch to north-up, where the dial stays and a
 * needle turns instead (the switch is animated). Waypoints of this dimension sit on the rim;
 * hover one to see its name and distance.
 */
public final class Compass extends UIComponent {
	private static final String[] CARDINALS = {"N", "E", "S", "W"};

	/** Heading, unwrapped so the spring never spins the long way round. */
	private final AnimatedFloat heading = AnimatedFloat.spring(0f, SpringConfig.of(300f, 30f));
	/** 1 = heading-up, 0 = north-up. */
	private final AnimatedFloat headingUp = AnimatedFloat.spring(1f, SpringConfig.of(200f, 22f));
	private float unwrapped;
	private boolean first = true;
	private boolean northUp;

	public Compass(float size) {
		prefWidth = size;
		prefHeight = size;
	}

	public boolean isNorthUp() {
		return northUp;
	}

	public Compass northUp(boolean v) {
		northUp = v;
		headingUp.to(v ? 0f : 1f);
		return this;
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (button != 0 || !isMouseOver(mx, my)) return false;
		northUp(!northUp);
		return true;
	}

	@Override
	protected void draw(UIRenderer r, float mouseX, float mouseY, float delta) {
		float h = Stats.heading();
		if (first) {
			unwrapped = h;
			heading.snap(h);
			first = false;
		}
		float diff = ((h - Stats.wrap(unwrapped)) + 540f) % 360f - 180f;
		unwrapped += diff;
		heading.to(unwrapped);

		float cx = x + width / 2f, cy = y + height / 2f;
		float R = Math.min(width, height) / 2f - 1f;
		float blend = headingUp.get();
		float dial = heading.get() * blend;          // how far the dial is turned
		float needle = heading.get() * (1f - blend); // where the needle points on the dial

		r.circle(cx, cy, R, 0x38000000);
		r.circle(cx, cy, R - 0.5f, Colors.withAlpha(0xFFFFFF, 0.05f + 0.04f * hover.get()));
		r.arc(cx, cy, R - 0.6f, 1f, 0f, 360f, 0x50FFFFFF);

		for (int deg = 0; deg < 360; deg += 15) {
			boolean major = deg % 90 == 0, mid = deg % 45 == 0;
			float a = (float) Math.toRadians(deg - dial);
			float outer = R - 2.5f, inner = R - (major ? 6.5f : mid ? 5f : 4f);
			float sx = (float) Math.sin(a), sy = (float) -Math.cos(a);
			r.line(cx + sx * inner, cy + sy * inner, cx + sx * outer, cy + sy * outer, major ? 1.1f : 0.7f,
					major ? 0xC0FFFFFF : 0x50FFFFFF);
		}
		for (int i = 0; i < 4; i++) {
			float a = (float) Math.toRadians(i * 90 - dial);
			float lr = R - 11f;
			float lx = cx + (float) Math.sin(a) * lr, ly = cy - (float) Math.cos(a) * lr;
			var style = Theme.VALUE.withColor(i == 0 ? Colors.DANGER : Colors.TEXT);
			r.textCentered(CARDINALS[i], lx, ly - r.textHeight(style) / 2f, style);
		}

		// facing marker (top in heading-up mode) / needle (north-up mode)
		float na = (float) Math.toRadians(needle);
		float nx = (float) Math.sin(na), ny = (float) -Math.cos(na);
		float px = -ny, py = nx;
		float tipR = R - 1f, baseR = R - 7f;
		r.stroke(new float[]{
				cx + nx * baseR + px * 3f, cy + ny * baseR + py * 3f,
				cx + nx * tipR, cy + ny * tipR,
				cx + nx * baseR - px * 3f, cy + ny * baseR - py * 3f}, 1.4f, Colors.ACCENT);
		if (blend < 0.98f) {
			int c = Colors.withAlpha(Colors.ACCENT, 1f - blend);
			r.line(cx + nx * 4f, cy + ny * 4f, cx + nx * (baseR - 1f), cy + ny * (baseR - 1f), 1f, c);
		}

		// center readout
		String deg = String.format(java.util.Locale.ROOT, "%03d\u00B0", Math.round(Stats.wrap(heading.get())) % 360);
		r.textCentered(deg, cx, cy - r.textHeight(Theme.VALUE) / 2f - 2f, Theme.VALUE);
		r.textCentered(Stats.compassPoint(Stats.wrap(heading.get())), cx, cy + 3f, Theme.SMALL);

		// waypoints on the rim
		DashboardData.Waypoint target = DashboardData.target();
		DashboardData.Waypoint hovered = null;
		float hx = 0, hy = 0;
		List<DashboardData.Waypoint> wps = DashboardData.waypoints();
		for (DashboardData.Waypoint w : wps) {
			if (!Stats.isHere(w)) continue;
			float a = (float) Math.toRadians(Stats.bearingTo(w.x, w.z) - dial);
			float wr = R - 3.5f;
			float wx = cx + (float) Math.sin(a) * wr, wy = cy - (float) Math.cos(a) * wr;
			boolean isTarget = w == target;
			if (isTarget) {
				r.circle(wx, wy, 4.2f, Colors.withAlpha(w.color, 0.35f));
			}
			r.circle(wx, wy, isTarget ? 2.6f : 1.9f, w.color);
			float dx = mouseX - wx, dy = mouseY - wy;
			if (dx * dx + dy * dy < 16f) {
				hovered = w;
				hx = wx;
				hy = wy;
			}
		}
		if (hovered != null) {
			String label = hovered.name + " \u00B7 " + Stats.distanceText(Stats.distanceTo(hovered));
			float tw = r.textWidth(label, Theme.SMALL) + 6f;
			float tx = Math.max(x - 20f, Math.min(x + width + 20f - tw, hx - tw / 2f));
			float ty = hy < cy ? hy - 13f : hy + 4f;
			r.roundedRect(tx, ty, tw, 9f, 3f, 0xE8161A24);
			r.text(label, tx + 3, ty + 1.5f, Theme.SMALL.withColor(Colors.TEXT));
		}
	}

	@Override
	public void dispose() {
		super.dispose();
		heading.dispose();
		headingUp.dispose();
	}
}
