package dev.nativeui.client.text;

import org.jetbrains.annotations.Nullable;

/**
 * How a run of text looks: font, size, colour, letter spacing, drop shadow and glow.
 * Immutable; the {@code with*} methods return copies.
 *
 * <p>{@code size} is the height from the lowest descender to the highest ascender in GUI units
 * (about 1.2x the CSS font-size). {@code 11} matches the vanilla font's cap height.
 *
 * @param font        null means the bundled Inter Regular
 * @param tracking    extra GUI units after each glyph
 * @param shadowColor ARGB, 0 for none; drawn {@code shadowOffset} GUI units down-right
 * @param glowColor   ARGB, 0 for none; a Gaussian-blurred copy of the glyphs behind the text
 * @param glowRadius  glow blur sigma in GUI units
 */
public record TextStyle(@Nullable UIFont font, float size, int color, float tracking, int shadowColor, float shadowOffset,
						int glowColor, float glowRadius) {
	public static final TextStyle DEFAULT = new TextStyle(null, 11f, 0xFFFFFFFF, 0f, 0, 1f, 0, 0f);

	public TextStyle {
		size = Math.max(2f, Math.min(256f, size));
		glowRadius = Math.max(0f, Math.min(16f, glowRadius));
	}

	public static TextStyle of(@Nullable UIFont font, float size, int color) {
		return DEFAULT.withFont(font).withSize(size).withColor(color);
	}

	public TextStyle withFont(@Nullable UIFont f) {
		return new TextStyle(f, size, color, tracking, shadowColor, shadowOffset, glowColor, glowRadius);
	}

	public TextStyle withSize(float s) {
		return new TextStyle(font, s, color, tracking, shadowColor, shadowOffset, glowColor, glowRadius);
	}

	public TextStyle withColor(int c) {
		return new TextStyle(font, size, c, tracking, shadowColor, shadowOffset, glowColor, glowRadius);
	}

	public TextStyle withTracking(float t) {
		return new TextStyle(font, size, color, t, shadowColor, shadowOffset, glowColor, glowRadius);
	}

	public TextStyle withShadow(int argb) {
		return new TextStyle(font, size, color, tracking, argb, shadowOffset, glowColor, glowRadius);
	}

	public TextStyle withShadow(int argb, float offset) {
		return new TextStyle(font, size, color, tracking, argb, offset, glowColor, glowRadius);
	}

	public TextStyle withGlow(int argb, float radius) {
		return new TextStyle(font, size, color, tracking, shadowColor, shadowOffset, argb, radius);
	}

	public TextStyle withoutEffects() {
		return new TextStyle(font, size, color, tracking, 0, shadowOffset, 0, 0f);
	}

	/** The font that actually renders: {@link #font()} or Inter. */
	public UIFont resolvedFont() {
		return font != null ? font : Fonts.inter();
	}
}
