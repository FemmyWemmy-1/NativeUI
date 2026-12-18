package dev.nativeui.text;

import dev.nativeui.nativebridge.NativeLoader;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Font loading, metrics, layout and rasterisation through the native core, and rejection of bad input. */
class FontFaceTest {
	static byte[] inter;
	static FontFace face;

	@BeforeAll
	static void load() throws IOException {
		assumeTrue(NativeLoader.load(), () -> "native library unavailable: " + NativeLoader.failure());
		try (InputStream in = FontFaceTest.class.getResourceAsStream("/assets/nativeui/fonts/inter-400.ttf")) {
			inter = in.readAllBytes();
		}
		face = FontFace.load("Inter", inter);
	}

	@AfterAll
	static void close() {
		if (face != null) face.close();
	}

	@Test
	void metrics() {
		float px = 40f;
		assertTrue(face.ascent(px) > 0 && face.descent(px) > 0);
		// Pixel height is the ascender-to-descender box.
		assertEquals(px, face.ascent(px) + face.descent(px), 0.01f);
		assertEquals(face.ascent(px) + face.descent(px) + face.lineGap(px), face.lineHeight(px), 1e-4f);
		assertTrue(face.hasGlyph('A'));
		assertTrue(face.hasGlyph(0x00E9));  // é, in the Latin subset
		assertFalse(face.hasGlyph(0x4E00));  // CJK, not in it
	}

	@Test
	void layoutKerningAndTracking() {
		assertTrue(advance("AV", 0f) < advance("A", 0f) + advance("V", 0f) - 1f, "GPOS kerning applies to AV");
		assertEquals(advance("oo", 0f), 2 * advance("o", 0f), 1e-3f);
		// Tracking goes between glyphs, not after the last one.
		assertEquals(advance("abc", 0f) + 2 * 3f, advance("abc", 3f), 1e-3f);
		float[] out = new float[4];
		face.layout(new int[]{'a', 'b', 'c'}, 3, 32f, 0f, out);
		assertEquals(0f, out[0]);
		assertTrue(out[0] < out[1] && out[1] < out[2] && out[2] < out[3]);
	}

	private static float advance(String s, float tracking) {
		int[] cps = s.codePoints().toArray();
		float[] out = new float[cps.length + 1];
		face.layout(cps, cps.length, 32f, tracking, out);
		return out[cps.length];
	}

	@Test
	void glyphBoxes() {
		int[] box = new int[4];
		face.glyphBox('A', 32f, 0f, box);
		assertTrue(box[0] > 10 && box[1] > 15, Arrays.toString(box));
		assertTrue(box[3] < 0, "glyph sits above the baseline");
		int[] blurred = new int[4];
		face.glyphBox('A', 32f, 2f, blurred);
		int pad = (int) Math.ceil(2f * 3f) + 1;
		assertArrayEquals(new int[]{box[0] + 2 * pad, box[1] + 2 * pad, box[2] - pad, box[3] - pad}, blurred);
		face.glyphBox(' ', 32f, 0f, box);
		assertArrayEquals(new int[]{0, 0, 0, 0}, box);
		face.glyphBox('A', -5f, 0f, box);  // nonsense sizes give an empty box, not a crash
		assertArrayEquals(new int[]{0, 0, 0, 0}, box);
	}

	@Test
	void rasterizeWritesWhiteCoverageInsideTheBoxOnly() throws Exception {
		Unsafe u = unsafe();
		int w = 64, h = 64;
		long mem = u.allocateMemory(w * h * 4L);
		try {
			u.setMemory(mem, w * h * 4L, (byte) 0x11);
			int[] box = new int[4];
			face.glyphBox('g', 30f, 0f, box);
			face.rasterize('g', 30f, 0f, 1f, mem, w, h, 5, 7);
			long alphaSum = 0;
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					long p = mem + ((long) y * w + x) * 4;
					boolean inside = x >= 5 && x < 5 + box[0] && y >= 7 && y < 7 + box[1];
					if (inside) {
						assertEquals((byte) 0xFF, u.getByte(p));
						assertEquals((byte) 0xFF, u.getByte(p + 2));
						alphaSum += u.getByte(p + 3) & 0xFF;
					} else {
						assertEquals(0x11111111, u.getInt(p), "pixel outside the glyph box was touched at " + x + "," + y);
					}
				}
			}
			assertTrue(alphaSum > 255 * 20, "glyph has ink");
			// Partly outside the image: clipped, never written out of bounds.
			face.rasterize('W', 60f, 4f, 1f, mem, w, h, -20, 40);
		} finally {
			u.freeMemory(mem);
		}
	}

	@Test
	void rejectsBadInput() {
		assertFalse(FontFace.validate(new byte[0]));
		assertFalse(FontFace.validate(Arrays.copyOf(inter, 1000)));
		assertThrows(FontLoadException.class, () -> FontFace.load("short", Arrays.copyOf(inter, 1000)));
		byte[] woff = inter.clone();
		woff[0] = 'w'; woff[1] = 'O'; woff[2] = 'F'; woff[3] = '2';
		assertEquals("WOFF2", FontFace.sniff(woff));
		assertThrows(FontLoadException.class, () -> FontFace.load("woff", woff));
		assertNull(FontFace.sniff(inter));
		byte[] random = new byte[4096];
		new Random(1).nextBytes(random);
		random[0] = 0; random[1] = 1; random[2] = 0; random[3] = 0;
		assertFalse(FontFace.validate(random));
		// A table directory entry pointing past the end of the file.
		byte[] bad = inter.clone();
		bad[12 + 8] = 0x7F;
		assertFalse(FontFace.validate(bad));
	}

	@Test
	void survivesDamagedFonts() {
		Random rnd = new Random(42);
		int loaded = 0;
		int[] cps = "The quick brown fox AVAWAY 0123 éè".codePoints().toArray();
		float[] out = new float[cps.length + 1];
		int[] box = new int[4];
		for (int i = 0; i < 300; i++) {
			byte[] d = inter.clone();
			for (int k = 1 + rnd.nextInt(12); k > 0; k--) d[rnd.nextInt(d.length)] = (byte) rnd.nextInt(256);
			FontFace f;
			try {
				f = FontFace.load("fuzz", d);
			} catch (FontLoadException e) {
				continue;
			}
			loaded++;
			f.layout(cps, cps.length, 24f, 0f, out);
			for (int cp : cps) f.glyphBox(cp, 24f, 1f, box);
			f.close();
		}
		assertTrue(loaded > 0, "some lightly damaged fonts still load");
	}

	private static Unsafe unsafe() throws ReflectiveOperationException {
		Field f = Unsafe.class.getDeclaredField("theUnsafe");
		f.setAccessible(true);
		return (Unsafe) f.get(null);
	}
}
