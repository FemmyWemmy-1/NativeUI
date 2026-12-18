package dev.nativeui.client.ui;

import dev.nativeui.anim.AnimatedFloat;
import dev.nativeui.anim.SpringConfig;
import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.GlassStyle;
import dev.nativeui.client.render.Radii;
import dev.nativeui.client.render.UIRenderer;
import dev.nativeui.client.text.TextRenderer;
import dev.nativeui.client.text.TextStyle;
import dev.nativeui.text.OptionNavigator;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * A floating glass menu, usually opened by right-clicking a component
 * ({@link UIComponent#contextMenu}).
 *
 * <pre>{@code
 * panel.contextMenu(() -> ContextMenu.create()
 *         .header("Edit")
 *         .item("Copy", "Ctrl+C", this::copy)
 *         .item(ContextMenu.Item.of("Paste").shortcut("Ctrl+V").enabled(canPaste).onClick(this::paste))
 *         .separator()
 *         .check("Show grid", grid, v -> grid = v)
 *         .submenu("Sort by", sub -> sub.item("Name", this::sortByName).item("Date", this::sortByDate))
 *         .separator()
 *         .danger("Delete", this::delete));
 * }</pre>
 *
 * <p>The menu springs open from the corner at the cursor and flips to stay on screen. Rows
 * fade in one after another and a highlight pill glides between them. Items can have a
 * shortcut hint, a check mark, a submenu (opened by hovering, clicking or the Right key), be
 * disabled, or be styled as dangerous. Clicking outside closes the menu without reaching what
 * is underneath (a right-click there opens that spot's menu instead).
 *
 * <p>Keys: Up/Down, Home/End, Enter or Space to choose, Right to open a submenu, Left or Escape
 * to close one level, and letters to jump to an item. While a menu is open it takes all keys.
 */
public final class ContextMenu extends Popup {
	private static final float ROW_H = 18f, HEADER_H = 16f, SEPARATOR_H = 7f, PAD = 4f, PAD_X = 8f;
	private static final float CHECK_GUTTER = 13f, SUBMENU_SPACE = 12f, SHORTCUT_GAP = 18f;
	private static final long SUBMENU_OPEN_NANOS = 180_000_000L, SUBMENU_CLOSE_NANOS = 280_000_000L;

	/** One row of a menu. Build with {@link #of} and the fluent setters. */
	public static final class Item {
		private final String label;
		private String shortcut;
		private Runnable action;
		private boolean enabled = true;
		private boolean danger;
		private Boolean checked;
		private Consumer<Boolean> onToggle;
		private ContextMenu submenu;

		private Item(String label) {
			this.label = Objects.requireNonNull(label);
		}

		public static Item of(String label) {
			return new Item(label);
		}

		/** Hint text shown on the right, e.g. "Ctrl+C". Display only: bind the keys yourself. */
		public Item shortcut(String s) {
			this.shortcut = s;
			return this;
		}

		public Item onClick(Runnable r) {
			this.action = r;
			return this;
		}

		public Item enabled(boolean e) {
			this.enabled = e;
			return this;
		}

		/** Red text and highlight, for destructive actions. */
		public Item danger() {
			this.danger = true;
			return this;
		}

		/** A check mark item; choosing it calls {@code onToggle} with the new state. */
		public Item checked(boolean state, Consumer<Boolean> onToggle) {
			this.checked = state;
			this.onToggle = onToggle;
			return this;
		}

		public Item submenu(ContextMenu menu) {
			this.submenu = menu;
			return this;
		}
	}

	private enum Kind { ITEM, HEADER, SEPARATOR }

	private record Row(Kind kind, String text, Item item) {
	}

	private final List<Row> rows = new ArrayList<>();
	private int accent = Colors.ACCENT;
	private TextStyle textStyle = TextStyle.DEFAULT.withSize(10f).withColor(Colors.TEXT);
	private float minWidth = 120f;

	// state while shown
	private ContextMenu parentMenu;
	private int anchorRow = -1;  // row of the parent that opened this submenu
	private ContextMenu child;
	private boolean closing;
	private float mx0, my0, mw, mh;  // placement
	private float pivotX, pivotY;
	private float[] rowTop = new float[0];
	private float labelX, shortcutRight;
	private final OptionNavigator nav = new OptionNavigator();
	private final AnimatedFloat open = AnimatedFloat.spring(0f, SpringConfig.of(520f, 36f));
	private final AnimatedFloat highlightY = AnimatedFloat.spring(0f, SpringConfig.of(700f, 50f).forPixels());
	private final AnimatedFloat highlightAlpha = AnimatedFloat.spring(0f, SpringConfig.SNAPPY);
	private float lastMouseX = Float.NaN, lastMouseY;
	private int pendingRow = -1;
	private long pendingSince;

	private ContextMenu() {
	}

	public static ContextMenu create() {
		return new ContextMenu();
	}

	// ------------------------------------------------------------------ building

	public ContextMenu item(String label, Runnable action) {
		return add(Item.of(label).onClick(action));
	}

	public ContextMenu item(String label, String shortcut, Runnable action) {
		return add(Item.of(label).shortcut(shortcut).onClick(action));
	}

	public ContextMenu add(Item item) {
		rows.add(new Row(Kind.ITEM, item.label, item));
		return this;
	}

	public ContextMenu check(String label, boolean checked, Consumer<Boolean> onToggle) {
		return add(Item.of(label).checked(checked, onToggle));
	}

	public ContextMenu danger(String label, Runnable action) {
		return add(Item.of(label).danger().onClick(action));
	}

	public ContextMenu submenu(String label, ContextMenu menu) {
		return add(Item.of(label).submenu(menu));
	}

	/** Adds a submenu filled in by {@code builder}. */
	public ContextMenu submenu(String label, Consumer<ContextMenu> builder) {
		ContextMenu sub = new ContextMenu().accent(accent).textStyle(textStyle);
		builder.accept(sub);
		return submenu(label, sub);
	}

	/** A small non-clickable caption. */
	public ContextMenu header(String text) {
		rows.add(new Row(Kind.HEADER, text, null));
		return this;
	}

	public ContextMenu separator() {
		if (!rows.isEmpty() && rows.get(rows.size() - 1).kind != Kind.SEPARATOR) rows.add(new Row(Kind.SEPARATOR, "", null));
		return this;
	}

	public ContextMenu accent(int argb) {
		this.accent = argb;
		return this;
	}

	public ContextMenu textStyle(TextStyle s) {
		this.textStyle = Objects.requireNonNull(s);
		return this;
	}

	public ContextMenu minWidth(float w) {
		this.minWidth = Math.max(0f, w);
		return this;
	}

	// ------------------------------------------------------------------ showing

	/**
	 * Shows the menu with its corner at ({@code x}, {@code y}) in the tree of {@code anchor}. From
	 * the keyboard, the first item starts highlighted.
	 */
	public void show(UIComponent anchor, float x, float y, boolean fromKeyboard) {
		if (rows.isEmpty()) return;
		measure();
		var window = Minecraft.getInstance().getWindow();
		float screenW = window.getGuiScaledWidth(), screenH = window.getGuiScaledHeight();
		boolean flipX = x + mw > screenW - 4f, flipY = y + mh > screenH - 4f;
		mx0 = flipX ? x - mw : x;
		my0 = flipY ? y - mh : y;
		mx0 = Math.max(4f, Math.min(mx0, screenW - mw - 4f));
		my0 = Math.max(4f, Math.min(my0, screenH - mh - 4f));
		pivotX = flipX ? mx0 + mw : mx0;
		pivotY = flipY ? my0 + mh : my0;
		present(anchor.root(), fromKeyboard);
	}

	public void show(UIComponent anchor, float x, float y) {
		show(anchor, x, y, false);
	}

	private void present(UIContainer root, boolean fromKeyboard) {
		closing = false;
		child = null;
		pendingRow = -1;
		lastMouseX = Float.NaN;
		open.snap(0f).to(1f);
		nav.highlight(-1);
		highlightAlpha.snap(0f);
		if (fromKeyboard) {
			nav.move(1);
			touchHighlight();
		}
		root.showPopup(this);
	}

	/** Whether the menu is showing and not closing. */
	public boolean isOpen() {
		return isShown() && !closing;
	}

	/** Closes this menu and any submenu (but not the menu that opened it). */
	public void closeLevel() {
		if (closing) return;
		closing = true;
		open.to(0f);
		if (child != null) child.closeLevel();
	}

	/** Closes the whole menu, submenus and parents included. */
	public void close() {
		ContextMenu top = this;
		while (top.parentMenu != null && top.parentMenu.isOpen()) top = top.parentMenu;
		top.closeLevel();
	}

	private void measure() {
		boolean anyCheck = false, anySub = false;
		float label = 0f, shortcut = 0f;
		TextStyle small = shortcutStyle();
		boolean[] off = new boolean[rows.size()];
		List<String> keys = new ArrayList<>();
		rowTop = new float[rows.size() + 1];
		float y = PAD;
		for (int i = 0; i < rows.size(); i++) {
			Row r = rows.get(i);
			rowTop[i] = y;
			keys.add(r.text);
			switch (r.kind) {
				case ITEM -> {
					Item it = r.item;
					anyCheck |= it.checked != null;
					anySub |= it.submenu != null;
					label = Math.max(label, TextRenderer.width(it.label, textStyle));
					if (it.shortcut != null) shortcut = Math.max(shortcut, TextRenderer.width(it.shortcut, small));
					off[i] = !it.enabled;
					y += ROW_H;
				}
				case HEADER -> {
					label = Math.max(label, TextRenderer.width(r.text, headerStyle()));
					off[i] = true;
					y += HEADER_H;
				}
				case SEPARATOR -> {
					off[i] = true;
					y += SEPARATOR_H;
				}
			}
		}
		rowTop[rows.size()] = y;
		nav.setOptions(keys, off);
		labelX = PAD + PAD_X + (anyCheck ? CHECK_GUTTER : 0f);
		float right = (shortcut > 0f ? SHORTCUT_GAP + shortcut : 0f) + (anySub ? SUBMENU_SPACE : 0f);
		mw = Math.max(minWidth, labelX + label + right + PAD_X + PAD);
		mh = y + PAD;
		shortcutRight = mw - PAD - PAD_X - (anySub ? SUBMENU_SPACE : 0f);
	}

	private TextStyle shortcutStyle() {
		return textStyle.withSize(textStyle.size() * 0.86f).withColor(Colors.TEXT_MUTED).withoutEffects();
	}

	private TextStyle headerStyle() {
		return textStyle.withSize(textStyle.size() * 0.8f).withColor(Colors.TEXT_MUTED).withTracking(0.4f).withoutEffects();
	}

	private float rowHeight(int i) {
		return rowTop[i + 1] - rowTop[i];
	}

	/** Item row under a point (any kind), or -1. */
	private int rowAt(double x, double y) {
		if (x < mx0 + PAD || x >= mx0 + mw - PAD) return -1;
		float local = (float) (y - my0);
		for (int i = 0; i < rows.size(); i++) {
			if (local >= rowTop[i] && local < rowTop[i + 1]) return i;
		}
		return -1;
	}

	private boolean chainContains(double x, double y) {
		for (ContextMenu m = child; m != null; m = m.child) {
			if (m.isMouseOver(x, y)) return true;
		}
		return false;
	}

	// ------------------------------------------------------------------ drawing

	@Override
	public void render(UIRenderer r, float mouseX, float mouseY, float delta) {
		float p = open.get();
		float a = clamp01(p * 1.3f);
		if (a <= 0.003f) return;
		if (!closing) {
			trackMouse(mouseX, mouseY);
			runSubmenuTimer();
		}

		float s = 0.9f + 0.1f * Math.min(1f, p);
		r.push().scale(s, pivotX, pivotY);
		r.pushAlpha(a);
		r.glass(mx0, my0, mw, mh, Radii.all(8f), GlassStyle.MENU);

		float inX = mx0 + PAD, inW = mw - 2 * PAD;
		int h = nav.highlighted();
		float ha = highlightAlpha.get();
		if (ha > 0.01f && h >= 0) {
			boolean danger = rows.get(h).item != null && rows.get(h).item.danger;
			int c = danger ? Colors.DANGER : accent;
			r.roundedRect(inX, my0 + highlightY.get(), inW, ROW_H, Radii.all(5f), Colors.withAlpha(c, 0.36f * ha),
					Colors.withAlpha(Colors.darken(c, 0.08f), 0.28f * ha));
		}

		TextStyle small = shortcutStyle();
		float textH = TextRenderer.lineHeight(textStyle);
		for (int i = 0; i < rows.size(); i++) {
			Row row = rows.get(i);
			float y = my0 + rowTop[i];
			float stagger = clamp01(p * 2.4f - i * 0.07f);
			if (stagger <= 0.01f) continue;
			r.pushAlpha(stagger);
			float shift = (1f - stagger) * 4f;
			switch (row.kind) {
				case SEPARATOR -> r.rect(inX + 4f, y + SEPARATOR_H / 2f - 0.5f, inW - 8f, 1f, 0x1FFFFFFF);
				case HEADER -> {
					TextStyle hs = headerStyle();
					r.text(row.text, mx0 + PAD + PAD_X + shift, y + (HEADER_H - TextRenderer.lineHeight(hs)) / 2f + 1f, hs);
				}
				case ITEM -> drawItem(r, row.item, i, y, textH, small, shift);
			}
			r.popAlpha();
		}
		r.popAlpha();
		r.pop();
	}

	private void drawItem(UIRenderer r, Item it, int i, float y, float textH, TextStyle small, float shift) {
		boolean lit = i == nav.highlighted();
		int color = !it.enabled ? Colors.TEXT_DISABLED : it.danger ? (lit ? Colors.WHITE : Colors.DANGER) : (lit ? Colors.WHITE : Colors.TEXT);
		float ty = y + (ROW_H - textH) / 2f;
		r.text(it.label, mx0 + labelX + shift, ty, textStyle.withColor(color));
		if (it.shortcut != null) {
			float w = TextRenderer.width(it.shortcut, small);
			float sty = y + (ROW_H - TextRenderer.lineHeight(small)) / 2f;
			r.text(it.shortcut, mx0 + shortcutRight - w, sty, lit && it.enabled ? small.withColor(Colors.lerpFast(Colors.TEXT_MUTED, Colors.WHITE, 0.6f)) : small);
		}
		int mark = it.enabled ? (lit ? Colors.WHITE : Colors.lighten(accent, 0.25f)) : Colors.TEXT_DISABLED;
		float cy = y + ROW_H / 2f;
		if (Boolean.TRUE.equals(it.checked)) {
			float cx = mx0 + PAD + PAD_X + 3.5f;
			r.stroke(new float[]{cx - 3f, cy + 0.1f, cx - 0.9f, cy + 2.2f, cx + 3.2f, cy - 2.4f}, 1.4f, mark);
		}
		if (it.submenu != null) {
			float cx = mx0 + mw - PAD - PAD_X - 2f;
			int chev = it.enabled ? (lit ? Colors.WHITE : Colors.TEXT_MUTED) : Colors.TEXT_DISABLED;
			r.stroke(new float[]{cx - 1.5f, cy - 3f, cx + 1.5f, cy, cx - 1.5f, cy + 3f}, 1.3f, chev);
		}
	}

	private void trackMouse(float mouseX, float mouseY) {
		boolean moved = mouseX != lastMouseX || mouseY != lastMouseY;
		boolean first = Float.isNaN(lastMouseX);
		lastMouseX = mouseX;
		lastMouseY = mouseY;
		if (!moved || first) return;
		if (chainContains(mouseX, mouseY)) {
			// Reached the open submenu (perhaps across other rows): keep it and its row lit.
			pendingRow = -1;
			if (child != null && nav.highlight(child.anchorRow)) touchHighlight();
			return;
		}
		int row = isMouseOver(mouseX, mouseY) ? rowAt(mouseX, mouseY) : -1;
		if (row >= 0 && nav.isEnabled(row)) {
			if (nav.highlight(row)) touchHighlight();
			Item it = rows.get(row).item;
			if (child != null && child.anchorRow == row) {
				pendingRow = -1;  // back on the row whose submenu is open
			} else if (it.submenu != null || child != null) {
				schedule(row);  // open this submenu, or close the other one, after a moment
			}
		} else if (child == null || child.closing) {
			if (nav.highlight(-1)) touchHighlight();
			pendingRow = -1;
		}
	}

	private void schedule(int row) {
		if (pendingRow != row) {
			pendingRow = row;
			pendingSince = System.nanoTime();
		}
	}

	private void runSubmenuTimer() {
		if (pendingRow < 0) return;
		long waited = System.nanoTime() - pendingSince;
		Item it = rows.get(pendingRow).item;
		long needed = (child != null && child.isOpen()) ? SUBMENU_CLOSE_NANOS : SUBMENU_OPEN_NANOS;
		if (waited < needed) return;
		int row = pendingRow;
		pendingRow = -1;
		if (nav.highlighted() != row) return;
		if (child != null) {
			child.closeLevel();
			child = null;
		}
		if (it != null && it.submenu != null && it.enabled) openSubmenu(row, false);
	}

	private void openSubmenu(int row, boolean fromKeyboard) {
		Item it = rows.get(row).item;
		if (it == null || it.submenu == null || !it.enabled || host == null) return;
		if (child != null && child.anchorRow == row && child.isOpen()) {
			if (fromKeyboard && child.nav.highlighted() < 0) {
				child.nav.move(1);
				child.touchHighlight();
			}
			return;
		}
		if (child != null) child.closeLevel();
		ContextMenu sub = it.submenu;
		sub.accent = sub.accent == Colors.ACCENT ? accent : sub.accent;
		sub.parentMenu = this;
		sub.anchorRow = row;
		sub.measure();
		var window = Minecraft.getInstance().getWindow();
		float screenW = window.getGuiScaledWidth(), screenH = window.getGuiScaledHeight();
		float right = mx0 + mw - 3f;
		boolean flipX = right + sub.mw > screenW - 4f;
		sub.mx0 = flipX ? mx0 - sub.mw + 3f : right;
		sub.mx0 = Math.max(4f, Math.min(sub.mx0, screenW - sub.mw - 4f));
		sub.my0 = Math.max(4f, Math.min(my0 + rowTop[row] - PAD, screenH - sub.mh - 4f));
		sub.pivotX = flipX ? sub.mx0 + sub.mw : sub.mx0;
		sub.pivotY = sub.my0 + PAD + ROW_H / 2f;
		if (sub.isShown()) host.removePopup(sub);  // reopened while still fading out
		child = sub;
		sub.present(host, fromKeyboard);
	}

	private void touchHighlight() {
		int h = nav.highlighted();
		highlightAlpha.to(h >= 0 ? 1f : 0f);
		if (h >= 0) {
			float target = rowTop[h];
			if (highlightAlpha.get() < 0.05f) highlightY.snap(target);
			else highlightY.to(target);
		}
	}

	// ------------------------------------------------------------------ input

	private void activate(int row) {
		Row r = rows.get(row);
		if (r.item == null || !r.item.enabled) return;
		Item it = r.item;
		if (it.submenu != null) {
			openSubmenu(row, true);
			return;
		}
		UIComponent.playClick();
		close();
		if (it.checked != null) {
			it.checked = !it.checked;
			if (it.onToggle != null) it.onToggle.accept(it.checked);
		}
		if (it.action != null) it.action.run();
	}

	@Override
	public boolean isMouseOver(double x, double y) {
		return !closing && x >= mx0 && x < mx0 + mw && y >= my0 && y < my0 + mh;
	}

	@Override
	public boolean isFinished() {
		return closing && open.get() < 0.02f;
	}

	@Override
	public boolean mouseClicked(double x, double y, int button) {
		int row = rowAt(x, y);
		if (row < 0 || !nav.isEnabled(row)) return true;
		if (nav.highlight(row)) touchHighlight();
		Item it = rows.get(row).item;
		if (it.submenu != null) {
			pendingRow = -1;
			openSubmenu(row, false);
		} else if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT || button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
			activate(row);
		}
		return true;
	}

	@Override
	public boolean clickedOutside(double x, double y, int button) {
		if (closing) return false;
		closeLevel();
		// A right-click elsewhere goes through, so it can open the menu of what is under it.
		return button != GLFW.GLFW_MOUSE_BUTTON_RIGHT;
	}

	@Override
	public boolean keyPressed(int key, int scancode, int mods) {
		if (closing) return false;
		if (child != null && child.isOpen()) return false;  // the submenu (above us) has the keys
		int h = nav.highlighted();
		switch (key) {
			case GLFW.GLFW_KEY_DOWN -> nav.move(1);
			case GLFW.GLFW_KEY_UP -> nav.move(-1);
			case GLFW.GLFW_KEY_HOME, GLFW.GLFW_KEY_PAGE_UP -> nav.highlight(nav.firstEnabled());
			case GLFW.GLFW_KEY_END, GLFW.GLFW_KEY_PAGE_DOWN -> nav.highlight(nav.lastEnabled());
			case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
				if (h >= 0) activate(h);
			}
			case GLFW.GLFW_KEY_SPACE -> {
				if (nav.isTyping(System.nanoTime())) return false;  // part of a type-ahead search
				if (h >= 0) activate(h);
			}
			case GLFW.GLFW_KEY_RIGHT -> {
				if (h >= 0 && rows.get(h).item != null && rows.get(h).item.submenu != null) openSubmenu(h, true);
			}
			case GLFW.GLFW_KEY_LEFT -> {
				if (parentMenu != null) closeLevel();
			}
			case GLFW.GLFW_KEY_ESCAPE -> {
				if (parentMenu != null) closeLevel();
				else close();
			}
			case GLFW.GLFW_KEY_TAB -> close();
			default -> {
				return true;  // the menu is modal for keys
			}
		}
		if (nav.highlighted() != h) touchHighlight();
		return true;
	}

	@Override
	public boolean charTyped(int codepoint, int modifiers) {
		if (closing || (child != null && child.isOpen())) return false;
		if (codepoint < 0x20) return true;
		if (nav.typeAhead(codepoint, System.nanoTime()) >= 0) touchHighlight();
		return true;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double sx, double sy) {
		return true;
	}

	@Override
	protected void onRemoved() {
		if (parentMenu != null && parentMenu.child == this) parentMenu.child = null;
		pendingRow = -1;
	}

	private static float clamp01(float v) {
		return v < 0f ? 0f : (v > 1f ? 1f : v);
	}
}
