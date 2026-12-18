package dev.nativeui.text;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextEditorTest {
	private static TextEditor with(String text) {
		TextEditor e = new TextEditor();
		e.setText(text);
		return e;
	}

	@Test
	void typingReplacesSelection() {
		TextEditor e = with("hello world");
		e.moveTo(6, false);
		e.moveTo(11, true);
		assertEquals("world", e.selectedText());
		assertTrue(e.insert("there"));
		assertEquals("hello there", e.text());
		assertEquals(11, e.cursor());
		assertFalse(e.hasSelection());
	}

	@Test
	void caretMovementAndSelection() {
		TextEditor e = with("one two  three");
		e.home(false);
		e.moveRight(true, false);
		assertEquals(4, e.cursor(), "word jump skips the word and the following space");
		e.moveRight(true, true);
		assertEquals("two  ", e.selectedText());
		e.moveLeft(false, false);
		assertEquals(4, e.cursor(), "left without shift collapses to the selection start");
		e.end(false);
		e.moveLeft(true, false);
		assertEquals(9, e.cursor());
		e.moveLeft(true, true);
		assertEquals("two  ", e.selectedText());
		e.selectAll();
		assertEquals("one two  three", e.selectedText());
	}

	@Test
	void wordDeletion() {
		TextEditor e = with("foo.bar baz");
		assertTrue(e.deleteBackward(true));
		assertEquals("foo.bar ", e.text());
		assertTrue(e.deleteBackward(true));
		assertEquals("foo.", e.text(), "punctuation is its own word class");
		e.home(false);
		assertTrue(e.deleteForward(true));
		assertEquals(".", e.text());
		assertFalse(with("").deleteBackward(false));
	}

	@Test
	void doubleClickSelectsWord() {
		TextEditor e = with("alpha beta_2, gamma");
		e.selectWordAt(8);
		assertEquals("beta_2", e.selectedText());
		e.selectWordAt(e.text().length());
		assertEquals("gamma", e.selectedText());
		e.selectWordAt(5);
		assertEquals(" ", e.selectedText());
	}

	@Test
	void surrogatePairsAreAtomic() {
		String fire = new String(Character.toChars(0x1F525));
		TextEditor e = with("a" + fire + "b");
		assertEquals(3, e.length());
		e.moveTo(2, false);  // inside the pair: snapped to its start
		assertEquals(1, e.cursor());
		e.moveRight(false, false);
		assertEquals(3, e.cursor());
		assertTrue(e.deleteBackward(false));
		assertEquals("ab", e.text());
		assertEquals(1, e.codepointIndex(1));
		e.setText(fire + fire);
		assertEquals(4, e.charIndex(2));
		assertEquals(2, e.codepointIndex(4));
	}

	@Test
	void lengthLimitAndFilter() {
		TextEditor e = new TextEditor().maxLength(5);
		assertTrue(e.insert("abcdefgh"));
		assertEquals("abcde", e.text());
		assertFalse(e.insert("x"), "full");
		e.moveTo(0, false);
		e.moveTo(2, true);
		assertTrue(e.insert("XYZ"));
		assertEquals("XYcde", e.text(), "replacing a selection frees its room");

		TextEditor digits = new TextEditor().filter(s -> s.matches("\\d*"));
		assertTrue(digits.insert("42"));
		assertFalse(digits.insert("x"));
		assertEquals("42", digits.text());
		assertFalse(digits.setText("abc"));
	}

	@Test
	void sanitizesPastedText() {
		TextEditor e = new TextEditor();
		e.insert("line one\r\nline\ttwo\u0007\u0085!");
		assertEquals("line one line two!", e.text());
		e.setText("x\uD800y");  // lone surrogate dropped
		assertEquals("xy", e.text());
	}

	@Test
	void undoRedoCoalescesTyping() {
		TextEditor e = new TextEditor();
		for (char c : "hello".toCharArray()) e.insert(String.valueOf(c));
		e.insert(" ");
		e.deleteBackward(false);
		assertEquals("hello", e.text());
		assertTrue(e.undo());
		assertEquals("hello ", e.text(), "the deletion is one step");
		assertTrue(e.undo());
		assertEquals("", e.text(), "consecutive typing is one step");
		assertFalse(e.undo());
		assertTrue(e.redo());
		assertEquals("hello ", e.text());
		e.insert("!");
		assertFalse(e.redo(), "a new edit clears redo");
	}
}
