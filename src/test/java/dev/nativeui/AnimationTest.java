package dev.nativeui;

import dev.nativeui.anim.AnimatedColor;
import dev.nativeui.anim.AnimatedFloat;
import dev.nativeui.anim.AnimationEngine;
import dev.nativeui.anim.Easing;
import dev.nativeui.anim.SpringConfig;
import dev.nativeui.layout.Align;
import dev.nativeui.layout.FlexDirection;
import dev.nativeui.layout.FlexSolver;
import dev.nativeui.layout.Insets;
import dev.nativeui.layout.Justify;
import dev.nativeui.math.NativeMath;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnimationTest {
	private static void run(float seconds) {
		for (int i = 0; i < Math.round(seconds * 60); i++) AnimationEngine.get().tick(1 / 60f);
	}

	@Test
	void springSettlesOnTarget() {
		AnimatedFloat f = AnimatedFloat.spring(0f, SpringConfig.WOBBLY).to(1f);
		run(0.1f);
		assertFalse(f.isSettled());
		float peak = 0f;
		for (int i = 0; i < 180; i++) {
			AnimationEngine.get().tick(1 / 60f);
			peak = Math.max(peak, f.get());
		}
		assertTrue(peak > 1f, "wobbly spring should overshoot");
		assertTrue(f.isSettled());
		assertEquals(1f, f.get(), 0f);
		f.dispose();
	}

	@Test
	void tweenFollowsEasing() {
		AnimatedFloat f = AnimatedFloat.tween(0f, 1000, Easing.LINEAR).to(10f);
		run(0.5f);
		assertEquals(5f, f.get(), 0.2f);
		run(0.6f);
		assertEquals(10f, f.get(), 0f);
		assertTrue(f.isSettled());
	}

	@Test
	void delayHoldsValue() {
		AnimatedFloat f = AnimatedFloat.tween(0f, 100, Easing.LINEAR).to(1f).delay(500);
		run(0.4f);
		assertEquals(0f, f.get(), 0f);
		run(0.3f);
		assertEquals(1f, f.get(), 0f);
	}

	@Test
	void colorCrossFades() {
		AnimatedColor c = AnimatedColor.tween(0xFF000000, 100, Easing.LINEAR).to(0xFFFFFFFF);
		run(0.05f);
		int mid = c.get();
		assertTrue((mid & 0xFF) > 0x20 && (mid & 0xFF) < 0xF0, Integer.toHexString(mid));
		run(0.1f);
		assertEquals(0xFFFFFFFF, c.get());
	}

	@Test
	void flexDistributesSpace() {
		FlexSolver s = new FlexSolver().add(50, 1, 1, 20, 0, 0).add(50, 1, 1, 20, 0, 0);
		s.solve(FlexDirection.ROW, 210, 40, 10, Insets.all(0), Justify.START, Align.CENTER);
		assertEquals(0f, s.x(0), 1e-4f);
		assertEquals(100f, s.width(0), 1e-4f);
		assertEquals(110f, s.x(1), 1e-4f);
		assertEquals(10f, s.y(1), 1e-4f);
	}

	@Test
	void backendReported() {
		assertTrue(NativeMath.describe().length() > 0);
		System.out.println("NativeUI backend: " + NativeMath.describe());
	}
}
