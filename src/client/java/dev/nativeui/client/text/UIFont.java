package dev.nativeui.client.text;

import dev.nativeui.text.FontFace;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * A font as components use it: one {@link FontFace} plus an optional fallback font that supplies
 * glyphs the face lacks (a Fontsource download holds only the Latin subset, for instance).
 *
 * <p>A font can start empty and receive its face later ({@link Fonts#remote}); until then text
 * renders with the fallback, so UIs never wait on the network.
 */
public final class UIFont {
	private final String name;
	private final @Nullable UIFont fallback;
	private volatile @Nullable FontFace face;
	private volatile @Nullable Throwable failure;
	private volatile int version;
	private final CompletableFuture<UIFont> ready = new CompletableFuture<>();

	UIFont(String name, @Nullable FontFace face, @Nullable UIFont fallback) {
		this.name = name;
		this.face = face;
		this.fallback = fallback;
		if (face != null) ready.complete(this);
	}

	/** Wraps a loaded face, falling back to Inter for missing glyphs. */
	public static UIFont of(FontFace face) {
		return new UIFont(face.name(), face, Fonts.inter());
	}

	public static UIFont of(FontFace face, @Nullable UIFont fallback) {
		return new UIFont(face.name(), face, fallback);
	}

	public String name() {
		return name;
	}

	public @Nullable FontFace face() {
		return face;
	}

	public @Nullable UIFont fallback() {
		return fallback;
	}

	/** Whether this font's own face is loaded (false while a download is pending or after it failed). */
	public boolean isLoaded() {
		return face != null;
	}

	public @Nullable Throwable failure() {
		return failure;
	}

	/** Bumped whenever the face changes, so cached layouts know to re-run. */
	int version() {
		int v = version;
		return fallback != null ? v * 31 + fallback.version() : v;
	}

	/** Completes (on the render thread) when the face is loaded, or exceptionally if it cannot be. */
	public CompletableFuture<UIFont> ready() {
		return ready;
	}

	void resolve(FontFace f) {
		face = f;
		version++;
		ready.complete(this);
	}

	void fail(Throwable t) {
		failure = t;
		version++;
		ready.completeExceptionally(t);
	}

	/** The first face along the fallback chain, or null if none is loaded. */
	@Nullable FontFace primary() {
		for (UIFont f = this; f != null; f = f.fallback) {
			FontFace face = f.face;
			if (face != null) return face;
		}
		return null;
	}

	/** The face that draws {@code codepoint}: the first one in the chain that has it, else the primary. */
	@Nullable FontFace faceFor(int codepoint) {
		FontFace first = null;
		for (UIFont f = this; f != null; f = f.fallback) {
			FontFace face = f.face;
			if (face == null) continue;
			if (first == null) first = face;
			if (face.hasGlyph(codepoint)) return face;
		}
		return first;
	}

	@Override
	public String toString() {
		return "UIFont[" + name + (face == null ? (failure != null ? ", failed" : ", pending") : "") + "]";
	}
}
