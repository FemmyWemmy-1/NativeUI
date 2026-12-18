package dev.nativeui.client.text;

import dev.nativeui.client.NativeUIClient;
import dev.nativeui.text.FontDownloader;
import dev.nativeui.text.FontFace;
import dev.nativeui.text.FontLoadException;
import dev.nativeui.text.FontRequest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Font registry. Ships Inter (Regular, SemiBold, Bold; SIL Open Font License) and loads anything
 * else from files, byte arrays, or the web through {@link FontDownloader} (Fontsource by default).
 *
 * <pre>{@code
 * UIFont grotesk = Fonts.remote(FontRequest.of("Space Grotesk", 500)); // usable at once, swaps in when downloaded
 * TextStyle heading = TextStyle.of(grotesk, 18, Colors.TEXT).withGlow(0x806EA8FF, 3);
 * }</pre>
 */
public final class Fonts {
	private static final Map<String, UIFont> REGISTRY = new ConcurrentHashMap<>();
	private static final Map<String, UIFont> REMOTE = new ConcurrentHashMap<>();
	private static volatile UIFont inter, interSemiBold, interBold;
	private static volatile FontDownloader downloader;

	private Fonts() {
	}

	/** Inter Regular: the default UI font. Has no face if custom fonts are unsupported here. */
	public static UIFont inter() {
		UIFont f = inter;
		if (f == null) {
			synchronized (Fonts.class) {
				if (inter == null) inter = bundled("inter-400.ttf", "Inter", null);
				f = inter;
			}
		}
		return f;
	}

	public static UIFont interSemiBold() {
		UIFont f = interSemiBold;
		if (f == null) {
			synchronized (Fonts.class) {
				if (interSemiBold == null) interSemiBold = bundled("inter-600.ttf", "Inter SemiBold", inter());
				f = interSemiBold;
			}
		}
		return f;
	}

	public static UIFont interBold() {
		UIFont f = interBold;
		if (f == null) {
			synchronized (Fonts.class) {
				if (interBold == null) interBold = bundled("inter-700.ttf", "Inter Bold", inter());
				f = interBold;
			}
		}
		return f;
	}

	private static UIFont bundled(String file, String name, @Nullable UIFont fallback) {
		FontFace face = null;
		if (FontFace.isSupported()) {
			try (InputStream in = Fonts.class.getResourceAsStream("/assets/nativeui/fonts/" + file)) {
				if (in == null) throw new IOException("missing resource " + file);
				face = FontFace.load(name, in.readAllBytes());
			} catch (IOException e) {
				NativeUIClient.LOGGER.error("NativeUI: could not load bundled font {}", file, e);
			}
		}
		UIFont font = new UIFont(name, face, fallback);
		REGISTRY.put(key(name), font);
		return font;
	}

	/** Parses font bytes (TTF/OTF) and registers the result under {@code name}. */
	public static UIFont load(String name, byte[] data) throws FontLoadException {
		UIFont font = UIFont.of(FontFace.load(name, data));
		REGISTRY.put(key(name), font);
		return font;
	}

	/** Loads a font file from disk, e.g. one a player dropped into {@code .minecraft/nativeui/fonts}. */
	public static UIFont load(Path file) throws IOException {
		if (Files.size(file) > FontFace.MAX_BYTES) throw new FontLoadException(file.getFileName() + " is too large");
		String name = file.getFileName().toString().replaceFirst("\\.(?i)(ttf|otf)$", "");
		return load(name, Files.readAllBytes(file));
	}

	/**
	 * A font that downloads in the background (or comes from the disk cache). The returned object
	 * is usable immediately: it draws with Inter until its face arrives, then switches over.
	 * Repeated calls with the same request return the same object.
	 */
	public static UIFont remote(FontRequest request) {
		return REMOTE.computeIfAbsent(request.cacheKey(), k -> {
			UIFont font = new UIFont(request.toString(), null, inter());
			startDownload(request, font);
			return font;
		});
	}

	/** Like {@link #remote} but completes (on the render thread) once the face is loaded; retries after a failure. */
	public static CompletableFuture<UIFont> download(FontRequest request) {
		UIFont font = remote(request);
		if (font.failure() != null) {
			REMOTE.remove(request.cacheKey(), font);
			font = remote(request);
		}
		return font.ready();
	}

	private static void startDownload(FontRequest request, UIFont font) {
		downloader().load(request).whenComplete((face, err) -> Minecraft.getInstance().execute(() -> {
			if (err != null) {
				Throwable cause = unwrap(err);
				font.fail(cause);
				NativeUIClient.LOGGER.warn("NativeUI: font {} unavailable: {}", request, cause.getMessage());
			} else {
				font.resolve(face);
				REGISTRY.put(key(request.family() + (request.weight() != 400 ? " " + request.weight() : "") + (request.italic() ? " italic" : "")), font);
			}
		}));
	}

	static Throwable unwrap(Throwable t) {
		while ((t instanceof java.util.concurrent.CompletionException || t instanceof java.util.concurrent.ExecutionException) && t.getCause() != null) {
			t = t.getCause();
		}
		return t;
	}

	/** A registered font by name ("Inter", "Inter Bold", "Space Grotesk 500", ...), case-insensitive. */
	public static @Nullable UIFont get(String name) {
		inter();
		return REGISTRY.get(key(name));
	}

	public static Set<String> names() {
		inter();
		Set<String> out = new TreeSet<>();
		REGISTRY.values().forEach(f -> out.add(f.name()));
		return out;
	}

	/** The shared downloader; caches files under {@code <game dir>/nativeui/fonts}. */
	public static FontDownloader downloader() {
		FontDownloader d = downloader;
		if (d == null) {
			synchronized (Fonts.class) {
				if (downloader == null) downloader = new FontDownloader(FabricLoader.getInstance().getGameDir().resolve("nativeui").resolve("fonts"));
				d = downloader;
			}
		}
		return d;
	}

	private static String key(String name) {
		return name.toLowerCase(Locale.ROOT).strip();
	}
}
