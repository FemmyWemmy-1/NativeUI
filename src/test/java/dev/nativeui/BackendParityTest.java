package dev.nativeui;

import dev.nativeui.anim.Easing;
import dev.nativeui.math.ColorSpace;
import dev.nativeui.math.JavaMathBackend;
import dev.nativeui.math.MathBackend;
import dev.nativeui.math.NativeMathBackend;
import dev.nativeui.math.QuadBuffer;
import dev.nativeui.nativebridge.NativeLoader;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The C++ core and the Java fallback must agree, so the UI looks identical on every platform. */
class BackendParityTest {
	static MathBackend nat;
	static MathBackend java;

	@BeforeAll
	static void load() {
		assumeTrue(NativeLoader.load(), () -> "native library unavailable: " + NativeLoader.failure());
		nat = new NativeMathBackend();
		java = new JavaMathBackend();
	}

	@Test
	void easing() {
		for (Easing e : Easing.values()) {
			for (int i = 0; i <= 200; i++) {
				double t = i / 200.0;
				assertEquals(java.ease(e.id(), t), nat.ease(e.id(), t), 1e-9, e + " @ " + t);
			}
		}
		float[] in = new float[64], a = new float[64], b = new float[64];
		for (int i = 0; i < in.length; i++) in[i] = i / 63f;
		nat.easeBatch(Easing.OUT_BACK.id(), in, a, in.length);
		java.easeBatch(Easing.OUT_BACK.id(), in, b, in.length);
		for (int i = 0; i < in.length; i++) assertEquals(b[i], a[i], 1e-6f);
	}

	@Test
	void colors() {
		Random r = new Random(7);
		for (int i = 0; i < 2000; i++) {
			int c1 = r.nextInt(), c2 = r.nextInt();
			float t = r.nextFloat();
			for (ColorSpace s : ColorSpace.values()) {
				assertColorClose(java.lerpColor(c1, c2, t, s.id()), nat.lerpColor(c1, c2, t, s.id()));
			}
			assertColorClose(java.adjustColor(c1, 0.1f, 1.2f, 0.5f), nat.adjustColor(c1, 0.1f, 1.2f, 0.5f));
		}
		int[] colors = {0xFFFF0000, 0xFF00FF00, 0xFF0000FF};
		float[] stops = {0f, 0.3f, 1f};
		int[] ga = new int[50], gb = new int[50];
		nat.gradient(colors, stops, 3, ga, 50, ColorSpace.OKLAB.id());
		java.gradient(colors, stops, 3, gb, 50, ColorSpace.OKLAB.id());
		for (int i = 0; i < 50; i++) assertColorClose(gb[i], ga[i]);
	}

	private static void assertColorClose(int expected, int actual) {
		for (int shift = 0; shift < 32; shift += 8) {
			int e = (expected >>> shift) & 0xFF, a = (actual >>> shift) & 0xFF;
			assertTrue(Math.abs(e - a) <= 1, () -> String.format("%08x vs %08x", expected, actual));
		}
	}

	@Test
	void geometry() {
		Random r = new Random(42);
		for (int i = 0; i < 60; i++) {
			float x = r.nextFloat() * 50, y = r.nextFloat() * 50, w = 10 + r.nextFloat() * 300, h = 10 + r.nextFloat() * 200;
			float rad = r.nextFloat() * 40;
			float[] rect = {x, y, w, h, rad, rad * 0.5f, rad, 0, 1f};
			compare(nat::roundedRect, java::roundedRect, rect);
			compare(nat::roundedRing, java::roundedRing, new float[]{x, y, w, h, rad, rad, rad, rad, 1 + r.nextFloat() * 4, 1f});
			compare(nat::arc, java::arc, new float[]{x + 60, y + 60, 10 + r.nextFloat() * 40, 2 + r.nextFloat() * 6,
					r.nextFloat() * 360, (r.nextFloat() - 0.3f) * 400, 1f});
			compare(nat::shadow, java::shadow, new float[]{x + 30, y + 30, w, h, rad, rad, rad, rad, r.nextFloat() * 30,
					r.nextFloat() * 4, 0.6f, r.nextBoolean() ? 1f : 0f});
			float[] line = new float[2 + 2 * (1 + r.nextInt(6))];
			line[0] = 0.5f + r.nextFloat() * 6;
			line[1] = 1f;
			for (int k = 2; k < line.length; k++) line[k] = 20 + r.nextFloat() * 300;
			compare(nat::polyline, java::polyline, line);
			float px = r.nextFloat() * 400, py = r.nextFloat() * 300;
			float[] sdRect = {x, y, w, h, rad, rad, 0, rad * 2};
			assertEquals(java.signedDistance(px, py, sdRect), nat.signedDistance(px, py, sdRect), 1e-3f);
		}
	}

	/** Paints both quad sets into a coverage grid and compares pixel by pixel. */
	private static void compare(QuadBuffer.Producer a, QuadBuffer.Producer b, float[] params) {
		QuadBuffer qa = new QuadBuffer(4).fill(a, params);
		QuadBuffer qb = new QuadBuffer(4).fill(b, params);
		float[] ga = paint(qa), gb = paint(qb);
		for (int i = 0; i < ga.length; i++) {
			assertEquals(gb[i], ga[i], 0.02f, "pixel " + (i % 512) + "," + (i / 512));
		}
	}

	private static float[] paint(QuadBuffer q) {
		float[] grid = new float[512 * 512];
		for (int i = 0; i < q.count; i++) {
			for (int y = (int) q.y0(i); y < (int) q.y1(i); y++) {
				for (int x = (int) q.x0(i); x < (int) q.x1(i); x++) {
					if (x >= 0 && y >= 0 && x < 512 && y < 512) grid[y * 512 + x] += q.alpha(i);
				}
			}
		}
		return grid;
	}

	@Test
	void layout() {
		Random r = new Random(3);
		for (int i = 0; i < 200; i++) {
			int n = 1 + r.nextInt(6);
			float[] c = {r.nextInt(2), 100 + r.nextFloat() * 300, 20 + r.nextFloat() * 100, r.nextFloat() * 10,
					r.nextFloat() * 8, r.nextFloat() * 8, r.nextFloat() * 8, r.nextFloat() * 8, r.nextInt(6), r.nextInt(4)};
			float[] items = new float[n * 6];
			for (int k = 0; k < n; k++) {
				items[k * 6] = r.nextFloat() * 120;
				items[k * 6 + 1] = r.nextInt(3);
				items[k * 6 + 2] = r.nextFloat();
				items[k * 6 + 3] = r.nextFloat() * 60;
				items[k * 6 + 4] = r.nextFloat() * 20;
				items[k * 6 + 5] = r.nextBoolean() ? 0 : 40 + r.nextFloat() * 80;
			}
			float[] oa = new float[n * 4], ob = new float[n * 4];
			nat.flexLayout(c, items, n, oa);
			java.flexLayout(c, items, n, ob);
			for (int k = 0; k < oa.length; k++) assertEquals(ob[k], oa[k], 1e-3f);
		}
	}

	@Test
	void animation() {
		float[] a = new float[16 * 3], b = new float[16 * 3];
		for (float[] s : new float[][]{a, b}) {
			// spring, tween, delayed tween
			s[0] = 2; s[1] = 0; s[3] = 100; s[9] = 300; s[10] = 15; s[11] = 1; s[12] = 0.01f;
			s[16] = 1; s[17] = 0; s[19] = 1; s[20] = 0; s[22] = 0.5f; s[24] = Easing.OUT_ELASTIC.id();
			s[32] = 1; s[35] = 10; s[36] = 0; s[38] = 0.2f; s[39] = 0.1f; s[40] = Easing.IN_OUT_CUBIC.id();
		}
		for (int i = 0; i < 120; i++) {
			nat.tickAnimations(a, 3, 1 / 60f);
			java.tickAnimations(b, 3, 1 / 60f);
			for (int k = 0; k < a.length; k++) assertEquals(b[k], a[k], 1e-3f, "field " + k + " frame " + i);
		}
		assertEquals(100f, a[1], 1e-3f);
		assertEquals(1f, a[17], 1e-6f);
		assertEquals(10f, a[33], 1e-6f);
	}

	@Test
	void physics() {
		// bezier tween, unbounded decay, bounded decay (rubber band), gravity, gravity with an upward toss
		float[] a = new float[16 * 5], b = new float[16 * 5];
		for (float[] s : new float[][]{a, b}) {
			int o = 0;
			s[o] = 1; s[o + 1] = 0; s[o + 3] = 5; s[o + 4] = 0; s[o + 6] = 0.6f; s[o + 8] = -1;
			s[o + 9] = 0.34f; s[o + 10] = 1.56f; s[o + 11] = 0.64f; s[o + 12] = 1f;
			o = 16;
			s[o] = 3; s[o + 1] = 10; s[o + 2] = 400; s[o + 6] = 0.325f; s[o + 9] = 260; s[o + 10] = 30; s[o + 11] = 1; s[o + 12] = 0.01f;
			s[o + 14] = Float.NEGATIVE_INFINITY; s[o + 15] = Float.POSITIVE_INFINITY;
			o = 32;
			s[o] = 3; s[o + 1] = 50; s[o + 2] = 900; s[o + 6] = 0.5f; s[o + 9] = 260; s[o + 10] = 30; s[o + 11] = 1; s[o + 12] = 0.01f;
			s[o + 13] = 2; s[o + 14] = 0; s[o + 15] = 100;
			o = 48;
			s[o] = 4; s[o + 1] = 0; s[o + 3] = 1; s[o + 4] = 0; s[o + 9] = 12; s[o + 10] = 0.6f; s[o + 12] = 0.001f;
			o = 64;
			s[o] = 4; s[o + 1] = 0; s[o + 2] = -3; s[o + 3] = 0; s[o + 4] = 0; s[o + 9] = 9; s[o + 10] = 0.4f; s[o + 12] = 0.001f;
		}
		for (int i = 0; i < 240; i++) {
			float dt = (i % 7 == 0) ? 0.1f : 1 / 60f;  // include long frames
			nat.tickAnimations(a, 5, dt);
			java.tickAnimations(b, 5, dt);
			for (int k = 0; k < a.length; k++) assertEquals(b[k], a[k], 2e-3f, "field " + k + " frame " + i);
		}
		assertEquals(5f, a[1], 1e-6f);
		assertEquals(10f + 400f * 0.325f, a[17], 0.05f);   // decay rests at x0 + v0 * tau
		assertEquals(100f, a[33], 0.05f);                   // rubber-banded back to the bound
		assertEquals(1f, a[49], 0f);                        // gravity rests on the target
		assertEquals(0f, a[65], 0f);
	}

	@Test
	void splines() {
		Random r = new Random(5);
		for (int kind = 0; kind < 4; kind++) {
			for (int round = 0; round < 20; round++) {
				int n = 1 + r.nextInt(8);
				float[] t = new float[n], v = new float[n], ease = new float[4 * Math.max(0, n - 1)];
				float time = r.nextFloat() * 50;
				for (int i = 0; i < n; i++) {
					t[i] = time;
					time += (i == 2 && round % 5 == 0) ? 0f : 1 + r.nextFloat() * 100;  // a zero-length segment now and then
					v[i] = (r.nextFloat() - 0.5f) * 200;
				}
				for (int i = 0; i < ease.length; i += 4) {
					ease[i] = r.nextFloat(); ease[i + 1] = r.nextFloat() * 2 - 0.5f; ease[i + 2] = r.nextFloat(); ease[i + 3] = r.nextFloat();
				}
				float[] q = new float[200];
				for (int i = 0; i < q.length; i++) q[i] = -20 + r.nextFloat() * (time + 40);
				float[] oa = new float[q.length], ob = new float[q.length];
				float[] e = round % 2 == 0 ? null : ease;
				nat.sampleKeyframes(kind, t, v, n, e, q, oa, q.length);
				java.sampleKeyframes(kind, t, v, n, e, q, ob, q.length);
				for (int i = 0; i < q.length; i++) assertEquals(ob[i], oa[i], 1e-3f, "kind " + kind + " query " + q[i]);
			}
		}
		for (int kind = 0; kind < 3; kind++) {
			for (int round = 0; round < 20; round++) {
				int n = kind == 2 ? 1 + 3 * (1 + r.nextInt(4)) : 1 + r.nextInt(9);
				float[] pts = new float[2 * n];
				for (int i = 0; i < pts.length; i++) pts[i] = r.nextFloat() * 300;
				if (n > 2 && round % 4 == 0) { pts[2] = pts[0]; pts[3] = pts[1]; }  // coincident points
				boolean closed = round % 3 == 0;
				int per = 1 + r.nextInt(20);
				float[] oa = new float[3 * 2000], ob = new float[3 * 2000];
				int ca = nat.flattenPath(kind, pts, n, closed, per, oa);
				int cb = java.flattenPath(kind, pts, n, closed, per, ob);
				assertEquals(cb, ca);
				for (int i = 0; i < 3 * Math.min(ca, 2000); i++) assertEquals(ob[i], oa[i], 2e-3f, "path kind " + kind + " index " + i);
			}
		}
	}

	@Test
	void blur() {
		Random rnd = new Random(7);
		int w = 37, h = 23;
		for (float sigma : new float[]{0.2f, 0.8f, 2.5f, 6f, 20f}) {
			int[] img = new int[w * h];
			for (int i = 0; i < img.length; i++) {
				// Mix of opaque, translucent and fully transparent pixels.
				int a = rnd.nextInt(4) == 0 ? 0 : rnd.nextInt(256);
				img[i] = (a << 24) | (rnd.nextInt(1 << 24));
			}
			int[] a = img.clone(), b = img.clone();
			nat.blurImage(a, w, h, sigma);
			java.blurImage(b, w, h, sigma);
			for (int i = 0; i < img.length; i++) {
				for (int shift = 0; shift < 32; shift += 8) {
					int ca = (a[i] >>> shift) & 0xFF, cb = (b[i] >>> shift) & 0xFF;
					assertTrue(Math.abs(ca - cb) <= 1, "sigma " + sigma + " pixel " + i + ": " + Integer.toHexString(a[i]) + " vs " + Integer.toHexString(b[i]));
				}
			}
		}
		// A blurred opaque image stays opaque and keeps its average colour.
		int[] flat = new int[w * h];
		Arrays.fill(flat, 0xFF336699);
		nat.blurImage(flat, w, h, 4f);
		for (int c : flat) assertEquals(0xFF336699, c);
	}
}
