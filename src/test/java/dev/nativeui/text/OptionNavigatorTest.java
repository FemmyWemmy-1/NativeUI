package dev.nativeui.text;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OptionNavigatorTest {
	private static final long MS = 1_000_000L;

	private static OptionNavigator nav(boolean[] disabled, String... labels) {
		OptionNavigator n = new OptionNavigator();
		n.setOptions(List.of(labels), disabled);
		return n;
	}

	@Test
	void movesSkipDisabledAndStopAtTheEnds() {
		OptionNavigator n = nav(new boolean[]{true, false, true, false, false, true}, "a", "b", "c", "d", "e", "f");
		assertEquals(1, n.move(1));   // nothing highlighted: first enabled
		assertEquals(3, n.move(1));   // skips c
		assertEquals(4, n.move(5));   // clamps at the last enabled
		assertEquals(1, n.move(-1000));
		assertEquals(1, n.move(-1));
		n.highlight(-1);
		assertEquals(4, n.move(-1));  // nothing highlighted: last enabled
		assertEquals(1, n.firstEnabled());
		assertEquals(4, n.lastEnabled());
		assertFalse(n.highlight(2), "disabled options cannot be highlighted");
		assertEquals(4, n.highlighted());
	}

	@Test
	void allDisabledOrEmpty() {
		OptionNavigator n = nav(new boolean[]{true, true}, "a", "b");
		assertEquals(-1, n.move(1));
		assertEquals(-1, n.move(-1));
		OptionNavigator empty = nav(null);
		assertEquals(-1, empty.move(1));
		assertEquals(-1, empty.typeAhead('a', 0));
	}

	@Test
	void typeAheadPrefixSearch() {
		OptionNavigator n = nav(null, "Apple", "Banana", "Blueberry", "Cherry", "blackberry");
		long t = 10_000 * MS;
		assertEquals(1, n.typeAhead('b', t));
		assertEquals(2, n.typeAhead('l', t + 100 * MS));   // "bl": Blueberry
		assertEquals(4, n.typeAhead('a', t + 200 * MS));   // "bla": blackberry
		assertEquals(-1, n.typeAhead('z', t + 300 * MS));  // "blaz": no match, highlight unchanged
		assertEquals(4, n.highlighted());
		// After the timeout a new search starts.
		assertEquals(3, n.typeAhead('C', t + 2000 * MS));
	}

	@Test
	void repeatedLetterCycles() {
		OptionNavigator n = nav(new boolean[]{false, false, true, false, false}, "Bat", "Bee", "Bird", "Cat", "Bull");
		long t = 0;
		assertEquals(0, n.typeAhead('b', t));
		assertEquals(1, n.typeAhead('b', t + 100 * MS));
		assertEquals(4, n.typeAhead('b', t + 200 * MS));  // skips disabled Bird
		assertEquals(0, n.typeAhead('b', t + 300 * MS));  // wraps
		assertTrue(n.isTyping(t + 400 * MS));
		assertFalse(n.isTyping(t + 300 * MS + OptionNavigator.TYPE_AHEAD_TIMEOUT_NANOS));
	}

	@Test
	void typeAheadIgnoresLeadingSpaceButAllowsInnerSpaces() {
		OptionNavigator n = nav(null, "New Mexico", "New York", "Newark");
		assertEquals(-1, n.typeAhead(' ', 0));
		long t = 5_000 * MS;
		for (char c : "new y".toCharArray()) n.typeAhead(c, t += 50 * MS);
		assertEquals(1, n.highlighted());
	}

	@Test
	void optionsChangeClearsAStaleHighlight() {
		OptionNavigator n = nav(null, "a", "b", "c");
		n.highlight(2);
		n.setOptions(List.of("a", "b"), null);
		assertEquals(-1, n.highlighted());
		n.highlight(1);
		n.setOptions(List.of("a", "b"), new boolean[]{false, true});
		assertEquals(-1, n.highlighted());
	}

	@Test
	void scrollToReveal() {
		// view 50 of content 200
		assertEquals(0f, OptionNavigator.scrollToReveal(10, 20, 50, 0, 200));      // already visible
		assertEquals(30f, OptionNavigator.scrollToReveal(70, 80, 50, 0, 200));     // scroll down just enough
		assertEquals(40f, OptionNavigator.scrollToReveal(40, 50, 50, 100, 200));   // scroll up to its top
		assertEquals(150f, OptionNavigator.scrollToReveal(190, 200, 50, 0, 200));  // clamped at the end
		assertEquals(0f, OptionNavigator.scrollToReveal(0, 10, 50, 0, 30));        // content smaller than view
	}
}
