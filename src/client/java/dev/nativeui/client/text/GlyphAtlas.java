package dev.nativeui.client.text;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import dev.nativeui.text.FontFace;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Glyph bitmaps rasterised by the native core, packed into 1024x1024 RGBA pages (white, coverage
 * in alpha) with shelf packing. Native code writes straight into each page's {@link NativeImage}
 * memory; only the touched rows are re-uploaded. Render thread only.
 *
 * <p>When every page is full the atlas starts over at the next frame boundary, so glyphs already
 * submitted for the current frame stay valid until they are drawn.
 */
final class GlyphAtlas {
	static final int SIZE = 1024;
	private static final int MAX_PAGES = 6;
	private static final int PAD = 1;

	/** A packed glyph: texture region plus its offset from the pen position on the baseline (pixels). */
	record Glyph(Page page, int u, int v, int w, int h, int xOff, int yOff) {
		static final Glyph EMPTY = new Glyph(null, 0, 0, 0, 0, 0, 0);

		boolean isEmpty() {
			return page == null;
		}
	}

	private record Key(FontFace face, int codepoint, int pixelSize, int blurTenths) {
	}

	private final Map<Key, Glyph> glyphs = new HashMap<>();
	private final List<Page> pages = new ArrayList<>();
	private final int[] box = new int[4];
	private boolean full;
	private long generation;

	Glyph get(FontFace face, int codepoint, int pixelSize, float blur) {
		int blurTenths = Math.round(Math.max(0f, Math.min(32f, blur)) * 10f);
		Key key = new Key(face, codepoint, pixelSize, blurTenths);
		Glyph g = glyphs.get(key);
		if (g != null) return g;
		g = rasterize(face, codepoint, pixelSize, blurTenths / 10f);
		if (g != null) glyphs.put(key, g);
		return g == null ? Glyph.EMPTY : g;
	}

	private Glyph rasterize(FontFace face, int codepoint, int pixelSize, float blur) {
		face.glyphBox(codepoint, pixelSize, blur, box);
		int w = box[0], h = box[1];
		if (w <= 0 || h <= 0) return Glyph.EMPTY;
		if (w + 2 * PAD > SIZE || h + 2 * PAD > SIZE) return Glyph.EMPTY;
		for (Page p : pages) {
			Glyph g = p.place(face, codepoint, pixelSize, blur, w, h, box[2], box[3]);
			if (g != null) return g;
		}
		if (pages.size() >= MAX_PAGES) {
			full = true;
			return null;  // not cached: retried after the reset
		}
		Page p = new Page(pages.size());
		pages.add(p);
		return p.place(face, codepoint, pixelSize, blur, w, h, box[2], box[3]);
	}

	/** Uploads rows touched since the last call. */
	void flush() {
		for (Page p : pages) p.flush();
	}

	/** Called between frames: starts over if the atlas overflowed. */
	void endFrame() {
		if (!full) return;
		full = false;
		glyphs.clear();
		for (Page p : pages) p.clear();
		generation++;
	}

	/** Drops every glyph (e.g. after a font was replaced). */
	void invalidate() {
		full = true;
	}

	String stats() {
		return glyphs.size() + " glyphs in " + pages.size() + " atlas page(s), reset " + generation + "x";
	}

	static final class Page {
		final Identifier id;
		private final Texture texture;
		private final NativeImage image;
		private int shelfY, shelfH, cursorX;
		private int dirtyMinY = Integer.MAX_VALUE, dirtyMaxY = -1;

		Page(int index) {
			id = Identifier.fromNamespaceAndPath("nativeui", "font_atlas/" + index);
			image = new NativeImage(SIZE, SIZE, false);
			image.fillRect(0, 0, SIZE, SIZE, 0x00FFFFFF);  // white, transparent: linear filtering never pulls in black
			texture = new Texture(id, image);
			Minecraft.getInstance().getTextureManager().register(id, texture);
		}

		Glyph place(FontFace face, int codepoint, int pixelSize, float blur, int w, int h, int xOff, int yOff) {
			int cw = w + 2 * PAD, ch = h + 2 * PAD;
			if (cursorX + cw > SIZE) {  // next shelf
				shelfY += shelfH;
				shelfH = 0;
				cursorX = 0;
			}
			if (shelfY + ch > SIZE) return null;
			int x = cursorX + PAD, y = shelfY + PAD;
			face.rasterize(codepoint, pixelSize, blur, pixelSize < 24 ? 0.85f : 0.95f, image.getPointer(), SIZE, SIZE, x, y);
			cursorX += cw;
			shelfH = Math.max(shelfH, ch);
			dirtyMinY = Math.min(dirtyMinY, y);
			dirtyMaxY = Math.max(dirtyMaxY, y + h);
			return new Glyph(this, x, y, w, h, xOff, yOff);
		}

		/** The page texture, for GUI elements that draw glyphs from it. */
		TextureSetup textureSetup() {
			return TextureSetup.singleTexture(texture.getTextureView(), texture.getSampler());
		}

		void flush() {
			if (dirtyMaxY < 0) return;
			int y0 = dirtyMinY, rows = dirtyMaxY - dirtyMinY;
			RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture.getTexture(), image, 0, 0, 0, y0, SIZE, rows, 0, y0);
			dirtyMinY = Integer.MAX_VALUE;
			dirtyMaxY = -1;
		}

		void clear() {
			image.fillRect(0, 0, SIZE, SIZE, 0x00FFFFFF);
			shelfY = shelfH = cursorX = 0;
			dirtyMinY = 0;
			dirtyMaxY = SIZE;
		}
	}

	/** The page texture, sampled with linear filtering so scaled or animated text stays smooth. */
	private static final class Texture extends DynamicTexture {
		Texture(Identifier id, NativeImage image) {
			super(id::toString, image);
			this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
		}
	}
}
