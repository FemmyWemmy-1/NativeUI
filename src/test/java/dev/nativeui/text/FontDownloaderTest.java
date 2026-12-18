package dev.nativeui.text;

import dev.nativeui.nativebridge.NativeLoader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Request normalisation, provider response parsing and the download allow-list (no network unless opted in). */
class FontDownloaderTest {
	private static final String FONTSOURCE_META = """
			{"id":"demo","family":"Demo Sans","subsets":["cyrillic","latin"],"weights":[400,700],"styles":["normal"],
			 "defSubset":"latin","license":"OFL-1.1",
			 "variants":{
			  "400":{"normal":{
			    "cyrillic":{"url":{"woff2":"https://cdn.jsdelivr.net/fontsource/fonts/demo@1.0/cyrillic-400-normal.woff2","ttf":"https://cdn.jsdelivr.net/fontsource/fonts/demo@1.0/cyrillic-400-normal.ttf"}},
			    "latin":{"url":{"woff2":"https://cdn.jsdelivr.net/fontsource/fonts/demo@1.0/latin-400-normal.woff2","ttf":"https://cdn.jsdelivr.net/fontsource/fonts/demo@1.0/latin-400-normal.ttf"}}}},
			  "700":{"normal":{
			    "latin":{"url":{"ttf":"https://cdn.jsdelivr.net/fontsource/fonts/demo@1.0/latin-700-normal.ttf"}}}}}}
			""";

	@Test
	void requestNormalisation() {
		FontRequest r = FontRequest.of("Space Grotesk", 450);
		assertEquals("space-grotesk", r.slug());
		assertEquals(500, r.weight());
		assertEquals(900, FontRequest.of("x", 1200).weight());
		assertEquals(100, FontRequest.of("x", 0).weight());
		assertEquals("Space+Grotesk", r.googleFamily());
		assertEquals("Space+Grotesk", FontRequest.of("space-grotesk").googleFamily());
		assertEquals("fontsource/space-grotesk-500-normal.ttf", r.cacheKey());
		assertEquals("google/space-grotesk-500-italic.ttf", r.withItalic(true).from(FontProvider.GOOGLE_FONTS).cacheKey());
		// Nothing in a family name can escape the cache directory.
		assertEquals("etcpasswd", FontRequest.of("../../etc/passwd").slug());
		assertEquals("fontsource/etcpasswd-400-normal.ttf", FontRequest.of("..\\..\\etc\\passwd").cacheKey());
		assertThrows(IllegalArgumentException.class, () -> FontRequest.of("  "));
		assertThrows(IllegalArgumentException.class, () -> FontRequest.of("../..").slug());
		assertEquals(FontProvider.GOOGLE_FONTS, FontProvider.byId("google"));
	}

	@Test
	void fontsourceVariantSelection() throws FontLoadException {
		String base = "https://cdn.jsdelivr.net/fontsource/fonts/demo@1.0/";
		assertEquals(base + "latin-400-normal.ttf", FontDownloader.resolveFontsource(FONTSOURCE_META, FontRequest.of("Demo Sans")));
		assertEquals(base + "latin-700-normal.ttf", FontDownloader.resolveFontsource(FONTSOURCE_META, FontRequest.of("Demo Sans", 600)));
		assertEquals(base + "latin-700-normal.ttf", FontDownloader.resolveFontsource(FONTSOURCE_META, FontRequest.of("Demo Sans", 900)));
		assertEquals(base + "latin-400-normal.ttf", FontDownloader.resolveFontsource(FONTSOURCE_META, FontRequest.of("Demo Sans", 300)));
		// Equidistant: bold requests round up, regular ones down (CSS-like).
		String tie = FONTSOURCE_META.replace("\"700\":", "\"600\":");
		assertEquals(base + "latin-400-normal.ttf", FontDownloader.resolveFontsource(tie, FontRequest.of("Demo Sans", 500)));
		// No italic available: upright is used.
		assertEquals(base + "latin-400-normal.ttf", FontDownloader.resolveFontsource(FONTSOURCE_META, FontRequest.of("Demo Sans").withItalic(true)));
		assertThrows(FontLoadException.class, () -> FontDownloader.resolveFontsource("{not json", FontRequest.of("x")));
		assertThrows(FontLoadException.class, () -> FontDownloader.resolveFontsource("{\"variants\":{}}", FontRequest.of("x")));
		assertThrows(FontLoadException.class, () -> FontDownloader.resolveFontsource("[1,2]", FontRequest.of("x")));
	}

	@Test
	void googleCss() throws FontLoadException {
		String css = """
				@font-face {
				  font-family: 'Space Grotesk';
				  font-style: normal;
				  font-weight: 500;
				  src: url(https://fonts.gstatic.com/s/spacegrotesk/v22/V8mQoQDjQSkFtoMM3T6r8E7mF71Q-gOoraIAEj7aUUsj.ttf) format('truetype');
				}
				""";
		assertEquals("https://fonts.gstatic.com/s/spacegrotesk/v22/V8mQoQDjQSkFtoMM3T6r8E7mF71Q-gOoraIAEj7aUUsj.ttf",
				FontDownloader.resolveGoogleCss(css));
		assertThrows(FontLoadException.class, () -> FontDownloader.resolveGoogleCss(css.replace(".ttf", ".woff2")));
		assertThrows(FontLoadException.class, () -> FontDownloader.resolveGoogleCss(css.replace("fonts.gstatic.com", "evil.example")));
	}

	@Test
	void onlyHttpsToKnownHosts() {
		assertDoesNotThrow(() -> FontDownloader.checkUrl(URI.create("https://cdn.jsdelivr.net/fontsource/fonts/x.ttf")));
		assertDoesNotThrow(() -> FontDownloader.checkUrl(URI.create("https://FONTS.GSTATIC.COM:443/s/x.ttf")));
		assertThrows(FontLoadException.class, () -> FontDownloader.checkUrl(URI.create("http://cdn.jsdelivr.net/x.ttf")));
		assertThrows(FontLoadException.class, () -> FontDownloader.checkUrl(URI.create("https://example.com/x.ttf")));
		assertThrows(FontLoadException.class, () -> FontDownloader.checkUrl(URI.create("https://cdn.jsdelivr.net.evil.example/x.ttf")));
		assertThrows(FontLoadException.class, () -> FontDownloader.checkUrl(URI.create("https://cdn.jsdelivr.net:8443/x.ttf")));
		assertThrows(FontLoadException.class, () -> FontDownloader.checkUrl(URI.create("https://user@cdn.jsdelivr.net/x.ttf")));
		assertThrows(FontLoadException.class, () -> FontDownloader.checkUrl(URI.create("file:///etc/passwd")));
	}

	@Test
	void catalogue() throws FontLoadException {
		List<FontDownloader.FontInfo> list = FontDownloader.parseCatalog("""
				[{"id":"inter","family":"Inter","weights":[100,400,900],"styles":["italic","normal"],"category":"sans-serif","license":"OFL-1.1"},
				 {"id":"broken"},
				 42,
				 {"id":"lobster","family":"Lobster","weights":[400],"styles":["normal"],"category":"display","license":"OFL-1.1"}]
				""");
		assertEquals(2, list.size());
		assertEquals("Inter", list.get(0).family());
		assertEquals(List.of(100, 400, 900), list.get(0).weights());
		assertTrue(list.get(0).hasItalic());
		assertEquals("display", list.get(1).category());
	}

	/** Real downloads; run with {@code ./gradlew test -Dnativeui.networkTests=true}. */
	@Test
	@EnabledIfSystemProperty(named = "nativeui.networkTests", matches = "true")
	void downloadsFromBothProviders(@TempDir Path dir) throws Exception {
		assumeTrue(NativeLoader.load());
		FontDownloader dl = new FontDownloader(dir);
		for (FontRequest r : List.of(FontRequest.of("Inter", 700), FontRequest.of("Space Grotesk", 500).from(FontProvider.GOOGLE_FONTS),
				FontRequest.of("Playfair Display").withItalic(true))) {
			try (FontFace f = dl.load(r).get(60, TimeUnit.SECONDS)) {
				assertTrue(f.hasGlyph('A'), r.toString());
			}
			assertTrue(Files.isRegularFile(dir.resolve(r.cacheKey())), r.toString());
			assertTrue(dl.isCached(r));
		}
		assertTrue(dl.search("grotesk", 50).get(60, TimeUnit.SECONDS).stream().anyMatch(f -> f.id().equals("space-grotesk")));
	}
}
