package dev.nativeui;

import dev.nativeui.anim.AnimatedFloat;
import dev.nativeui.anim.AnimationEngine;
import dev.nativeui.anim.CubicBezier;
import dev.nativeui.anim.DecayConfig;
import dev.nativeui.anim.GravityConfig;
import dev.nativeui.anim.Keyframes;
import dev.nativeui.anim.MotionPath;
import dev.nativeui.anim.SpringConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhysicsTest {
	private static void run(float seconds) {
		for (int i = 0; i < Math.round(seconds * 60); i++) AnimationEngine.get().tick(1 / 60f);
	}

	@Test
	void cubicBezierCurves() {
		assertEquals(0.5f, CubicBezier.LINEAR.apply(0.5f), 1e-5f);
		assertEquals(0f, CubicBezier.EASE.apply(0f), 0f);
		assertEquals(1f, CubicBezier.EASE.apply(1f), 0f);
		assertTrue(CubicBezier.EASE_OUT.apply(0.3f) > 0.3f);
		assertTrue(CubicBezier.EASE_IN.apply(0.3f) < 0.3f);
		float peak = 0f;
		for (int i = 0; i <= 100; i++) peak = Math.max(peak, CubicBezier.OVERSHOOT.apply(i / 100f));
		assertTrue(peak > 1.05f, "overshoot curve should pass 1");
		assertThrows(IllegalArgumentException.class, () -> CubicBezier.of(1.2f, 0, 0.5f, 1));

		AnimatedFloat f = AnimatedFloat.tween(0f, 1000, CubicBezier.LINEAR).to(10f);
		run(0.5f);
		assertEquals(5f, f.get(), 0.2f);
		run(0.6f);
		assertEquals(10f, f.get(), 0f);
		assertTrue(f.isSettled());
		f.dispose();
	}

	@Test
	void flingCoastsToItsProjection() {
		DecayConfig cfg = DecayConfig.NORMAL;
		AnimatedFloat f = AnimatedFloat.decay(0f).fling(600f, cfg);
		float landing = cfg.project(0f, 600f);
		assertEquals(landing, f.target(), 1e-3f);
		run(0.2f);
		assertTrue(f.get() > 0f && f.get() < landing);
		assertTrue(f.velocity() < 600f && f.velocity() > 0f, "velocity decays");
		run(10f);
		assertTrue(f.isSettled());
		assertEquals(landing, f.get(), 0.01f);
		f.dispose();
	}

	@Test
	void boundedFlingRubberBands() {
		DecayConfig cfg = DecayConfig.NORMAL.withBounds(0f, 100f).forPixels();
		AnimatedFloat f = AnimatedFloat.decay(50f).fling(2000f, cfg);
		float max = 0f;
		for (int i = 0; i < 600; i++) {
			AnimationEngine.get().tick(1 / 60f);
			max = Math.max(max, f.get());
		}
		assertTrue(max > 100f, "overshoots the bound before springing back");
		assertTrue(max < 200f, "but not far");
		assertTrue(f.isSettled());
		assertEquals(100f, f.get(), 0.05f);

		// Retargeting during a fling springs there with momentum.
		f.fling(-500f, cfg);
		run(0.05f);
		f.to(30f);
		run(3f);
		assertEquals(30f, f.get(), 0.05f);
		f.dispose();
	}

	@Test
	void gravityBouncesAndRests() {
		AnimatedFloat f = AnimatedFloat.gravity(0f, GravityConfig.BALL).to(1f);
		int bounces = 0;
		float prevV = 0f, maxV = 0f;
		for (int i = 0; i < 600 && !f.isSettled(); i++) {
			AnimationEngine.get().tick(1 / 120f);
			assertTrue(f.get() <= 1f + 1e-6f, "never passes the floor");
			if (prevV > 0f && f.velocity() < 0f) bounces++;
			prevV = f.velocity();
			maxV = Math.max(maxV, f.velocity());
		}
		assertTrue(f.isSettled());
		assertEquals(1f, f.get(), 0f);
		assertTrue(bounces >= 2, "bounced " + bounces + " times");
		// Speed at the first impact: sqrt(2 g h).
		assertEquals(Math.sqrt(2 * 12.0), maxV, 0.15);

		// No restitution: lands without bouncing.
		AnimatedFloat dead = AnimatedFloat.gravity(5f, GravityConfig.of(30f, 0f)).to(0f);
		run(2f);
		assertTrue(dead.isSettled());
		assertEquals(0f, dead.get(), 0f);
		f.dispose();
		dead.dispose();
	}

	@Test
	void keyframeCurves() {
		Keyframes lin = Keyframes.linear().at(0, 0).at(100, 10).at(200, 0);
		assertEquals(5f, lin.sample(50), 1e-4f);
		assertEquals(5f, lin.sample(150), 1e-4f);
		assertEquals(0f, lin.sample(-50), 0f);
		assertEquals(0f, lin.sample(500), 0f);
		assertEquals(200f, lin.durationMs(), 0f);

		// The smooth curve passes through every key; the monotone one never leaves their range.
		Keyframes smooth = Keyframes.smooth().at(0, 0).at(100, 1).at(150, 1).at(300, 0);
		Keyframes mono = Keyframes.monotone().at(0, 0).at(100, 1).at(150, 1).at(300, 0);
		for (float t : new float[]{0, 100, 150, 300}) {
			assertEquals(Keyframes.linear().at(0, 0).at(100, 1).at(150, 1).at(300, 0).sample(t), smooth.sample(t), 1e-5f);
		}
		float smoothMax = 0f, monoMax = 0f;
		for (int t = 0; t <= 300; t++) {
			smoothMax = Math.max(smoothMax, smooth.sample(t));
			monoMax = Math.max(monoMax, mono.sample(t));
		}
		assertTrue(smoothMax > 1.001f, "Catmull-Rom overshoots between equal keys");
		assertEquals(1f, monoMax, 1e-5f);

		Keyframes step = Keyframes.step().at(0, 1).at(10, 2).at(20, 3);
		assertEquals(1f, step.sample(9.9f), 0f);
		assertEquals(2f, step.sample(10f), 0f);

		// Per-segment easing remaps time inside the segment.
		Keyframes eased = Keyframes.linear().at(0, 0, CubicBezier.EASE_IN).at(100, 100);
		assertTrue(eased.sample(50) < 40f);

		assertThrows(IllegalArgumentException.class, () -> Keyframes.linear().at(10, 0).at(5, 1));
		assertEquals(0f, Keyframes.linear().sample(3), 0f);
		assertEquals(7f, Keyframes.linear().at(0, 7).sample(3), 0f);
		// Growing past the initial capacity.
		Keyframes many = Keyframes.smooth();
		for (int i = 0; i < 40; i++) many.at(i * 10, i % 2, i % 3 == 0 ? CubicBezier.EASE : null);
		assertEquals(1f, many.sample(390), 0f);
	}

	@Test
	void keyframePlayback() {
		Keyframes k = Keyframes.linear().at(0, 0).at(1000, 1);
		Keyframes.Player p = k.play();
		run(0.5f);
		assertEquals(0.5f, p.get(), 0.02f);
		assertFalse(p.isFinished());
		run(0.6f);
		assertEquals(1f, p.get(), 0f);
		assertTrue(p.isFinished());

		Keyframes.Player yo = k.play().repeat(1).yoyo(true);
		run(1.5f);
		assertEquals(0.5f, yo.get(), 0.02f);   // halfway back
		run(1f);
		assertTrue(yo.isFinished());
		assertEquals(0f, yo.get(), 0f);

		Keyframes.Player looping = k.play().loop().delay(250);
		run(0.2f);
		assertEquals(0f, looping.get(), 0f);
		run(1.55f);
		assertEquals(0.5f, looping.get(), 0.02f);
		assertFalse(looping.isFinished());
	}

	@Test
	void motionPaths() {
		MotionPath line = MotionPath.lines(0, 0, 100, 0, 100, 50);
		assertEquals(150f, line.length(), 1e-3f);
		float[] p = line.at(0.5f);
		assertEquals(75f, p[0], 1e-3f);
		assertEquals(0f, p[1], 1e-3f);
		assertEquals(0f, p[2], 1e-3f);
		p = line.at(0.9f);
		assertEquals(100f, p[0], 1e-3f);
		assertEquals(35f, p[1], 1e-3f);
		assertEquals(90f, p[2], 1e-3f);   // heading down (+y)

		// A Catmull-Rom path passes through its points; constant speed means equal steps cover equal distance.
		MotionPath curve = MotionPath.through(0, 0, 50, 40, 100, 0, 150, 40);
		float[] start = curve.at(0f), end = curve.at(1f);
		assertEquals(0f, start[0], 1e-3f);
		assertEquals(150f, end[0], 1e-3f);
		assertEquals(40f, end[1], 1e-3f);
		float[] a = curve.at(0.30f), b = curve.at(0.35f), c = curve.at(0.70f), d = curve.at(0.75f);
		double ab = Math.hypot(b[0] - a[0], b[1] - a[1]), cd = Math.hypot(d[0] - c[0], d[1] - c[1]);
		assertEquals(ab, cd, ab * 0.02);

		// A Bézier with collinear controls is a straight line.
		MotionPath bz = MotionPath.bezier(0, 0, 10, 0, 20, 0, 30, 0);
		assertEquals(30f, bz.length(), 1e-3f);
		assertThrows(IllegalArgumentException.class, () -> MotionPath.bezier(0, 0, 1, 1, 2, 2));

		float[] poly = curve.polyline();
		assertTrue(poly.length / 2 <= MotionPath.MAX_POLYLINE_POINTS);
		assertEquals(0f, poly[0], 1e-3f);
		float[] half = curve.polyline(0f, 0.5f);
		float[] mid = curve.at(0.5f);
		assertEquals(mid[0], half[half.length - 2], 1e-3f);

		MotionPath loop = MotionPath.loopThrough(0, 0, 100, 0, 100, 100, 0, 100);
		float[] back = loop.at(1f);
		assertEquals(0f, back[0], 1e-3f);
		assertEquals(0f, back[1], 1e-3f);
	}

	@Test
	void configValidation() {
		assertThrows(IllegalArgumentException.class, () -> GravityConfig.of(0f, 0.5f));
		assertThrows(IllegalArgumentException.class, () -> GravityConfig.of(10f, 1.5f));
		assertThrows(IllegalArgumentException.class, () -> DecayConfig.ofRate(1.2f));
		assertThrows(IllegalArgumentException.class, () -> DecayConfig.NORMAL.withBounds(10f, 0f));
		assertEquals(50f, DecayConfig.NORMAL.withBounds(0f, 50f).project(10f, 1e6f), 0f);
		assertEquals(GravityConfig.BALL.gravity() * 40f, GravityConfig.BALL.scaled(40f).gravity(), 1e-3f);
		assertEquals(SpringConfig.DEFAULT.stiffness(), SpringConfig.DEFAULT.forPixels().stiffness(), 0f);
	}
}
