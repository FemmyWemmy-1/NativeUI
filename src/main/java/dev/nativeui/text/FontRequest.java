package dev.nativeui.text;

import java.util.Locale;

/**
 * A font to download: a family ({@code "Space Grotesk"} or its id {@code "space-grotesk"}), a
 * CSS weight (100-900) and style. The nearest available weight is used when the exact one is
 * missing, and upright when there is no italic.
 */
public record FontRequest(String family, int weight, boolean italic, FontProvider provider) {
	public FontRequest {
		if (family == null || family.isBlank()) throw new IllegalArgumentException("font family is empty");
		family = family.strip();
		if (family.length() > 80) throw new IllegalArgumentException("font family name too long");
		weight = Math.max(100, Math.min(900, Math.round(weight / 100f) * 100));
		if (provider == null) provider = FontProvider.FONTSOURCE;
	}

	public static FontRequest of(String family) {
		return new FontRequest(family, 400, false, FontProvider.FONTSOURCE);
	}

	public static FontRequest of(String family, int weight) {
		return new FontRequest(family, weight, false, FontProvider.FONTSOURCE);
	}

	public FontRequest withWeight(int w) {
		return new FontRequest(family, w, italic, provider);
	}

	public FontRequest withItalic(boolean i) {
		return new FontRequest(family, weight, i, provider);
	}

	public FontRequest from(FontProvider p) {
		return new FontRequest(family, weight, italic, p);
	}

	/** Fontsource id: lower case, words joined by '-', only [a-z0-9-]. */
	public String slug() {
		String s = family.toLowerCase(Locale.ROOT).replaceAll("[\\s_]+", "-").replaceAll("[^a-z0-9-]", "");
		s = s.replaceAll("-{2,}", "-").replaceAll("^-|-$", "");
		if (s.isEmpty()) throw new IllegalArgumentException("font family '" + family + "' has no usable characters");
		return s;
	}

	/** Google Fonts family parameter: the display name with spaces as '+'. */
	public String googleFamily() {
		String clean = family.replaceAll("[^A-Za-z0-9 ]", "").strip();
		if (clean.isEmpty()) throw new IllegalArgumentException("font family '" + family + "' has no usable characters");
		// Accept ids too: "space-grotesk" -> "Space Grotesk".
		if (!family.contains(" ") && family.contains("-")) {
			StringBuilder b = new StringBuilder();
			for (String part : family.split("-")) {
				if (part.isEmpty()) continue;
				if (!b.isEmpty()) b.append(' ');
				b.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
			}
			clean = b.toString().replaceAll("[^A-Za-z0-9 ]", "");
		}
		return clean.replace(' ', '+');
	}

	/** Stable file name for the on-disk cache. */
	public String cacheKey() {
		return provider.id() + "/" + slug() + "-" + weight + (italic ? "-italic" : "-normal") + ".ttf";
	}

	@Override
	public String toString() {
		return family + " " + weight + (italic ? " italic" : "") + " (" + provider.id() + ")";
	}
}
