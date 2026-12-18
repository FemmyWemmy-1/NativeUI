package dev.nativeui.client.ui;

import dev.nativeui.anim.AnimatedFloat;
import dev.nativeui.anim.SpringConfig;
import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.GlassStyle;
import dev.nativeui.client.render.Radii;
import dev.nativeui.client.render.Shadow;
import dev.nativeui.client.render.UIRenderer;
import dev.nativeui.client.text.TextRenderer;
import dev.nativeui.client.text.TextStyle;
import dev.nativeui.text.OptionNavigator;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Glass dropdown select: a field showing the chosen option, which opens a floating list.
 *
 * <p>The list springs open from the field (upwards if there is no room below), its rows fade in
 * one after another, and a highlight pill glides between rows. The chosen option has a check mark
 * and the chevron morphs into an up arrow while the list is open. Long lists scroll, with the
 * wheel or by keyboard, and show a scrollbar. The list is a {@link Popup}, so it is drawn above
 * every other component and takes clicks before them.
 *
 * <pre>{@code
 * Dropdown<Difficulty> d = Dropdown.of(Difficulty.values())
 *         .labels(v -> v.getDisplayName().getString())
 *         .select(Difficulty.NORMAL)
 *         .onSelect(v -> setDifficulty(v));
 * }</pre>
 *
 * <p>Keys while focused: Enter, Space, Up or Down open the list. In the list: Up/Down,
 * Home/End and Page Up/Down move, Enter or Space choose, Escape closes. Typing letters jumps to
 * the matching option (when closed, it selects it straight away). Tab closes the list and moves on.
 *
 * @param <T> the option type; options are compared with {@link Objects#equals}
 */
public class Dropdown<T> extends UIComponent {
	private static final float PAD_X = 7f;
	private static final float HEIGHT = 20f, HEIGHT_LABELLED = 30f;
	private static final float ROW_H = 17f, LIST_PAD = 3f, GAP = 3f, CHEVRON_SPACE = 14f, CHECK_SPACE = 14f;
	private static final GlassStyle BASE = GlassStyle.CHIP.withTint(0x26FFFFFF, 0x14FFFFFF).withSheen(0.06f);
	private static final GlassStyle FOCUSED = GlassStyle.CHIP.withTint(0x36FFFFFF, 0x20FFFFFF).withSheen(0.10f);
	/** Opaque enough to read over anything; no backdrop blur, which would show the world through the panel below. */
	private static final GlassStyle LIST = new GlassStyle(0xF61C2130, 0xF6131722, 8f, 0x55FFFFFF, 0x14FFFFFF, 1f, 0.08f,
			new Shadow(0x90000000, 18, 0, 0, 6));

	private final List<T> options = new ArrayList<>();
	private final List<String> labels = new ArrayList<>();
	private Function<? super T, String> labeler = String::valueOf;
	private Predicate<? super T> disabled = t -> false;
	private int selected = -1;
	private String placeholder = "Select\u2026";
	private String label;
	private int maxVisible = 6;
	private int accent = Colors.ACCENT;
	private TextStyle textStyle = TextStyle.DEFAULT.withSize(10.5f).withColor(Colors.TEXT);
	private Consumer<? super T> onSelect = t -> { };

	private final OptionNavigator nav = new OptionNavigator();
	private final ListPopup popup = new ListPopup();
	private boolean expanded;

	private final AnimatedFloat focus = AnimatedFloat.spring(0f, SpringConfig.SNAPPY);
	private final AnimatedFloat open = AnimatedFloat.spring(0f, SpringConfig.of(420f, 32f));
	private final AnimatedFloat highlightY = AnimatedFloat.spring(0f, SpringConfig.of(700f, 50f).forPixels());
	private final AnimatedFloat highlightAlpha = AnimatedFloat.spring(0f, SpringConfig.SNAPPY);
	private final AnimatedFloat scroll = AnimatedFloat.spring(0f, SpringConfig.of(400f, 40f).forPixels());

	// ellipsized text of the field, cached
	private String fitSource, fitResult;
	private float fitWidth;
	private TextStyle fitStyle;

	public Dropdown() {
	}

	@SafeVarargs
	public static <T> Dropdown<T> of(T... options) {
		return new Dropdown<T>().options(Arrays.asList(options));
	}

	public static <T> Dropdown<T> of(List<? extends T> options) {
		return new Dropdown<T>().options(options);
	}

	// ------------------------------------------------------------------ configuration

	/** Replaces the options. The selection is kept if the selected option is still among them. */
	public Dropdown<T> options(List<? extends T> list) {
		T current = selected();
		options.clear();
		options.addAll(list);
		selected = current == null ? -1 : options.indexOf(current);
		refreshLabels();
		return this;
	}

	/** How options are shown (default: {@code String.valueOf}). */
	public Dropdown<T> labels(Function<? super T, String> f) {
		this.labeler = Objects.requireNonNull(f);
		refreshLabels();
		return this;
	}

	/** Options for which this is true are shown greyed out and cannot be chosen. */
	public Dropdown<T> disabledWhen(Predicate<? super T> p) {
		this.disabled = Objects.requireNonNull(p);
		refreshLabels();
		return this;
	}

	/** Selects an option without firing {@link #onSelect}; null (or an unknown option) clears the selection. */
	public Dropdown<T> select(T option) {
		selected = option == null ? -1 : options.indexOf(option);
		return this;
	}

	/** Selects by index without firing {@link #onSelect}; -1 clears the selection. */
	public Dropdown<T> selectIndex(int index) {
		selected = index >= 0 && index < options.size() ? index : -1;
		return this;
	}

	public T selected() {
		return selected >= 0 ? options.get(selected) : null;
	}

	public int selectedIndex() {
		return selected;
	}

	public List<T> options() {
		return List.copyOf(options);
	}

	/** Called when the user picks a different option. */
	public Dropdown<T> onSelect(Consumer<? super T> c) {
		this.onSelect = Objects.requireNonNull(c);
		return this;
	}

	/** Text shown while nothing is selected. */
	public Dropdown<T> placeholder(String p) {
		this.placeholder = p == null ? "" : p;
		return this;
	}

	/** A small caption above the value (makes the field taller, like a labelled {@link TextField}). */
	public Dropdown<T> label(String l) {
		this.label = l;
		return this;
	}

	/** How many rows the list shows before it scrolls (default 6). */
	public Dropdown<T> maxVisible(int rows) {
		this.maxVisible = Math.max(1, rows);
		return this;
	}

	public Dropdown<T> accent(int argb) {
		this.accent = argb;
		return this;
	}

	public Dropdown<T> textStyle(TextStyle s) {
		this.textStyle = Objects.requireNonNull(s);
		return this;
	}

	public boolean isOpen() {
		return expanded;
	}

	/** Opens the list (and focuses the dropdown). The component must be in a tree. */
	public void open() {
		if (expanded || !enabled || options.isEmpty()) return;
		requestFocus();
		expanded = true;
		open.to(1f);
		nav.highlight(nav.isEnabled(selected) ? selected : -1);
		highlightAlpha.snap(nav.highlighted() >= 0 ? 1f : 0f);
		if (nav.highlighted() >= 0) highlightY.snap(nav.highlighted() * ROW_H);
		// Start with the selected row roughly centred.
		float view = visibleRows() * ROW_H, content = options.size() * ROW_H;
		float centred = selected >= 0 ? (selected + 0.5f) * ROW_H - view / 2f : 0f;
		scroll.snap(Math.max(0f, Math.min(centred, Math.max(0f, content - view))));
		popup.lastMouseX = Float.NaN;
		showPopup();
		touchHighlight();
	}

	public void close() {
		if (!expanded) return;
		expanded = false;
		open.to(0f);
	}

	private void showPopup() {
		root().showPopup(popup);
	}

	private void refreshLabels() {
		labels.clear();
		boolean[] off = new boolean[options.size()];
		for (int i = 0; i < options.size(); i++) {
			T o = options.get(i);
			labels.add(Objects.requireNonNullElse(labeler.apply(o), ""));
			off[i] = disabled.test(o);
		}
		nav.setOptions(labels, off);
		fitSource = null;
		if (options.isEmpty()) close();
	}

	private int visibleRows() {
		return Math.max(1, Math.min(maxVisible, options.size()));
	}

	// ------------------------------------------------------------------ layout & focus

	@Override
	protected float measureWidth() {
		float widest = TextRenderer.width(placeholder, textStyle);
		for (String l : labels) widest = Math.max(widest, TextRenderer.width(l, textStyle));
		return Math.max(60f, Math.min(220f, widest + 2 * PAD_X + CHEVRON_SPACE));
	}

	@Override
	protected float measureHeight() {
		return label != null ? HEIGHT_LABELLED : HEIGHT;
	}

	@Override
	public boolean isFocusable() {
		return enabled && visible;
	}

	@Override
	protected void onFocusChanged(boolean focused) {
		focus.to(focused ? 1f : 0f);
		if (!focused) close();
	}

	private boolean isFocusedSafe() {
		return parent != null && isFocused();
	}

	// ------------------------------------------------------------------ the field

	@Override
	protected void draw(UIRenderer r, float mouseX, float mouseY, float delta) {
		float f = Math.max(focus.get(), clamp01(open.get()));
		r.pushAlpha(enabled ? 1f : 0.5f);
		Radii radii = Radii.all(6f);
		if (f > 0.01f) {
			r.shadow(x, y, width, height, radii, Shadow.glow(Colors.withAlpha(accent, 0.35f * f), 8f), true);
		}
		r.glass(x, y, width, height, radii, BASE.lerp(FOCUSED, Math.max(f, hover.get() * 0.4f) - press.get() * 0.15f).withRadius(6f));
		if (f > 0.01f) {
			r.outline(x, y, width, height, radii, 1f, Colors.withAlpha(accent, 0.9f * f), Colors.withAlpha(accent, 0.6f * f));
		}

		float textH = r.textHeight(textStyle);
		float textY = label != null ? y + height - 5f - textH : y + (height - textH) / 2f;
		if (label != null) {
			TextStyle ls = textStyle.withSize(textStyle.size() * 0.76f).withoutEffects()
					.withColor(Colors.lerpFast(Colors.TEXT_MUTED, Colors.lighten(accent, 0.15f), f));
			r.text(label, x + PAD_X, y + 4f, ls);
		}
		float maxText = width - 2 * PAD_X - CHEVRON_SPACE;
		if (selected >= 0) {
			r.text(fit(labels.get(selected), maxText), x + PAD_X, textY, enabled ? textStyle : textStyle.withColor(Colors.TEXT_DISABLED));
		} else if (!placeholder.isEmpty()) {
			r.text(fit(placeholder, maxText), x + PAD_X, textY, textStyle.withColor(Colors.mulAlpha(Colors.TEXT_MUTED, 0.8f)).withoutEffects());
		}

		// Chevron: morphs from "down" through a flat line to "up" as the list opens.
		float t = clamp01(open.get());
		float k = 1f - 2f * t;
		float cx = x + width - PAD_X - 4f, cy = textY + textH / 2f;
		int chevron = Colors.lerpFast(Colors.TEXT_MUTED, Colors.lighten(accent, 0.25f), Math.max(f, hover.get() * 0.5f));
		r.stroke(new float[]{cx - 3.5f, cy - 1.75f * k, cx, cy + 1.75f * k, cx + 3.5f, cy - 1.75f * k}, 1.4f, chevron);
		r.popAlpha();
	}

	/** Shortens text with an ellipsis to fit {@code maxWidth}; cached, since it runs every frame. */
	private String fit(String text, float maxWidth) {
		if (!text.equals(fitSource) || maxWidth != fitWidth || !textStyle.equals(fitStyle)) {
			fitSource = text;
			fitWidth = maxWidth;
			fitStyle = textStyle;
			fitResult = TextRenderer.ellipsize(text, maxWidth, textStyle);
		}
		return fitResult;
	}

	// ------------------------------------------------------------------ input on the field

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;
		press.from(1f, 0f);
		if (expanded) {
			close();
		} else {
			open();
			playClick();
		}
		return true;
	}

	@Override
	public boolean keyPressed(int key, int scancode, int mods) {
		if (!isFocusedSafe() || !enabled) return false;
		long now = System.nanoTime();
		if (!expanded) {
			switch (key) {
				case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_UP -> {
					open();
					return true;
				}
				case GLFW.GLFW_KEY_SPACE -> {
					if (nav.isTyping(now)) return false;  // part of a type-ahead search: charTyped gets it
					open();
					return true;
				}
				case GLFW.GLFW_KEY_ESCAPE -> {
					blur();
					return true;
				}
				default -> {
					return false;
				}
			}
		}
		int page = Math.max(1, visibleRows() - 1);
		switch (key) {
			case GLFW.GLFW_KEY_DOWN -> nav.move(1);
			case GLFW.GLFW_KEY_UP -> nav.move(-1);
			case GLFW.GLFW_KEY_PAGE_DOWN -> nav.move(page);
			case GLFW.GLFW_KEY_PAGE_UP -> nav.move(-page);
			case GLFW.GLFW_KEY_HOME -> nav.highlight(nav.firstEnabled());
			case GLFW.GLFW_KEY_END -> nav.highlight(nav.lastEnabled());
			case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> chooseHighlighted();
			case GLFW.GLFW_KEY_SPACE -> {
				if (nav.isTyping(now)) return false;
				chooseHighlighted();
			}
			case GLFW.GLFW_KEY_ESCAPE -> close();
			case GLFW.GLFW_KEY_TAB -> {
				close();
				return false;  // let the root move focus
			}
			default -> {
				return false;
			}
		}
		touchHighlight();
		revealHighlight();
		return true;
	}

	@Override
	public boolean charTyped(int codepoint, int modifiers) {
		if (!isFocusedSafe() || !enabled || codepoint < 0x20 || codepoint == 0x7F) return false;
		int match = nav.typeAhead(codepoint, System.nanoTime());
		if (match < 0) return codepoint != ' ';
		if (expanded) {
			touchHighlight();
			revealHighlight();
		} else {
			choose(match, false);
		}
		return true;
	}

	private void chooseHighlighted() {
		if (nav.highlighted() >= 0) choose(nav.highlighted(), true);
		else close();
	}

	private void choose(int index, boolean closeList) {
		if (!nav.isEnabled(index)) return;
		boolean changed = index != selected;
		selected = index;
		if (closeList) close();
		if (changed) onSelect.accept(options.get(index));
	}

	private void touchHighlight() {
		int h = nav.highlighted();
		highlightAlpha.to(h >= 0 ? 1f : 0f);
		if (h >= 0) {
			if (highlightAlpha.get() < 0.05f) highlightY.snap(h * ROW_H);  // appear in place rather than slide in
			else highlightY.to(h * ROW_H);
		}
	}

	private void revealHighlight() {
		int h = nav.highlighted();
		if (h < 0) return;
		float view = visibleRows() * ROW_H, content = options.size() * ROW_H;
		scroll.to(OptionNavigator.scrollToReveal(h * ROW_H, (h + 1) * ROW_H, view, scroll.target(), content));
	}

	@Override
	public void dispose() {
		super.dispose();
		if (popup.isShown()) popup.host().removePopup(popup);
		focus.dispose();
		open.dispose();
		highlightY.dispose();
		highlightAlpha.dispose();
		scroll.dispose();
	}

	// ------------------------------------------------------------------ the list

	private final class ListPopup extends Popup {
		float lx, ly, lw, lh;
		boolean above;
		float lastMouseX = Float.NaN, lastMouseY;
		boolean hoverDirty;
		boolean draggingBar;
		float dragOffset;

		private void place() {
			int rows = visibleRows();
			float widest = 0f;
			for (String l : labels) widest = Math.max(widest, TextRenderer.width(l, textStyle));
			var window = Minecraft.getInstance().getWindow();
			float screenW = window.getGuiScaledWidth(), screenH = window.getGuiScaledHeight();
			lw = Math.min(Math.max(width, widest + 2 * PAD_X + CHECK_SPACE + (options.size() > rows ? 4f : 0f)), screenW - 8f);
			lh = rows * ROW_H + 2 * LIST_PAD;
			lx = Math.max(4f, Math.min(x, screenW - lw - 4f));
			float below = y + height + GAP;
			above = below + lh > screenH - 4f && y - GAP - lh >= 4f;
			ly = above ? y - GAP - lh : below;
		}

		private float viewH() {
			return visibleRows() * ROW_H;
		}

		private float contentH() {
			return options.size() * ROW_H;
		}

		private float maxScroll() {
			return Math.max(0f, contentH() - viewH());
		}

		private boolean scrollable() {
			return options.size() > visibleRows();
		}

		/** Option index under a point, or -1. */
		private int rowAt(double mx, double my) {
			float top = ly + LIST_PAD;
			if (mx < lx + LIST_PAD || mx >= lx + lw - LIST_PAD || my < top || my >= top + viewH()) return -1;
			int i = (int) Math.floor((my - top + scroll.get()) / ROW_H);
			return i >= 0 && i < options.size() ? i : -1;
		}

		private float barX() {
			return lx + lw - LIST_PAD - 2.5f;
		}

		private float barH() {
			return Math.max(12f, viewH() * viewH() / contentH());
		}

		private float barY() {
			float m = maxScroll();
			return ly + LIST_PAD + (m <= 0f ? 0f : scroll.get() / m * (viewH() - barH()));
		}

		private boolean overBar(double mx, double my) {
			return scrollable() && mx >= barX() - 3f && mx < lx + lw && my >= ly + LIST_PAD && my < ly + LIST_PAD + viewH();
		}

		@Override
		public void render(UIRenderer r, float mouseX, float mouseY, float delta) {
			place();
			float p = open.get();
			float a = clamp01(p * 1.25f);
			if (a <= 0.003f) return;

			// Mouse hover moves the highlight, but only when the mouse actually moves, so it does
			// not fight the keyboard.
			if (expanded && !draggingBar && (hoverDirty || mouseX != lastMouseX || mouseY != lastMouseY)) {
				if (scroll.isSettled()) hoverDirty = false;  // after a wheel scroll, follow the content until it stops
				if (!Float.isNaN(lastMouseX)) {
					int row = rowAt(mouseX, mouseY);
					if (row >= 0 && nav.isEnabled(row) && nav.highlight(row)) touchHighlight();
				}
				lastMouseX = mouseX;
				lastMouseY = mouseY;
			}

			float s = 0.94f + 0.06f * Math.min(1f, p);
			float pivotY = above ? ly + lh : ly;
			r.push().scale(s, lx + lw / 2f, pivotY);
			r.translate(0f, (1f - Math.min(1f, p)) * (above ? 5f : -5f));
			r.pushAlpha(a);

			Radii radii = Radii.all(8f);
			r.glass(lx, ly, lw, lh, radii, LIST);

			float top = ly + LIST_PAD, view = viewH(), sc = scroll.get();
			float inX = lx + LIST_PAD, inW = lw - 2 * LIST_PAD - (scrollable() ? 5f : 0f);
			r.scissor(lx + 1f, top, lw - 2f, view);

			float ha = highlightAlpha.get();
			if (ha > 0.01f) {
				float hy = top + highlightY.get() - sc;
				r.roundedRect(inX, hy, inW, ROW_H, Radii.all(5f), Colors.withAlpha(accent, 0.34f * ha),
						Colors.withAlpha(Colors.darken(accent, 0.08f), 0.26f * ha));
			}

			float textH = r.textHeight(textStyle);
			int first = Math.max(0, (int) Math.floor(sc / ROW_H));
			int last = Math.min(options.size() - 1, (int) Math.ceil((sc + view) / ROW_H));
			for (int i = first; i <= last; i++) {
				float rowY = top + i * ROW_H - sc;
				// Rows fade in one after another as the list opens.
				float stagger = clamp01(p * 2.2f - (i - first) * 0.12f);
				if (stagger <= 0.01f) continue;
				boolean off = !nav.isEnabled(i);
				boolean lit = i == nav.highlighted();
				int color = off ? Colors.TEXT_DISABLED : (lit ? Colors.WHITE : Colors.lerpFast(Colors.TEXT_MUTED, Colors.TEXT, 0.55f));
				if (i == selected && !off) color = Colors.WHITE;
				r.pushAlpha(stagger);
				float shift = (1f - stagger) * 4f;
				r.text(labels.get(i), inX + PAD_X - LIST_PAD + shift, rowY + (ROW_H - textH) / 2f, textStyle.withColor(color));
				if (i == selected) {
					float cx = inX + inW - 9f, cy = rowY + ROW_H / 2f;
					r.stroke(new float[]{cx - 3f, cy + 0.1f, cx - 0.9f, cy + 2.2f, cx + 3.2f, cy - 2.4f}, 1.4f,
							Colors.lighten(accent, 0.25f));
				}
				r.popAlpha();
			}
			r.endScissor();

			if (scrollable()) {
				boolean overList = isMouseOver(mouseX, mouseY);
				float barA = draggingBar ? 0.7f : (overBar(mouseX, mouseY) ? 0.55f : (overList ? 0.35f : 0.2f));
				r.roundedRect(barX(), barY(), 2.5f, barH(), 1.25f, Colors.withAlpha(Colors.WHITE, barA));
			}
			r.popAlpha();
			r.pop();
		}

		@Override
		public boolean isMouseOver(double mx, double my) {
			return expanded && mx >= lx && mx < lx + lw && my >= ly && my < ly + lh;
		}

		@Override
		public boolean isFinished() {
			return !expanded && open.get() < 0.02f;
		}

		@Override
		public boolean mouseClicked(double mx, double my, int button) {
			if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return true;
			if (overBar(mx, my)) {
				draggingBar = true;
				float by = barY();
				dragOffset = (my >= by && my < by + barH()) ? (float) my - by : barH() / 2f;
				dragBar(my);
				return true;
			}
			int row = rowAt(mx, my);
			if (row >= 0 && nav.isEnabled(row)) {
				playClick();
				choose(row, true);
			}
			return true;
		}

		@Override
		public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
			if (!draggingBar) return false;
			dragBar(my);
			return true;
		}

		private void dragBar(double my) {
			float track = viewH() - barH();
			float t = track <= 0f ? 0f : (float) (my - dragOffset - (ly + LIST_PAD)) / track;
			scroll.snap(clamp01(t) * maxScroll());
		}

		@Override
		public boolean mouseReleased(double mx, double my, int button) {
			boolean was = draggingBar;
			draggingBar = false;
			return was;
		}

		@Override
		public boolean clickedOutside(double mx, double my, int button) {
			if (!expanded) return false;
			if (Dropdown.this.isMouseOver(mx, my)) return false;  // the field toggles the list itself
			close();
			return true;
		}

		@Override
		public boolean mouseScrolled(double mx, double my, double sx, double sy) {
			if (scrollable()) {
				float target = scroll.target() - (float) sy * ROW_H * 1.5f;
				scroll.to(Math.max(0f, Math.min(target, maxScroll())));
				hoverDirty = true;  // the content moves under the mouse
			}
			return true;
		}

		@Override
		protected void onRemoved() {
			draggingBar = false;
		}
	}
}
