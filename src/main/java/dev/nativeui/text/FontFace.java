package dev.nativeui.text;

import dev.nativeui.math.NativeMath;
import dev.nativeui.nativebridge.NativeBridge;

import java.lang.ref.Cleaner;

/**
 * One loaded TrueType / OpenType face (a single weight and style), parsed and rasterised by the
 * native core (stb_truetype behind a structural validator, see {@code native/src/font.cpp}).
 *
 * <p>Fonts from the network are untrusted input: {@link #load} rejects anything whose tables do
 * not hold together before the parser ever sees it, and reads GPOS kerning with its own
 * bounds-checked code. Custom faces need the native library; on the pure-Java
 * fallback {@link #isSupported()} is false and NativeUI draws text with the vanilla font.
 *
 * <p>A face is immutable once loaded and safe to use from any thread. Its native memory is
 * released when it becomes unreachable, or earlier with {@link #close()}.
 */
public final class FontFace implements AutoCloseable {
	/** Largest font file NativeUI accepts (CJK families are the big ones, usually 5-20 MB). */
	public static final int MAX_BYTES = 32 * 1024 * 1024;

	private static final Cleaner CLEANER = Cleaner.create();

	private final String name;
	private final Handle handle;
	private final Cleaner.Cleanable cleanable;
	private final float[] unitMetrics = new float[4];

	private FontFace(String name, long ptr) {
		this.name = name;
		this.handle = new Handle(ptr);
		this.cleanable = CLEANER.register(this, handle);
		NativeBridge.fontVMetrics(ptr, 1f, unitMetrics);
	}

	/** Whether custom fonts can be used on this platform (the native library is loaded). */
	public static boolean isSupported() {
		return NativeMath.isNative();
	}

	/** Cheap structural check: true when {@link #load} would accept these bytes. */
	public static boolean validate(byte[] data) {
		return isSupported() && data != null && data.length >= 12 && data.length <= MAX_BYTES && NativeBridge.fontValidate(data);
	}

	/**
	 * Parses a font file (TTF, or OTF with TrueType or CFF outlines; not WOFF/WOFF2 or collections).
	 *
	 * @param name a label for logs and {@link #toString()}
	 */
	public static FontFace load(String name, byte[] data) throws FontLoadException {
		if (!isSupported()) throw new FontLoadException("custom fonts need the native library, which is not loaded on this platform");
		if (data == null || data.length < 12) throw new FontLoadException(name + ": not a font file");
		if (data.length > MAX_BYTES) throw new FontLoadException(name + ": font file too large (" + data.length + " bytes)");
		String magic = sniff(data);
		if (magic != null) throw new FontLoadException(name + ": " + magic + " is not supported, use a .ttf or .otf file");
		long ptr = NativeBridge.fontLoad(data);
		if (ptr == 0) throw new FontLoadException(name + ": malformed or unsupported font");
		return new FontFace(name, ptr);
	}

	/** Names the container format of non-sfnt data NativeUI recognises, or null for plain sfnt. */
	static String sniff(byte[] d) {
		if (d.length < 4) return "truncated data";
		int tag = ((d[0] & 0xFF) << 24) | ((d[1] & 0xFF) << 16) | ((d[2] & 0xFF) << 8) | (d[3] & 0xFF);
		return switch (tag) {
			case 0x774F4646 -> "WOFF";
			case 0x774F4632 -> "WOFF2";
			case 0x74746366 -> "a font collection (.ttc)";
			case 0x00010000, 0x74727565, 0x4F54544F -> null;
			default -> "unknown data";
		};
	}

	public String name() {
		return name;
	}

	/** Distance from the baseline to the top of the tallest glyphs at {@code pixelHeight}. */
	public float ascent(float pixelHeight) {
		return unitMetrics[0] * pixelHeight;
	}

	/** Distance from the baseline down to the lowest descender (positive). */
	public float descent(float pixelHeight) {
		return -unitMetrics[1] * pixelHeight;
	}

	public float lineGap(float pixelHeight) {
		return unitMetrics[2] * pixelHeight;
	}

	/** Recommended baseline-to-baseline distance. */
	public float lineHeight(float pixelHeight) {
		return (unitMetrics[0] - unitMetrics[1] + unitMetrics[2]) * pixelHeight;
	}

	/** Whether the face has a real glyph for the code point (not the .notdef box). */
	public boolean hasGlyph(int codepoint) {
		return NativeBridge.fontGlyphIndex(handle.ptr(), codepoint) > 0;
	}

	/**
	 * Pen positions for a run of code points, with kerning and {@code tracking} (extra pixels
	 * between glyphs). Kerning comes from the {@code kern} table or GPOS pair adjustments.
	 * {@code out[i]} is where glyph {@code i} starts, {@code out[count]} the run's advance (without
	 * trailing tracking); {@code out} needs {@code count + 1} slots.
	 */
	public void layout(int[] codepoints, int count, float pixelHeight, float tracking, float[] out) {
		NativeBridge.fontLayout(handle.ptr(), codepoints, count, pixelHeight, tracking, out);
	}

	/** Bitmap box of a glyph: {@code out = [width, height, xOffset, yOffset]} relative to the pen on the baseline. */
	public void glyphBox(int codepoint, float pixelHeight, float blur, int[] out) {
		NativeBridge.fontGlyphBox(handle.ptr(), codepoint, pixelHeight, blur, out);
	}

	/**
	 * Rasterises a glyph as white RGBA8 with coverage in alpha into an image at a native address
	 * ({@code imageWidth * imageHeight * 4} bytes, rows packed), with its box's top-left at
	 * ({@code x}, {@code y}). Writes are clipped to the image. {@code blur} is a Gaussian sigma in
	 * pixels (0 = sharp), {@code gamma} reshapes coverage (1 = linear, &lt;1 = bolder).
	 */
	public void rasterize(int codepoint, float pixelHeight, float blur, float gamma, long image, int imageWidth, int imageHeight,
						  int x, int y) {
		NativeBridge.fontRasterize(handle.ptr(), codepoint, pixelHeight, blur, gamma, image, imageWidth, imageHeight, x, y);
	}

	/**
	 * Frees the native face now. Only call this once no thread can still draw with it; otherwise
	 * leave it to the garbage collector.
	 */
	@Override
	public void close() {
		cleanable.clean();
	}

	@Override
	public String toString() {
		return "FontFace[" + name + "]";
	}

	private static final class Handle implements Runnable {
		private volatile long ptr;

		Handle(long ptr) {
			this.ptr = ptr;
		}

		long ptr() {
			long p = ptr;
			if (p == 0) throw new IllegalStateException("font face was closed");
			return p;
		}

		@Override
		public void run() {
			long p = ptr;
			ptr = 0;
			if (p != 0) NativeBridge.fontFree(p);
		}
	}
}
