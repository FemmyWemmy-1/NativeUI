package dev.nativeui.text;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Keyboard model of a list of options, such as a dropdown: which option is highlighted, moving
 * the highlight past disabled options, and type-ahead search. It has no Minecraft dependencies.
 *
 * <p>Type-ahead works like a native select. Typing letters within {@link #TYPE_AHEAD_TIMEOUT_NANOS}
 * of each other searches for an option whose label starts with them, case-insensitively.
 * Pressing the same letter repeatedly cycles through the options that start with it.
 */
public final class OptionNavigator {
	public static final long TYPE_AHEAD_TIMEOUT_NANOS = 1_000_000_000L;

	private final List<String> keys = new ArrayList<>();
	private boolean[] disabled = new boolean[0];
	private int highlighted = -1;
	private final StringBuilder typed = new StringBuilder();
	private long lastTyped;

	/**
	 * Replaces the options. {@code disabled} may be null (all enabled). The highlight is cleared
	 * if it no longer points to an enabled option.
	 */
	public void setOptions(List<String> labels, boolean[] disabled) {
		keys.clear();
		for (String l : labels) keys.add(l == null ? "" : l.strip().toLowerCase(Locale.ROOT));
		this.disabled = disabled == null ? new boolean[labels.size()] : disabled.clone();
		if (this.disabled.length != labels.size()) throw new IllegalArgumentException("disabled.length != labels.size()");
		if (!isEnabled(highlighted)) highlighted = -1;
		typed.setLength(0);
	}

	public int size() {
		return keys.size();
	}

	public boolean isEnabled(int index) {
		return index >= 0 && index < keys.size() && !disabled[index];
	}

	/** The highlighted index, or -1 for none. */
	public int highlighted() {
		return highlighted;
	}

	/** Highlights {@code index} if it is an enabled option, or clears the highlight for -1. Returns whether it changed. */
	public boolean highlight(int index) {
		if (index != -1 && !isEnabled(index)) return false;
		boolean changed = index != highlighted;
		highlighted = index;
		return changed;
	}

	public int firstEnabled() {
		for (int i = 0; i < keys.size(); i++) if (!disabled[i]) return i;
		return -1;
	}

	public int lastEnabled() {
		for (int i = keys.size() - 1; i >= 0; i--) if (!disabled[i]) return i;
		return -1;
	}

	/**
	 * Moves the highlight by {@code steps} enabled options (negative = up), stopping at the first
	 * or last enabled option. With nothing highlighted, a move down starts at the first option and a
	 * move up at the last. Returns the new highlight.
	 */
	public int move(int steps) {
		if (steps == 0) return highlighted;
		if (highlighted < 0) {
			highlighted = steps > 0 ? firstEnabled() : lastEnabled();
			steps -= Integer.signum(steps);
		}
		int dir = Integer.signum(steps);
		int i = highlighted;
		for (int left = Math.abs(steps); left > 0 && i >= 0; ) {
			int j = i + dir;
			while (j >= 0 && j < keys.size() && disabled[j]) j += dir;
			if (j < 0 || j >= keys.size()) break;
			i = j;
			left--;
		}
		highlighted = i;
		return highlighted;
	}

	/** Whether a type-ahead search is in progress (a key was typed less than the timeout ago). */
	public boolean isTyping(long nowNanos) {
		return typed.length() > 0 && nowNanos - lastTyped < TYPE_AHEAD_TIMEOUT_NANOS;
	}

	/**
	 * Feeds one typed character to the type-ahead search and highlights the match. Returns the
	 * matched index, or -1 if nothing matched; the highlight is then left alone.
	 */
	public int typeAhead(int codepoint, long nowNanos) {
		if (!isTyping(nowNanos)) typed.setLength(0);
		if (typed.length() == 0 && Character.isWhitespace(codepoint)) return -1;  // a leading space is not a search
		lastTyped = nowNanos;
		typed.appendCodePoint(Character.toLowerCase(codepoint));
		String query = typed.toString();
		int first = query.codePointAt(0);
		boolean repeated = query.codePoints().allMatch(c -> c == first);
		// "b", "bb", "bbb": cycle through options starting with b. "br": prefix search from the current option.
		String search = repeated ? new String(Character.toChars(first)) : query;
		boolean advance = repeated || highlighted < 0;
		int n = keys.size();
		int start = highlighted < 0 ? 0 : highlighted + (advance ? 1 : 0);
		for (int k = 0; k < n; k++) {
			int i = Math.floorMod(start + k, n);
			if (!disabled[i] && keys.get(i).startsWith(search)) {
				highlighted = i;
				return i;
			}
		}
		return -1;
	}

	/**
	 * The scroll offset that brings the span {@code [top, bottom)} fully into a view of height
	 * {@code view}, moving as little as possible from {@code scroll}, clamped to
	 * {@code [0, content - view]}.
	 */
	public static float scrollToReveal(float top, float bottom, float view, float scroll, float content) {
		float s = scroll;
		if (bottom > s + view) s = bottom - view;
		if (top < s) s = top;
		return Math.max(0f, Math.min(s, Math.max(0f, content - view)));
	}
}
