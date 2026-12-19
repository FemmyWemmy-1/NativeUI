package dev.nativeui.client.render;

import dev.nativeui.client.NativeUIClient;

import java.util.Locale;

/**
 * Per-frame counters for NativeUI drawing, to find out what a screen costs. {@code /nativeui info}
 * prints the last frame; with {@code -Dnativeui.debug.perf=true} a summary is logged every two
 * seconds (frame time, shapes, GUI elements submitted, glyphs, tessellation work).
 * Render thread only.
 */
public final class RenderStats {
	private static final boolean LOG = Boolean.getBoolean("nativeui.debug.perf");
	private static final long LOG_INTERVAL = 2_000_000_000L;

	// current frame
	static int shapes, elements, vertices, glyphs, tessellations;
	static long tessellationNanos;

	// last completed frame
	private static int lastShapes, lastElements, lastVertices, lastGlyphs;

	// logging window
	private static long windowStart, lastFrameStart;
	private static int frames;
	private static double frameMsSum, frameMsMax;
	private static long shapesSum, elementsSum, verticesSum, glyphsSum, tessSum, tessNanosSum;

	private RenderStats() {
	}

	/** Counts glyph quads drawn by the text renderer. */
	public static void glyphs(int n) {
		glyphs += n;
	}

	/** Called at the start of every frame. */
	public static void endFrame() {
		lastShapes = shapes;
		lastElements = elements;
		lastVertices = vertices;
		lastGlyphs = glyphs;
		if (LOG) accumulate();
		shapes = elements = vertices = glyphs = tessellations = 0;
		tessellationNanos = 0;
	}

	private static void accumulate() {
		long now = System.nanoTime();
		if (lastFrameStart != 0) {
			double ms = (now - lastFrameStart) / 1e6;
			frameMsSum += ms;
			frameMsMax = Math.max(frameMsMax, ms);
			frames++;
			shapesSum += shapes;
			elementsSum += elements;
			verticesSum += vertices;
			glyphsSum += glyphs;
			tessSum += tessellations;
			tessNanosSum += tessellationNanos;
		}
		lastFrameStart = now;
		if (windowStart == 0) windowStart = now;
		if (now - windowStart >= LOG_INTERVAL && frames > 0) {
			NativeUIClient.LOGGER.info(String.format(Locale.ROOT,
					"[perf] %.1f fps, frame %.2f ms avg / %.2f ms max | per frame: %d shapes, %d GUI elements, %d vertices, %d glyphs, "
							+ "%.1f tessellations (%.3f ms)",
					frames * 1e9 / (now - windowStart), frameMsSum / frames, frameMsMax, shapesSum / frames, elementsSum / frames,
					verticesSum / frames, glyphsSum / frames, tessSum / (double) frames, tessNanosSum / 1e6 / frames));
			windowStart = now;
			frames = 0;
			frameMsSum = frameMsMax = 0;
			shapesSum = elementsSum = verticesSum = glyphsSum = tessSum = tessNanosSum = 0;
		}
	}

	public static String summary() {
		return String.format(Locale.ROOT, "%d shapes, %d GUI elements, %d vertices, %d glyphs per frame",
				lastShapes, lastElements, lastVertices, lastGlyphs);
	}
}
