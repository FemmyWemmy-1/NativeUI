package dev.nativeui.nativebridge;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Locates, extracts and loads the platform's {@code nativeui} shared library.
 *
 * <p>Libraries are bundled in the jar under {@code /natives/<os>-<arch>/}. Because a library
 * cannot be loaded from inside a jar, it is copied to
 * {@code <java.io.tmpdir>/nativeui-natives/<sha256>/} first (content addressed, so several game
 * instances share one copy and an updated mod never loads a stale file).
 *
 * <p>System properties:
 * <ul>
 *   <li>{@code -Dnativeui.forceJava=true}: skip native code entirely (pure-Java fallback).</li>
 *   <li>{@code -Dnativeui.library=/path/to/libnativeui.so}: load this file instead of the bundled one.</li>
 * </ul>
 */
public final class NativeLoader {
	public static final String LIBRARY = "nativeui";

	private static boolean attempted;
	private static boolean loaded;
	private static Throwable failure;
	private static String source = "none";

	private NativeLoader() {
	}

	/** Loads the library once; returns whether native code is usable. Never throws. */
	public static synchronized boolean load() {
		if (attempted) {
			return loaded;
		}
		attempted = true;
		if (Boolean.getBoolean("nativeui.forceJava")) {
			failure = new IllegalStateException("native backend disabled by -Dnativeui.forceJava");
			return false;
		}
		try {
			String explicit = System.getProperty("nativeui.library");
			if (explicit != null && !explicit.isBlank()) {
				Path path = Path.of(explicit).toAbsolutePath();
				System.load(path.toString());
				source = path.toString();
			} else {
				Path extracted = extractBundled();
				System.load(extracted.toString());
				source = extracted.toString();
			}
			int abi = NativeBridge.abiVersion();
			if (abi != NativeBridge.EXPECTED_ABI) {
				throw new UnsatisfiedLinkError("nativeui ABI mismatch: library " + abi + ", expected " + NativeBridge.EXPECTED_ABI);
			}
			loaded = true;
		} catch (Throwable t) {
			failure = t;
			loaded = false;
		}
		return loaded;
	}

	public static synchronized boolean isLoaded() {
		return loaded;
	}

	/** Why loading failed, or {@code null}. */
	public static synchronized Throwable failure() {
		return failure;
	}

	/** Where the library was loaded from. */
	public static synchronized String source() {
		return source;
	}

	/** {@code <os>-<arch>}, e.g. {@code linux-x86_64}, {@code windows-x86_64}, {@code macos-aarch64}. */
	public static String platform() {
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
		String osId = os.contains("win") ? "windows" : (os.contains("mac") || os.contains("darwin")) ? "macos" : "linux";
		String archId = switch (arch) {
			case "amd64", "x86_64", "x64" -> "x86_64";
			case "aarch64", "arm64" -> "aarch64";
			default -> arch;
		};
		return osId + "-" + archId;
	}

	public static String resourcePath() {
		return "/natives/" + platform() + "/" + System.mapLibraryName(LIBRARY);
	}

	private static Path extractBundled() throws IOException {
		String resource = resourcePath();
		byte[] bytes;
		try (InputStream in = NativeLoader.class.getResourceAsStream(resource)) {
			if (in == null) {
				throw new UnsatisfiedLinkError("no NativeUI native library bundled for " + platform() + " (" + resource + ")");
			}
			bytes = in.readAllBytes();
		}
		Path dir = Path.of(System.getProperty("java.io.tmpdir"), "nativeui-natives", sha256(bytes).substring(0, 16));
		Files.createDirectories(dir);
		Path target = dir.resolve(System.mapLibraryName(LIBRARY));
		if (Files.isRegularFile(target) && Files.size(target) == bytes.length) {
			return target; // already extracted (possibly in use by another game instance)
		}
		Path tmp = Files.createTempFile(dir, "nativeui", ".tmp");
		Files.write(tmp, bytes);
		try {
			Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
		}
		return target;
	}

	private static String sha256(byte[] bytes) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
