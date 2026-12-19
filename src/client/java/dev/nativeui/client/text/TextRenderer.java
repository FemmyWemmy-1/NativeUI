package dev.nativeui.client.text;

import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.GuiMesh;
import dev.nativeui.client.render.RenderStats;
import dev.nativeui.text.FontFace;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws text with {@link UIFont}s: layout and kerning by the native core, glyphs from the
 * {@link GlyphAtlas}, everything placed in framebuffer pixels so text is rasterised at the real
 * screen resolution instead of being scaled up from GUI units.
 *
 * <p>Where custom fonts are unavailable (pure-Java fallback) the same calls draw with the vanilla
 * font, scaled to the requested size.
 */
public final class TextRenderer {
	private static final GlyphAtlas ATLAS = new GlyphAtlas();
	private static final int VANILLA_REFERENCE_SIZE = 11;
	private static final Map<LayoutKey, Layout> LAYOUTS = new LinkedHashMap<>(256, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<LayoutKey, Layout> e) {
			return size() > 512;
		}
	};

	private TextRenderer() {
	}

	private record LayoutKey(String text, UIFont font, int version, int px, float tracking) {
	}

	/** Positioned code points; {@code x[i]} in pixels from the start, {@code width} the total advance. */
	private record Layout(int[] codepoints, FontFace[] faces, float[] x, float width) {
	}

	/** True when {@code style} renders with its own font (and not the vanilla fallback). */
	public static boolean isCustom(TextStyle style) {
		return style.resolvedFont().primary() != null;
	}

	public static float width(String text, TextStyle style) {
		float gs = guiScale();
		UIFont font = style.resolvedFont();
		if (font.primary() == null) return vanillaFont().width(text) * vanillaScale(style);
		return layout(text, font, pixelSize(style, gs), style.tracking() * gs).width / gs;
	}

	/**
	 * {@code text} unchanged if it fits in {@code maxWidth} (GUI units), otherwise its longest
	 * prefix that fits followed by an ellipsis ("\u2026"; just the ellipsis if nothing else fits).
	 * Uses the caret positions, so it is one layout, not a search over many.
	 */
	public static String ellipsize(String text, float maxWidth, TextStyle style) {
		if (text.isEmpty() || width(text, style) <= maxWidth) return text;
		float room = maxWidth - width("\u2026", style);
		float[] pos = caretPositions(text, style);
		int fit = 0;
		while (fit + 1 < pos.length && pos[fit + 1] <= room) fit++;
		int end = text.offsetByCodePoints(0, fit);
		return text.substring(0, end).stripTrailing() + "\u2026";
	}

	/**
	 * The x offset (GUI units) of every caret position in {@code text}: entry {@code i} is where
	 * code point {@code i} starts, the last entry the end of the text. Uses the real layout, so
	 * kerning and tracking are included.
	 */
	public static float[] caretPositions(String text, TextStyle style) {
		int n = text.codePointCount(0, text.length());
		float[] out = new float[n + 1];
		if (n == 0) return out;
		UIFont font = style.resolvedFont();
		if (font.primary() == null) {
			Font f = vanillaFont();
			float k = vanillaScale(style);
			for (int i = 1, ci = 0; i <= n; i++) {
				ci = text.offsetByCodePoints(ci, 1);
				out[i] = f.width(text.substring(0, ci)) * k;
			}
			return out;
		}
		float gs = guiScale();
		Layout l = layout(text, font, pixelSize(style, gs), style.tracking() * gs);
		for (int i = 0; i < n; i++) out[i] = l.x[i] / gs;
		out[n] = l.width / gs;
		return out;
	}

	/** Baseline-to-baseline distance in GUI units. */
	public static float lineHeight(TextStyle style) {
		float gs = guiScale();
		FontFace face = style.resolvedFont().primary();
		if (face == null) return vanillaFont().lineHeight * vanillaScale(style);
		return face.lineHeight(pixelSize(style, gs)) / gs;
	}

	/** Height of the ascender-to-descender box, what to centre on (GUI units). */
	public static float boxHeight(TextStyle style) {
		float gs = guiScale();
		FontFace face = style.resolvedFont().primary();
		if (face == null) return (vanillaFont().lineHeight - 1) * vanillaScale(style);
		int px = pixelSize(style, gs);
		return (face.ascent(px) + face.descent(px)) / gs;
	}

	/**
	 * Draws {@code text} with its box's top-left at ({@code x}, {@code y}) in GUI units.
	 *
	 * @param alpha extra opacity multiplier (0..1) for every layer
	 */
	public static void draw(GuiGraphics g, String text, float x, float y, TextStyle style, float alpha) {
		if (text.isEmpty() || alpha <= 0.002f) return;
		float gs = guiScale();
		UIFont font = style.resolvedFont();
		FontFace primary = font.primary();
		if (primary == null) {
			drawVanilla(g, text, x, y, style, alpha);
			return;
		}
		int px = pixelSize(style, gs);
		Layout l = layout(text, font, px, style.tracking() * gs);
		int baseline = Math.round(primary.ascent(px));

		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		pose.translate(x, y);
		pose.scale(1f / gs, 1f / gs);
		// Every pass of this text goes into one GUI element (per atlas page), not one per glyph.
		GuiMesh.Quads run = null;
		GlyphAtlas.Page[] runPage = new GlyphAtlas.Page[1];
		if (Colors.alpha(style.glowColor()) > 0 && style.glowRadius() > 0f) {
			run = drawGlyphs(g, run, runPage, l, px, style.glowRadius() * gs, 0, baseline, Colors.mulAlpha(style.glowColor(), alpha));
		}
		if (Colors.alpha(style.shadowColor()) > 0) {
			int off = Math.max(1, Math.round(style.shadowOffset() * gs));
			run = drawGlyphs(g, run, runPage, l, px, 0f, off, baseline + off, Colors.mulAlpha(style.shadowColor(), alpha));
		}
		run = drawGlyphs(g, run, runPage, l, px, 0f, 0, baseline, Colors.mulAlpha(style.color(), alpha));
		if (run != null) GuiMesh.submit(g, run.seal());
		pose.popMatrix();
		ATLAS.flush();
	}

	/** Greedy word wrap to {@code maxWidth} GUI units; words longer than a line are split by character. */
	public static List<String> wrap(String text, float maxWidth, TextStyle style) {
		List<String> lines = new ArrayList<>();
		for (String paragraph : text.split("\n", -1)) {
			StringBuilder line = new StringBuilder();
			for (String word : paragraph.split(" ")) {
				String candidate = line.isEmpty() ? word : line + " " + word;
				if (width(candidate, style) <= maxWidth) {
					line.setLength(0);
					line.append(candidate);
					continue;
				}
				if (!line.isEmpty()) {
					lines.add(line.toString());
					line.setLength(0);
				}
				// Hard-break a word that does not fit on its own.
				int start = 0;
				while (start < word.length() && width(word.substring(start), style) > maxWidth) {
					int end = start + 1;
					while (end < word.length() && width(word.substring(start, end + 1), style) <= maxWidth) end++;
					lines.add(word.substring(start, end));
					start = end;
				}
				line.append(word, start, word.length());
			}
			lines.add(line.toString());
		}
		return lines;
	}

	/**
	 * Adds one pass (glow, shadow or fill) of a text to {@code run}, starting a new element when a
	 * glyph lives on another atlas page, so the passes keep their order.
	 */
	private static GuiMesh.Quads drawGlyphs(GuiGraphics g, GuiMesh.Quads run, GlyphAtlas.Page[] runPage, Layout l, int px, float blur,
											 int dx, int baseline, int color) {
		if (Colors.alpha(color) < 2) return run;
		float inv = 1f / GlyphAtlas.SIZE;
		for (int i = 0; i < l.codepoints.length; i++) {
			int cp = l.codepoints[i];
			if (cp == ' ' || cp == '\t' || cp == '\n') continue;
			GlyphAtlas.Glyph gl = ATLAS.get(l.faces[i], cp, px, blur);
			if (gl.isEmpty()) continue;
			if (run == null || runPage[0] != gl.page()) {
				if (run != null) GuiMesh.submit(g, run.seal());
				run = new GuiMesh.Quads(new Matrix3x2f(g.pose()), GuiMesh.scissor(g), gl.page().textureSetup());
				runPage[0] = gl.page();
			}
			float gx = Math.round(l.x[i]) + gl.xOff() + dx;
			float gy = baseline + gl.yOff();
			run.add(gx, gy, gx + gl.w(), gy + gl.h(), gl.u() * inv, gl.v() * inv, (gl.u() + gl.w()) * inv, (gl.v() + gl.h()) * inv, color);
			RenderStats.glyphs(1);
		}
		return run;
	}

	private static Layout layout(String text, UIFont font, int px, float tracking) {
		LayoutKey key = new LayoutKey(text, font, font.version(), px, tracking);
		Layout l = LAYOUTS.get(key);
		if (l != null) return l;
		int[] cps = text.codePoints().toArray();
		int n = cps.length;
		FontFace[] faces = new FontFace[n];
		for (int i = 0; i < n; i++) faces[i] = font.faceFor(cps[i]);
		float[] x = new float[n];
		float pen = 0f;
		// Lay out each run of glyphs that share a face in one native call (kerning stays within a run).
		int start = 0;
		float[] out = new float[n + 1];
		int[] run = new int[n];
		while (start < n) {
			int end = start + 1;
			while (end < n && faces[end] == faces[start]) end++;
			int count = end - start;
			System.arraycopy(cps, start, run, 0, count);
			faces[start].layout(run, count, px, tracking, out);
			for (int i = 0; i < count; i++) x[start + i] = pen + out[i];
			// out[count] excludes the trailing tracking; add it back between runs.
			pen += out[count] + (end < n ? tracking : 0f);
			start = end;
		}
		l = new Layout(cps, faces, x, Math.max(0f, pen));
		LAYOUTS.put(key, l);
		return l;
	}

	private static void drawVanilla(GuiGraphics g, String text, float x, float y, TextStyle style, float alpha) {
		float k = vanillaScale(style);
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		pose.translate(x, y);
		pose.scale(k, k);
		int shadow = Colors.alpha(style.shadowColor()) > 0 ? 1 : 0;
		g.drawString(vanillaFont(), text, 0, 0, Colors.mulAlpha(style.color(), alpha), shadow != 0);
		pose.popMatrix();
	}

	static int pixelSize(TextStyle style, float guiScale) {
		return Math.max(2, Math.round(style.size() * guiScale));
	}

	private static float vanillaScale(TextStyle style) {
		return style.size() / VANILLA_REFERENCE_SIZE;
	}

	private static float guiScale() {
		return Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
	}

	private static Font vanillaFont() {
		return Minecraft.getInstance().font;
	}

	/** Called once per frame by NativeUI. */
	public static void endFrame() {
		ATLAS.endFrame();
	}

	/** Drops every cached glyph and layout. */
	public static void invalidate() {
		ATLAS.invalidate();
		LAYOUTS.clear();
	}

	public static String stats() {
		return ATLAS.stats() + ", " + LAYOUTS.size() + " cached layouts";
	}
}
