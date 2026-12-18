package dev.nativeui.client.demo;

import dev.nativeui.anim.AnimatedFloat;
import dev.nativeui.anim.AnimationEngine;
import dev.nativeui.anim.CubicBezier;
import dev.nativeui.anim.DecayConfig;
import dev.nativeui.anim.Easing;
import dev.nativeui.anim.GravityConfig;
import dev.nativeui.anim.Keyframes;
import dev.nativeui.anim.MotionPath;
import dev.nativeui.anim.SpringConfig;
import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.GlassStyle;
import dev.nativeui.client.render.UIRenderer;
import dev.nativeui.client.ui.UIComponent;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Plays one kind of motion at a time and plots what the engine actually produced (value over
 * time), so springs, curves, keyframes and physics can be compared. Click to cycle; the
 * showcase's right-click menu lists them all.
 */
final class MotionLab extends UIComponent {
	private static final float CYCLE = 2.2f;
	private static final int TRACE = 160;

	enum Kind { EASING, BEZIER, SPRING, KEYFRAMES, GRAVITY, FLING, PATH }

	record Demo(String name, String kind, Kind type, Object config) {
	}

	static final List<Demo> DEMOS = List.of(
			new Demo("OUT_BACK", "easing", Kind.EASING, Easing.OUT_BACK),
			new Demo("cubic-bezier(.34,1.56,.64,1)", "bezier curve", Kind.BEZIER, CubicBezier.OVERSHOOT),
			new Demo("cubic-bezier(.36,0,.66,-.56)", "bezier curve", Kind.BEZIER, CubicBezier.ANTICIPATE),
			new Demo("Wobbly spring", "spring physics", Kind.SPRING, SpringConfig.WOBBLY),
			new Demo("Monotone keyframes", "spline", Kind.KEYFRAMES,
					Keyframes.monotone().at(0, 0).at(350, 0.75f).at(700, 0.6f).at(1100, 1f)),
			new Demo("Catmull-Rom keyframes", "spline", Kind.KEYFRAMES,
					Keyframes.smooth().at(0, 0).at(350, 0.75f).at(700, 0.6f).at(1100, 1f)),
			new Demo("Eased keyframes", "spline + bezier", Kind.KEYFRAMES,
					Keyframes.linear().at(0, 0, CubicBezier.EASE_IN_OUT).at(500, 1f, CubicBezier.ANTICIPATE).at(1100, 0.4f)),
			new Demo("Gravity bounce", "physics", Kind.GRAVITY, GravityConfig.BALL),
			new Demo("Fling + rubber band", "inertia", Kind.FLING, DecayConfig.NORMAL.withBounds(0f, 1f)),
			new Demo("Motion path", "spline path", Kind.PATH,
					MotionPath.loopThrough(0.08f, 0.5f, 0.3f, 0.1f, 0.62f, 0.75f, 0.92f, 0.3f, 0.6f, 0.92f, 0.22f, 0.86f)),
			new Demo("Bézier path", "bezier path", Kind.PATH,
					MotionPath.bezier(0.06f, 0.9f, 0.1f, 0f, 0.55f, 0.1f, 0.5f, 0.5f, 0.45f, 0.95f, 0.95f, 1f, 0.94f, 0.1f)));

	private int index;
	private double cycleStart = -1;
	private AnimatedFloat live;
	private Keyframes.Player player;
	private final float[] traceT = new float[TRACE], traceV = new float[TRACE];
	private int traceCount;
	private final float[] point = new float[3];

	MotionLab() {
		prefHeight = 44f;
	}

	@Override
	protected float measureWidth() {
		return 200f;
	}

	/** Shows the demo at {@code i} and restarts it. */
	void select(int i) {
		index = Math.floorMod(i, DEMOS.size());
		cycleStart = -1;
	}

	private Demo demo() {
		return DEMOS.get(index);
	}

	private void restart() {
		cycleStart = AnimationEngine.get().time();
		traceCount = 0;
		if (live != null) live.dispose();
		live = null;
		player = null;
		Demo d = demo();
		switch (d.type) {
			case EASING -> live = AnimatedFloat.tween(0f, 1200, (Easing) d.config).to(1f);
			case BEZIER -> live = AnimatedFloat.tween(0f, 1200, (CubicBezier) d.config).to(1f);
			case SPRING -> live = AnimatedFloat.spring(0f, (SpringConfig) d.config).to(1f);
			case KEYFRAMES -> player = ((Keyframes) d.config).play();
			case GRAVITY -> live = AnimatedFloat.gravity(0f, (GravityConfig) d.config).to(1f);
			case FLING -> live = AnimatedFloat.decay(0f).fling(3.4f, (DecayConfig) d.config);
			case PATH -> live = AnimatedFloat.tween(0f, 1800, CubicBezier.EASE_IN_OUT).to(1f);
		}
	}

	private float value() {
		return player != null ? player.get() : live.get();
	}

	@Override
	protected void draw(UIRenderer r, float mouseX, float mouseY, float delta) {
		double now = AnimationEngine.get().time();
		if (cycleStart < 0 || now - cycleStart > CYCLE) restart();
		float t = (float) (now - cycleStart);
		float v = value();
		if (traceCount < TRACE && (traceCount == 0 || t - traceT[traceCount - 1] > 1 / 90f)) {
			traceT[traceCount] = t;
			traceV[traceCount] = v;
			traceCount++;
		}

		float h = clamp01(hover.get());
		r.glass(x, y, width, height, GlassStyle.CHIP.lerp(GlassStyle.CHIP.withTint(0x40FFFFFF, 0x22FFFFFF), h));

		float px = x + 6, py = y + 6, pw = 52, ph = height - 12;
		r.roundedRect(px, py, pw, ph, 4, 0x22000000);
		Demo d = demo();
		if (d.type == Kind.PATH) {
			drawPath(r, (MotionPath) d.config, v, px + 4, py + 4, pw - 8, ph - 8);
		} else {
			drawTrace(r, px + 4, py + 4, pw - 8, ph - 8, t);
		}

		// the moving dot on the track
		float tx = px + pw + 12, tw = x + width - 10 - tx, ty = y + height - 13;
		r.roundedRect(tx, ty, tw, 3, 1.5f, 0x30FFFFFF);
		float dx = tx + tw * v;
		r.circle(dx, ty + 1.5f, 6f, Colors.withAlpha(Colors.ACCENT, 0.25f));
		r.circle(dx, ty + 1.5f, 3.5f, Colors.WHITE);
		r.text(Component.literal(fit(r, d.name, tw)), tx, y + 8, Colors.TEXT, true);
		r.text(Component.literal(d.kind + " \u00B7 click to cycle"), tx, y + 18, Colors.withAlpha(Colors.TEXT_MUTED, 0.5f + 0.5f * h));
	}

	private static String fit(UIRenderer r, String s, float w) {
		if (r.textWidth(Component.literal(s)) <= w) return s;
		while (s.length() > 1 && r.textWidth(Component.literal(s + "\u2026")) > w) s = s.substring(0, s.length() - 1);
		return s + "\u2026";
	}

	/** Value over time as recorded this cycle; y spans -0.25..1.25 so overshoot stays visible. */
	private void drawTrace(UIRenderer r, float gx, float gy, float gw, float gh, float now) {
		float y0 = gy + gh * (1.25f / 1.5f), y1 = gy + gh * (0.25f / 1.5f);
		r.rect(gx, y0, gw, 0.5f, 0x26FFFFFF);
		r.rect(gx, y1, gw, 0.5f, 0x26FFFFFF);
		if (traceCount < 2) return;
		float[] pts = new float[traceCount * 2];
		for (int i = 0; i < traceCount; i++) {
			pts[2 * i] = gx + gw * Math.min(1f, traceT[i] / (CYCLE * 0.9f));
			pts[2 * i + 1] = y0 + (y1 - y0) * Math.max(-0.25f, Math.min(1.25f, traceV[i]));
		}
		r.stroke(pts, 1.2f, Colors.mix(Colors.CYAN, Colors.VIOLET, 0.4f));
		r.circle(pts[pts.length - 2], pts[pts.length - 1], 1.8f, Colors.WHITE);
	}

	private void drawPath(UIRenderer r, MotionPath path, float progress, float gx, float gy, float gw, float gh) {
		float[] full = path.polyline();
		for (int i = 0; i < full.length; i += 2) {
			full[i] = gx + gw * full[i];
			full[i + 1] = gy + gh * full[i + 1];
		}
		r.stroke(full, 1f, 0x40FFFFFF);
		float[] done = path.polyline(0f, progress);
		for (int i = 0; i < done.length; i += 2) {
			done[i] = gx + gw * done[i];
			done[i + 1] = gy + gh * done[i + 1];
		}
		r.stroke(done, 1.4f, Colors.mix(Colors.CYAN, Colors.VIOLET, progress));
		path.at(progress, point);
		r.circle(gx + gw * point[0], gy + gh * point[1], 2.2f, Colors.WHITE);
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (button != 0) return false;  // right-click opens the context menu
		select(index + 1);
		playClick();
		return true;
	}

	@Override
	public void dispose() {
		super.dispose();
		if (live != null) live.dispose();
	}
}
