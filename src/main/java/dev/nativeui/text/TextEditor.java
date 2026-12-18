package dev.nativeui.text;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Predicate;

/**
 * The editing model behind a single-line text field: text, caret and selection, word-wise
 * movement and deletion, a length limit, an input filter and undo/redo. It has no UI, so it is
 * reusable and unit-testable.
 *
 * <p>Positions are {@code char} indices that always sit on code point boundaries, so emoji and
 * other supplementary characters move and delete as one unit. The selection runs between the
 * {@linkplain #anchor() anchor} and the {@linkplain #cursor() cursor}.
 */
public final class TextEditor {
	private static final int UNDO_LIMIT = 100;
	private static final long COALESCE_NANOS = 800_000_000L;

	private enum Kind { NONE, TYPE, DELETE, OTHER }

	private record Snapshot(String text, int cursor, int anchor) {
	}

	private String text = "";
	private int cursor;
	private int anchor;
	private int maxLength = 256;
	private Predicate<String> filter = s -> true;
	private final Deque<Snapshot> undo = new ArrayDeque<>();
	private final Deque<Snapshot> redo = new ArrayDeque<>();
	private Kind lastKind = Kind.NONE;
	private long lastEditNanos;

	public String text() {
		return text;
	}

	public int cursor() {
		return cursor;
	}

	public int anchor() {
		return anchor;
	}

	public int selectionStart() {
		return Math.min(cursor, anchor);
	}

	public int selectionEnd() {
		return Math.max(cursor, anchor);
	}

	public boolean hasSelection() {
		return cursor != anchor;
	}

	public String selectedText() {
		return text.substring(selectionStart(), selectionEnd());
	}

	/** Length limit in code points (not chars). */
	public int maxLength() {
		return maxLength;
	}

	public TextEditor maxLength(int codepoints) {
		this.maxLength = Math.max(0, codepoints);
		if (length() > maxLength) setText(truncate(text, maxLength));
		return this;
	}

	/** Edits that would make the whole text fail this test are rejected. */
	public TextEditor filter(Predicate<String> f) {
		this.filter = f == null ? s -> true : f;
		return this;
	}

	public int length() {
		return text.codePointCount(0, text.length());
	}

	/** Replaces the text (no undo entry, caret to the end). Returns false if the filter rejects it. */
	public boolean setText(String s) {
		String clean = truncate(sanitize(s), maxLength);
		if (!filter.test(clean)) return false;
		text = clean;
		cursor = anchor = text.length();
		undo.clear();
		redo.clear();
		lastKind = Kind.NONE;
		return true;
	}

	// ------------------------------------------------------------------ editing

	/**
	 * Types or pastes {@code s} over the selection. Control characters are dropped, line breaks
	 * and tabs become spaces, and input is cut to fit the length limit.
	 *
	 * @return false if nothing changed (nothing fits, or the filter said no)
	 */
	public boolean insert(String s) {
		String clean = sanitize(s);
		int start = selectionStart(), end = selectionEnd();
		int room = maxLength - (length() - text.codePointCount(start, end));
		clean = truncate(clean, Math.max(0, room));
		if (clean.isEmpty() && start == end) return false;
		String next = text.substring(0, start) + clean + text.substring(end);
		return apply(next, start + clean.length(), Kind.TYPE);
	}

	/** Backspace: deletes the selection, else the code point (or word) before the caret. */
	public boolean deleteBackward(boolean word) {
		if (hasSelection()) return deleteSelection();
		if (cursor == 0) return false;
		int from = word ? previousWord(cursor) : text.offsetByCodePoints(cursor, -1);
		return apply(text.substring(0, from) + text.substring(cursor), from, Kind.DELETE);
	}

	/** Delete key: deletes the selection, else the code point (or word) after the caret. */
	public boolean deleteForward(boolean word) {
		if (hasSelection()) return deleteSelection();
		if (cursor == text.length()) return false;
		int to = word ? nextWord(cursor) : text.offsetByCodePoints(cursor, 1);
		return apply(text.substring(0, cursor) + text.substring(to), cursor, Kind.DELETE);
	}

	public boolean deleteSelection() {
		if (!hasSelection()) return false;
		int start = selectionStart();
		return apply(text.substring(0, start) + text.substring(selectionEnd()), start, Kind.OTHER);
	}

	private boolean apply(String next, int caret, Kind kind) {
		if (next.equals(text)) {
			cursor = anchor = caret;
			return false;
		}
		if (!filter.test(next)) return false;
		long now = System.nanoTime();
		// Consecutive keystrokes of the same kind form one undo step.
		if (kind != lastKind || kind == Kind.OTHER || now - lastEditNanos > COALESCE_NANOS) {
			push(undo, new Snapshot(text, cursor, anchor));
		}
		redo.clear();
		lastKind = kind;
		lastEditNanos = now;
		text = next;
		cursor = anchor = caret;
		return true;
	}

	public boolean undo() {
		return swap(undo, redo);
	}

	public boolean redo() {
		return swap(redo, undo);
	}

	private boolean swap(Deque<Snapshot> from, Deque<Snapshot> to) {
		Snapshot s = from.pollFirst();
		if (s == null) return false;
		push(to, new Snapshot(text, cursor, anchor));
		text = s.text;
		cursor = s.cursor;
		anchor = s.anchor;
		lastKind = Kind.NONE;
		return true;
	}

	private static void push(Deque<Snapshot> stack, Snapshot s) {
		stack.addFirst(s);
		while (stack.size() > UNDO_LIMIT) stack.removeLast();
	}

	// ------------------------------------------------------------------ caret movement

	/** Moves the caret to {@code index} (snapped to a code point boundary); keeps the anchor when selecting. */
	public void moveTo(int index, boolean select) {
		cursor = snap(index);
		if (!select) anchor = cursor;
		lastKind = Kind.NONE;
	}

	public void moveLeft(boolean word, boolean select) {
		if (hasSelection() && !select) {
			moveTo(selectionStart(), false);
		} else if (cursor > 0) {
			moveTo(word ? previousWord(cursor) : text.offsetByCodePoints(cursor, -1), select);
		}
	}

	public void moveRight(boolean word, boolean select) {
		if (hasSelection() && !select) {
			moveTo(selectionEnd(), false);
		} else if (cursor < text.length()) {
			moveTo(word ? nextWord(cursor) : text.offsetByCodePoints(cursor, 1), select);
		}
	}

	public void home(boolean select) {
		moveTo(0, select);
	}

	public void end(boolean select) {
		moveTo(text.length(), select);
	}

	public void selectAll() {
		anchor = 0;
		cursor = text.length();
	}

	/** Selects the word (or run of spaces / punctuation) around {@code index}, as a double-click does. */
	public void selectWordAt(int index) {
		int i = snap(index);
		if (text.isEmpty()) return;
		int probe = i == text.length() ? text.offsetByCodePoints(i, -1) : i;
		int cls = charClass(text.codePointAt(probe));
		int start = probe, end = probe;
		while (start > 0) {
			int prev = text.offsetByCodePoints(start, -1);
			if (charClass(text.codePointAt(prev)) != cls) break;
			start = prev;
		}
		while (end < text.length() && charClass(text.codePointAt(end)) == cls) end = text.offsetByCodePoints(end, 1);
		anchor = start;
		cursor = end;
	}

	/** Start of the word before {@code from}: skips separators, then the word. */
	public int previousWord(int from) {
		int i = snap(from);
		while (i > 0 && charClass(text.codePointBefore(i)) == SPACE) i = text.offsetByCodePoints(i, -1);
		if (i == 0) return 0;
		int cls = charClass(text.codePointBefore(i));
		while (i > 0 && charClass(text.codePointBefore(i)) == cls) i = text.offsetByCodePoints(i, -1);
		return i;
	}

	/** End of the word after {@code from}: skips the word, then trailing separators. */
	public int nextWord(int from) {
		int i = snap(from);
		int n = text.length();
		if (i < n) {
			int cls = charClass(text.codePointAt(i));
			if (cls != SPACE) {
				while (i < n && charClass(text.codePointAt(i)) == cls) i = text.offsetByCodePoints(i, 1);
			}
		}
		while (i < n && charClass(text.codePointAt(i)) == SPACE) i = text.offsetByCodePoints(i, 1);
		return i;
	}

	private static final int SPACE = 0, WORD = 1, PUNCT = 2;

	private static int charClass(int cp) {
		if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) return SPACE;
		if (Character.isLetterOrDigit(cp) || cp == '_' || Character.getType(cp) == Character.NON_SPACING_MARK) return WORD;
		return PUNCT;
	}

	private int snap(int index) {
		int i = Math.max(0, Math.min(text.length(), index));
		// Never leave the caret between the halves of a surrogate pair.
		if (i > 0 && i < text.length() && Character.isLowSurrogate(text.charAt(i)) && Character.isHighSurrogate(text.charAt(i - 1))) i--;
		return i;
	}

	// ------------------------------------------------------------------ code point <-> char index

	/** Code point index of a char index (for caret x-positions). */
	public int codepointIndex(int charIndex) {
		return text.codePointCount(0, snap(charIndex));
	}

	/** Char index of a code point index. */
	public int charIndex(int codepointIndex) {
		int n = length();
		return text.offsetByCodePoints(0, Math.max(0, Math.min(n, codepointIndex)));
	}

	// ------------------------------------------------------------------ helpers

	/** Drops control characters; line breaks and tabs become single spaces. */
	static String sanitize(String s) {
		if (s == null || s.isEmpty()) return "";
		StringBuilder b = new StringBuilder(s.length());
		s.codePoints().forEach(cp -> {
			if (cp == '\n' || cp == '\r' || cp == '\t') {
				if (b.isEmpty() || b.charAt(b.length() - 1) != ' ' || cp == '\t') b.append(' ');
			} else if (cp >= 0x20 && cp != 0x7F && !(cp >= 0x80 && cp < 0xA0) && Character.getType(cp) != Character.SURROGATE) {
				b.appendCodePoint(cp);
			}
		});
		return b.toString();
	}

	private static String truncate(String s, int codepoints) {
		if (s.codePointCount(0, s.length()) <= codepoints) return s;
		return s.substring(0, s.offsetByCodePoints(0, codepoints));
	}
}
