package dev.nativeui.text;

import java.util.Locale;

/**
 * Where {@link FontDownloader} fetches fonts that are not bundled with the game.
 *
 * <ul>
 *   <li>{@link #FONTSOURCE}, the default: about 2,400 open-source families (all of Google Fonts
 *   plus independent ones) behind a keyless JSON API, each with its licence in the metadata,
 *   served as plain {@code .ttf} per weight, style and subset from the jsDelivr CDN.</li>
 *   <li>{@link #GOOGLE_FONTS}: the Google Fonts CSS API, which hands out {@code .ttf} files on
 *   {@code fonts.gstatic.com} when asked without a browser user agent. Its family list API needs a
 *   key, so searching goes through Fontsource either way.</li>
 * </ul>
 *
 * <p>Services that only serve WOFF2 (Bunny Fonts, Adobe Fonts kits) cannot be used: the
 * rasteriser reads raw TrueType/OpenType.
 */
public enum FontProvider {
	FONTSOURCE("fontsource"),
	GOOGLE_FONTS("google");

	private final String id;

	FontProvider(String id) {
		this.id = id;
	}

	public String id() {
		return id;
	}

	public static FontProvider byId(String id) {
		String k = id.toLowerCase(Locale.ROOT);
		for (FontProvider p : values()) {
			if (p.id.equals(k) || p.name().toLowerCase(Locale.ROOT).equals(k)) return p;
		}
		throw new IllegalArgumentException("unknown font provider '" + id + "' (use fontsource or google)");
	}
}
