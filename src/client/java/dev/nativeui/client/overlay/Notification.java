package dev.nativeui.client.overlay;

import dev.nativeui.anim.AnimatedFloat;
import dev.nativeui.anim.SpringConfig;
import dev.nativeui.client.render.Colors;
import dev.nativeui.client.text.UIFont;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * A toast that slides in, stacks with its siblings (positions are springs, so the stack
 * re-flows smoothly when one leaves) and dismisses itself after its duration.
 *
 * <pre>{@code
 * Notification.success("Saved", "Your settings were stored.").show();
 * Notification.builder().title("Hello").message("World").accent(0xFFFF66AA).duration(6000).show();
 * }</pre>
 */
public final class Notification {
	public enum Type {
		INFO(Colors.ACCENT, "i"),
		SUCCESS(Colors.SUCCESS, "\u2714"),
		WARNING(Colors.WARNING, "!"),
		ERROR(Colors.DANGER, "\u2716");

		public final int color;
		public final String glyph;

		Type(int color, String glyph) {
			this.color = color;
			this.glyph = glyph;
		}
	}

	final Component title;
	final Component message;
	final int accent;
	final String glyph;
	final long durationMs;
	final @Nullable UIFont font;

	final AnimatedFloat enter = AnimatedFloat.spring(0f, SpringConfig.of(260f, 24f));
	final AnimatedFloat offsetY = AnimatedFloat.spring(0f, SpringConfig.of(300f, 30f).forPixels());
	long shownAtNanos = -1;
	boolean placed;
	boolean exiting;

	private Notification(Builder b) {
		this.title = b.title;
		this.message = b.message;
		this.accent = b.accent;
		this.glyph = b.glyph;
		this.durationMs = b.durationMs;
		this.font = b.font;
	}

	public static Builder builder() {
		return new Builder();
	}

	public static Notification info(String title, String message) {
		return builder().type(Type.INFO).title(title).message(message).build();
	}

	public static Notification success(String title, String message) {
		return builder().type(Type.SUCCESS).title(title).message(message).build();
	}

	public static Notification warning(String title, String message) {
		return builder().type(Type.WARNING).title(title).message(message).build();
	}

	public static Notification error(String title, String message) {
		return builder().type(Type.ERROR).title(title).message(message).build();
	}

	/** Queues this notification on the global stack. */
	public Notification show() {
		OverlayManager.get().notifications().push(this);
		return this;
	}

	/** Starts the exit animation now. */
	public void dismiss() {
		if (!exiting) {
			exiting = true;
			enter.to(0f);
		}
	}

	float lifeFraction() {
		if (shownAtNanos < 0 || durationMs <= 0) return 0f;
		return Math.min(1f, (System.nanoTime() - shownAtNanos) / 1_000_000f / durationMs);
	}

	void dispose() {
		enter.dispose();
		offsetY.dispose();
	}

	public static final class Builder {
		private Component title = Component.empty();
		private Component message = Component.empty();
		private int accent = Type.INFO.color;
		private String glyph = Type.INFO.glyph;
		private long durationMs = 4500;
		private @Nullable UIFont font;

		public Builder type(Type t) {
			this.accent = t.color;
			this.glyph = t.glyph;
			return this;
		}

		public Builder title(String t) {
			return title(Component.literal(t));
		}

		public Builder title(Component t) {
			this.title = t;
			return this;
		}

		public Builder message(String m) {
			return message(Component.literal(m));
		}

		public Builder message(Component m) {
			this.message = m;
			return this;
		}

		public Builder accent(int argb) {
			this.accent = argb;
			return this;
		}

		public Builder glyph(String g) {
			this.glyph = g;
			return this;
		}

		/** Milliseconds on screen; {@code <= 0} stays until {@link Notification#dismiss()}. */
		public Builder duration(long ms) {
			this.durationMs = ms;
			return this;
		}

		/** Draws title and message in a custom font (vanilla font when null). */
		public Builder font(@Nullable UIFont f) {
			this.font = f;
			return this;
		}

		public Notification build() {
			return new Notification(this);
		}

		public Notification show() {
			return build().show();
		}
	}
}
