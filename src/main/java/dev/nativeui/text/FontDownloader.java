package dev.nativeui.text;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Downloads fonts that do not ship with the game from {@link FontProvider Fontsource or Google
 * Fonts}, and keeps them in an on-disk cache so each file is fetched once.
 *
 * <p>Fonts are untrusted input, so the downloader is deliberately narrow: HTTPS only, a fixed
 * set of hosts (redirects are followed only within it), a size cap, and every file must pass
 * {@link FontFace#validate} before it is cached or handed out. All work runs off the calling
 * thread; results complete on a background thread, so hop back to the render thread before
 * touching GL state.
 */
public final class FontDownloader {
	/** The only hosts NativeUI talks to. */
	public static final Set<String> ALLOWED_HOSTS = Set.of("api.fontsource.org", "cdn.jsdelivr.net", "fonts.googleapis.com",
			"fonts.gstatic.com");
	public static final int MAX_FONT_BYTES = 16 * 1024 * 1024;
	private static final int MAX_TEXT_BYTES = 4 * 1024 * 1024;
	private static final Duration CATALOG_TTL = Duration.ofDays(7);
	private static final String USER_AGENT = "NativeUI/1.0 (Minecraft UI library)";
	private static final Pattern GSTATIC_TTF = Pattern.compile("url\\((https://fonts\\.gstatic\\.com/[A-Za-z0-9_./%-]+\\.ttf)\\)");

	private final Path cacheDir;
	private final HttpClient http;
	private final ExecutorService io;
	private final Map<String, CompletableFuture<byte[]>> inFlight = new ConcurrentHashMap<>();
	private volatile CompletableFuture<List<FontInfo>> catalog;

	public FontDownloader(Path cacheDir) {
		this.cacheDir = cacheDir.toAbsolutePath().normalize();
		this.io = Executors.newFixedThreadPool(2, r -> {
			Thread t = new Thread(r, "NativeUI font download");
			t.setDaemon(true);
			return t;
		});
		this.http = HttpClient.newBuilder()
				.connectTimeout(Duration.ofSeconds(10))
				.followRedirects(HttpClient.Redirect.NEVER)
				.executor(io)
				.build();
	}

	public Path cacheDir() {
		return cacheDir;
	}

	/** Downloads (or reads from cache) and parses a font. */
	public CompletableFuture<FontFace> load(FontRequest request) {
		return fetch(request).thenApply(bytes -> {
			try {
				return FontFace.load(request.toString(), bytes);
			} catch (FontLoadException e) {
				throw new CompletionException(e);
			}
		});
	}

	/** The validated font file for a request, from the cache when present. */
	public CompletableFuture<byte[]> fetch(FontRequest request) {
		String key = request.cacheKey();
		return inFlight.computeIfAbsent(key, k -> CompletableFuture.supplyAsync(() -> {
			try {
				return fetchBlocking(request);
			} catch (IOException e) {
				throw new CompletionException(e);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new CompletionException(new FontLoadException("interrupted"));
			}
		}, io).whenComplete((r, e) -> inFlight.remove(k)));
	}

	/** Whether a request is already in the disk cache (no network needed). */
	public boolean isCached(FontRequest request) {
		return Files.isRegularFile(cacheFile(request));
	}

	private byte[] fetchBlocking(FontRequest request) throws IOException, InterruptedException {
		if (!FontFace.isSupported()) {
			throw new FontLoadException("custom fonts need the native library, which is not loaded on this platform");
		}
		Path file = cacheFile(request);
		if (Files.isRegularFile(file) && Files.size(file) <= MAX_FONT_BYTES) {
			byte[] cached = Files.readAllBytes(file);
			if (FontFace.validate(cached)) return cached;
			Files.deleteIfExists(file);  // damaged or from an older version: fetch again
		}
		String url = switch (request.provider()) {
			case FONTSOURCE -> {
				String meta = getText("https://api.fontsource.org/v1/fonts/" + request.slug(), "no font '" + request.family() + "' on Fontsource");
				yield resolveFontsource(meta, request);
			}
			case GOOGLE_FONTS -> {
				String axis = request.italic() ? "ital,wght@1," + request.weight() : "wght@" + request.weight();
				String css = getText("https://fonts.googleapis.com/css2?family=" + request.googleFamily() + ":" + axis,
						"no font '" + request.family() + "' at weight " + request.weight() + " on Google Fonts");
				yield resolveGoogleCss(css);
			}
		};
		byte[] data = get(url, MAX_FONT_BYTES, "font file missing");
		String container = FontFace.sniff(data);
		if (container != null) throw new FontLoadException(request + ": server sent " + container + ", not a TrueType/OpenType font");
		if (!FontFace.validate(data)) throw new FontLoadException(request + ": downloaded font failed validation");
		Files.createDirectories(file.getParent());
		Path tmp = Files.createTempFile(file.getParent(), "dl-", ".part");
		try {
			Files.write(tmp, data);
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} finally {
			Files.deleteIfExists(tmp);
		}
		return data;
	}

	private Path cacheFile(FontRequest request) {
		Path p = cacheDir.resolve(request.cacheKey()).normalize();
		if (!p.startsWith(cacheDir)) throw new IllegalArgumentException("bad cache path");
		return p;
	}

	// ------------------------------------------------------------------ catalogue

	/** One family in the Fontsource catalogue. */
	public record FontInfo(String id, String family, String category, List<Integer> weights, List<String> styles, String license) {
		public boolean hasItalic() {
			return styles.contains("italic");
		}
	}

	/** The Fontsource family list (cached on disk for a week). */
	public CompletableFuture<List<FontInfo>> catalog() {
		CompletableFuture<List<FontInfo>> c = catalog;
		if (c == null || c.isCompletedExceptionally()) {
			synchronized (this) {
				c = catalog;
				if (c == null || c.isCompletedExceptionally()) {
					c = CompletableFuture.supplyAsync(() -> {
						try {
							return parseCatalog(catalogText());
						} catch (IOException e) {
							throw new CompletionException(e);
						} catch (InterruptedException e) {
							Thread.currentThread().interrupt();
							throw new CompletionException(new FontLoadException("interrupted"));
						}
					}, io);
					catalog = c;
				}
			}
		}
		return c;
	}

	/** Families whose name or id contains {@code query} (case-insensitive), best matches first. */
	public CompletableFuture<List<FontInfo>> search(String query, int limit) {
		String q = query.toLowerCase(Locale.ROOT).strip();
		return catalog().thenApply(all -> {
			List<FontInfo> exact = new ArrayList<>(), prefix = new ArrayList<>(), word = new ArrayList<>(), contains = new ArrayList<>();
			for (FontInfo f : all) {
				String name = f.family().toLowerCase(Locale.ROOT);
				if (name.equals(q) || f.id().equals(q)) exact.add(f);
				else if (name.startsWith(q) || f.id().startsWith(q)) prefix.add(f);
				else if (name.contains(" " + q)) word.add(f);
				else if (name.contains(q) || f.id().contains(q)) contains.add(f);
			}
			List<FontInfo> out = new ArrayList<>(exact);
			out.addAll(prefix);
			out.addAll(word);
			out.addAll(contains);
			return Collections.unmodifiableList(out.subList(0, Math.min(limit, out.size())));
		});
	}

	private String catalogText() throws IOException, InterruptedException {
		Path file = cacheDir.resolve("fontsource-catalog.json");
		if (Files.isRegularFile(file)) {
			FileTime t = Files.getLastModifiedTime(file);
			if (t.toInstant().plus(CATALOG_TTL).isAfter(Instant.now()) && Files.size(file) <= MAX_TEXT_BYTES) {
				return Files.readString(file);
			}
		}
		String text = getText("https://api.fontsource.org/v1/fonts", "Fontsource catalogue unavailable");
		Files.createDirectories(cacheDir);
		Files.writeString(file, text);
		return text;
	}

	// ------------------------------------------------------------------ parsing (pure, unit-tested)

	/** Picks the TTF URL for a request out of a Fontsource {@code /v1/fonts/<id>} response. */
	static String resolveFontsource(String json, FontRequest request) throws FontLoadException {
		JsonObject meta;
		try {
			meta = JsonParser.parseString(json).getAsJsonObject();
		} catch (JsonParseException | IllegalStateException e) {
			throw new FontLoadException("Fontsource sent malformed metadata", e);
		}
		JsonObject variants = obj(meta, "variants");
		if (variants == null || variants.isEmpty()) throw new FontLoadException(request.family() + ": Fontsource lists no files");
		int weight = nearestWeight(variants.keySet(), request.weight());
		JsonObject styles = obj(variants, Integer.toString(weight));
		if (styles == null) throw new FontLoadException(request.family() + ": no weight " + weight);
		JsonObject subsets = obj(styles, request.italic() && styles.has("italic") ? "italic" : "normal");
		if (subsets == null) subsets = obj(styles, "italic");
		if (subsets == null) throw new FontLoadException(request.family() + ": no style variants");
		String subset = subsets.has("latin") ? "latin" : str(meta, "defSubset");
		JsonObject entry = subset != null ? obj(subsets, subset) : null;
		if (entry == null && !subsets.isEmpty()) entry = obj(subsets, subsets.keySet().iterator().next());
		JsonObject urls = entry != null ? obj(entry, "url") : null;
		String url = urls != null ? str(urls, "ttf") : null;
		if (url == null) throw new FontLoadException(request.family() + ": Fontsource has no TTF for this variant");
		return url;
	}

	private static int nearestWeight(Set<String> keys, int wanted) throws FontLoadException {
		int best = -1;
		for (String k : keys) {
			int w;
			try {
				w = Integer.parseInt(k);
			} catch (NumberFormatException e) {
				continue;
			}
			// CSS-like tie break: lighter wins for requests up to 500, heavier above.
			if (best < 0 || Math.abs(w - wanted) < Math.abs(best - wanted)
					|| (Math.abs(w - wanted) == Math.abs(best - wanted) && (wanted > 500 ? w > best : w < best))) {
				best = w;
			}
		}
		if (best < 0) throw new FontLoadException("no usable weights");
		return best;
	}

	/** Pulls the {@code fonts.gstatic.com} TTF URL out of a Google Fonts css2 response. */
	static String resolveGoogleCss(String css) throws FontLoadException {
		Matcher m = GSTATIC_TTF.matcher(css);
		if (!m.find()) throw new FontLoadException("Google Fonts did not offer a TTF file for this font");
		return m.group(1);
	}

	static List<FontInfo> parseCatalog(String json) throws FontLoadException {
		JsonArray arr;
		try {
			arr = JsonParser.parseString(json).getAsJsonArray();
		} catch (JsonParseException | IllegalStateException e) {
			throw new FontLoadException("Fontsource sent a malformed catalogue", e);
		}
		List<FontInfo> out = new ArrayList<>(arr.size());
		for (JsonElement el : arr) {
			if (!el.isJsonObject()) continue;
			JsonObject o = el.getAsJsonObject();
			String id = str(o, "id"), family = str(o, "family");
			if (id == null || family == null) continue;
			List<Integer> weights = new ArrayList<>();
			List<String> styles = new ArrayList<>();
			if (o.get("weights") instanceof JsonArray ws) for (JsonElement w : ws) if (w.isJsonPrimitive()) weights.add(w.getAsInt());
			if (o.get("styles") instanceof JsonArray ss) for (JsonElement s : ss) if (s.isJsonPrimitive()) styles.add(s.getAsString());
			out.add(new FontInfo(id, family, String.valueOf(str(o, "category")), List.copyOf(weights), List.copyOf(styles),
					String.valueOf(str(o, "license"))));
		}
		return Collections.unmodifiableList(out);
	}

	private static JsonObject obj(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
	}

	private static String str(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
	}

	// ------------------------------------------------------------------ HTTP

	static void checkUrl(URI uri) throws FontLoadException {
		if (!"https".equalsIgnoreCase(uri.getScheme())) throw new FontLoadException("refusing non-HTTPS URL " + uri);
		String host = uri.getHost();
		if (host == null || !ALLOWED_HOSTS.contains(host.toLowerCase(Locale.ROOT)) || uri.getUserInfo() != null
				|| (uri.getPort() != -1 && uri.getPort() != 443)) {
			throw new FontLoadException("refusing to download from " + uri.getHost());
		}
	}

	private String getText(String url, String notFound) throws IOException, InterruptedException {
		return new String(get(url, MAX_TEXT_BYTES, notFound), StandardCharsets.UTF_8);
	}

	private byte[] get(String url, int limit, String notFound) throws IOException, InterruptedException {
		URI uri = URI.create(url);
		for (int hop = 0; hop < 4; hop++) {
			checkUrl(uri);
			HttpRequest req = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30)).header("User-Agent", USER_AGENT).GET().build();
			HttpResponse<InputStream> res = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
			int code = res.statusCode();
			try (InputStream in = res.body()) {
				if (code >= 300 && code < 400) {
					String loc = res.headers().firstValue("Location").orElseThrow(() -> new FontLoadException("redirect without location"));
					uri = uri.resolve(loc);
					continue;
				}
				if (code == 404 || code == 400) throw new FontLoadException(notFound);
				if (code != 200) throw new FontLoadException("HTTP " + code + " from " + uri.getHost());
				byte[] body = in.readNBytes(limit + 1);
				if (body.length > limit) throw new FontLoadException("response from " + uri.getHost() + " is larger than " + limit + " bytes");
				return body;
			}
		}
		throw new FontLoadException("too many redirects");
	}
}
