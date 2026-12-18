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
import dev.nativeui.text.TextEditor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.InputQuirks;
import org.lwjgl.glfw.GLFW;

import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Single-line glass text input.
 *
 * <p>It has an optional floating label that rises out of the field on focus, a placeholder, a
 * spring-animated caret, a smooth fade blink, and selection by mouse (click, shift-click, drag,
 * double-click for a word, triple-click for everything) and keyboard (shift, plus word jumps).
 * It supports clipboard, undo/redo, password masking, a length limit, an input filter and a
 * validator that turns the focus ring red. Text is drawn with a custom font ({@link TextStyle},
 * Inter by default) and scrolls horizontally to keep the caret in view.
 *
 * <pre>{@code
 * TextField name = TextField.of("Steve").label("Player name").maxLength(16)
 *         .filter(s -> s.matches("[A-Za-z0-9_]*"))
 *         .onSubmit(v -> join(v));
 * }</pre>
 *
 * <p>Keys: arrows, Home/End (Up/Down too), Ctrl/Cmd+A/C/X/V/Z/Y, Ctrl+Shift+Z, word jumps with
 * Ctrl (Option on macOS), Enter submits, Escape gives focus up, Tab moves to the next field.
 */
public class TextField extends UIComponent {
	private static final float PAD_X = 7f;
	private static final float HEIGHT = 20f, HEIGHT_LABELLED = 30f;
	private static final GlassStyle BASE = GlassStyle.CHIP.withTint(0x26FFFFFF, 0x14FFFFFF).withSheen(0.06f);
	private static final GlassStyle FOCUSED = GlassStyle.CHIP.withTint(0x36FFFFFF, 0x20FFFFFF).withSheen(0.10f);
	private static final int SHORTCUT = InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER;
	private static final int WORD = InputQuirks.REPLACE_CTRL_KEY_WITH_CMD_KEY ? GLFW.GLFW_MOD_ALT : GLFW.GLFW_MOD_CONTROL;

	private final TextEditor editor = new TextEditor();
	private String placeholder = "";
	private String label;
	private boolean password;
	private char mask = '\u2022';
	private int accent = Colors.ACCENT;
	private TextStyle textStyle = TextStyle.DEFAULT.withSize(10.5f).withColor(Colors.TEXT);
	private Predicate<String> validator;
	private Consumer<String> onChange = s -> { };
	private Consumer<String> onSubmit = s -> { };

	private final AnimatedFloat focus = AnimatedFloat.spring(0f, SpringConfig.SNAPPY);
	private final AnimatedFloat floated = AnimatedFloat.spring(0f, SpringConfig.of(300f, 28f));
	private final AnimatedFloat caretX = AnimatedFloat.spring(0f, SpringConfig.of(700f, 52f).forPixels());
	private final AnimatedFloat scroll = AnimatedFloat.spring(0f, SpringConfig.of(400f, 40f).forPixels());
	private final AnimatedFloat shake = AnimatedFloat.spring(0f, SpringConfig.of(600f, 14f).forPixels());
	private final AnimatedFloat invalid = AnimatedFloat.spring(0f, SpringConfig.SNAPPY);

	private long lastActivity = System.nanoTime();
	private boolean dragging;
	private long lastClickNanos;
	private double lastClickX;
	private int clickCount;
	private boolean caretPlaced;

	// caret positions for the current display text, rebuilt when text, style or GUI scale change
	private float[] positions = new float[1];
	private String positionsText = "";
	private TextStyle positionsStyle;
	private double positionsScale;

	public TextField() {
	}

	public static TextField of(String placeholder) {
		return new TextField().placeholder(placeholder);
	}

	// ------------------------------------------------------------------ configuration

	public String text() {
		return editor.text();
	}

	/** Sets the text (does not fire {@link #onChange}); the caret moves to the end. */
	public TextField text(String t) {
		editor.setText(t);
		refreshValidity();
		floated.to(shouldFloat() ? 1f : 0f);
		return this;
	}

	public TextField placeholder(String p) {
		this.placeholder = p == null ? "" : p;
		return this;
	}

	/** A label that sits inside the empty field and floats up above the text on focus. */
	public TextField label(String l) {
		this.label = l;
		floated.snap(shouldFloat() ? 1f : 0f);
		return this;
	}

	/** Maximum length in characters (code points). */
	public TextField maxLength(int n) {
		editor.maxLength(n);
		return this;
	}

	/** Rejects any edit whose result fails the test (the field shakes). E.g. {@code s -> s.matches("\\d*")}. */
	public TextField filter(Predicate<String> f) {
		editor.filter(f);
		return this;
	}

	/** Marks the field invalid (red ring) while the text is non-empty and fails the test. */
	public TextField validator(Predicate<String> v) {
		this.validator = v;
		refreshValidity();
		return this;
	}

	public TextField onChange(Consumer<String> c) {
		this.onChange = c == null ? s -> { } : c;
		return this;
	}

	/** Called with the text when Enter is pressed. */
	public TextField onSubmit(Consumer<String> c) {
		this.onSubmit = c == null ? s -> { } : c;
		return this;
	}

	/** Masks the text with bullets; copying and cutting are disabled. */
	public TextField password(boolean p) {
		this.password = p;
		return this;
	}

	public TextField accent(int argb) {
		this.accent = argb;
		return this;
	}

	public TextField textStyle(TextStyle s) {
		this.textStyle = s;
		return this;
	}

	public boolean isValid() {
		return validator == null || editor.text().isEmpty() || validator.test(editor.text());
	}

	public TextEditor editor() {
		return editor;
	}

	public TextField selectAll() {
		editor.selectAll();
		touch();
		return this;
	}

	// ------------------------------------------------------------------ layout

	@Override
	protected float measureWidth() {
		return 120f;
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
		floated.to(shouldFloat() ? 1f : 0f);
		if (!focused) {
			dragging = false;
			editor.moveTo(editor.cursor(), false);  // drop the selection, keep the caret
		}
		touch();
	}

	private boolean shouldFloat() {
		return label != null && (isFocusedSafe() || !editor.text().isEmpty());
	}

	private boolean isFocusedSafe() {
		return parent != null && isFocused();
	}

	// ------------------------------------------------------------------ drawing

	@Override
	protected void draw(UIRenderer r, float mouseX, float mouseY, float delta) {
		float f = focus.get();
		float bad = invalid.get();
		float a = enabled ? 1f : 0.5f;
		r.pushAlpha(a);
		r.push().translate(shake.get(), 0);

		Radii radii = Radii.all(6f);
		int ring = Colors.lerpFast(accent, Colors.DANGER, clamp01(bad));
		float ringStrength = Math.max(f, bad * 0.8f);
		if (ringStrength > 0.01f) {
			r.shadow(x, y, width, height, radii, Shadow.glow(Colors.withAlpha(ring, 0.35f * ringStrength), 8f), true);
		}
		GlassStyle style = BASE.lerp(FOCUSED, Math.max(f, hover.get() * 0.4f)).withRadius(6f);
		r.glass(x, y, width, height, radii, style);
		if (ringStrength > 0.01f) {
			r.outline(x, y, width, height, radii, 1f, Colors.withAlpha(ring, 0.9f * ringStrength), Colors.withAlpha(ring, 0.6f * ringStrength));
		}

		String display = displayText();
		float[] pos = positions(display);
		float textH = r.textHeight(textStyle);
		float innerX = x + PAD_X, innerW = Math.max(1f, width - 2 * PAD_X);
		float textY = label != null ? y + height - 5f - textH : y + (height - textH) / 2f;

		// Keep the caret in view.
		int caretCp = editor.codepointIndex(editor.cursor());
		float caretPos = pos[Math.min(caretCp, pos.length - 1)];
		float target = scroll.target();
		if (caretPos - target > innerW - 1f) target = caretPos - innerW + 1f;
		if (caretPos - target < 0f) target = caretPos;
		target = Math.max(0f, Math.min(target, Math.max(0f, pos[pos.length - 1] - innerW + 1f)));
		if (target != scroll.target()) scroll.to(target);
		if (!caretPlaced) {
			caretX.snap(caretPos);
			scroll.snap(target);
			caretPlaced = true;
		} else if (caretPos != caretX.target()) {
			caretX.to(caretPos);
		}
		float sx = scroll.get();

		drawLabel(r, textH, f);

		r.scissor(innerX - 1f, y + 1f, innerW + 2f, height - 2f);
		if (editor.hasSelection()) {
			float s0 = pos[editor.codepointIndex(editor.selectionStart())] - sx;
			float s1 = pos[editor.codepointIndex(editor.selectionEnd())] - sx;
			r.roundedRect(innerX + s0, textY - 1f, s1 - s0, textH + 2f, 2f, Colors.withAlpha(accent, 0.22f + 0.2f * f));
		}
		if (display.isEmpty()) {
			boolean showPlaceholder = label == null || floated.get() > 0.6f;
			if (showPlaceholder && !placeholder.isEmpty()) {
				float pa = label == null ? 1f : (floated.get() - 0.6f) / 0.4f;
				r.text(placeholder, innerX, textY, textStyle.withColor(Colors.mulAlpha(Colors.TEXT_MUTED, 0.8f * pa)).withoutEffects());
			}
		} else {
			r.text(display, innerX - sx, textY, enabled ? textStyle : textStyle.withColor(Colors.TEXT_DISABLED));
		}
		if (f > 0.01f && isFocusedSafe()) {
			float blink = blinkAlpha();
			if (blink > 0.01f) {
				r.roundedRect(innerX + caretX.get() - sx - 0.5f, textY - 1f, 1f, textH + 2f, 0.5f,
						Colors.withAlpha(Colors.lighten(accent, 0.2f), blink * f));
			}
		}
		r.endScissor();
		r.pop();
		r.popAlpha();
	}

	private void drawLabel(UIRenderer r, float textH, float f) {
		if (label == null) return;
		float t = floated.get();
		float restSize = textStyle.size();
		float size = restSize + (restSize * 0.76f - restSize) * t;
		TextStyle ls = textStyle.withSize(size).withoutEffects()
				.withColor(Colors.lerpFast(Colors.TEXT_MUTED, Colors.lighten(accent, 0.15f), f * t));
		float h = r.textHeight(ls);
		float restY = y + (height - h) / 2f;
		float topY = y + 4f;
		r.text(label, x + PAD_X, restY + (topY - restY) * t, ls);
	}

	private float blinkAlpha() {
		double ms = (System.nanoTime() - lastActivity) / 1e6;
		if (ms < 600) return 1f;
		// Smooth fade rather than a hard on/off blink.
		return (float) (0.5 + 0.5 * Math.cos((ms - 600) / 1100.0 * Math.PI * 2));
	}

	private String displayText() {
		String t = editor.text();
		if (!password || t.isEmpty()) return t;
		return String.valueOf(mask).repeat(editor.length());
	}

	private float[] positions(String display) {
		double gs = Minecraft.getInstance().getWindow().getGuiScale();
		if (!display.equals(positionsText) || textStyle != positionsStyle || gs != positionsScale) {
			positions = TextRenderer.caretPositions(display, textStyle);
			positionsText = display;
			positionsStyle = textStyle;
			positionsScale = gs;
		}
		return positions;
	}

	// ------------------------------------------------------------------ mouse

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;
		requestFocus();
		long now = System.nanoTime();
		boolean repeat = now - lastClickNanos < 300_000_000L && Math.abs(mx - lastClickX) < 3;
		clickCount = repeat ? clickCount % 3 + 1 : 1;
		lastClickNanos = now;
		lastClickX = mx;
		int index = indexAt(mx);
		switch (clickCount) {
			case 2 -> editor.selectWordAt(index);
			case 3 -> editor.selectAll();
			default -> {
				boolean shift = (GLFW.glfwGetKey(Minecraft.getInstance().getWindow().handle(), GLFW.GLFW_KEY_LEFT_SHIFT) == GLFW.GLFW_PRESS)
						|| (GLFW.glfwGetKey(Minecraft.getInstance().getWindow().handle(), GLFW.GLFW_KEY_RIGHT_SHIFT) == GLFW.GLFW_PRESS);
				editor.moveTo(index, shift);
				dragging = true;
			}
		}
		touch();
		return true;
	}

	@Override
	public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
		if (!dragging) return false;
		editor.moveTo(indexAt(mx), true);
		touch();
		return true;
	}

	@Override
	public boolean mouseReleased(double mx, double my, int button) {
		boolean was = dragging;
		dragging = false;
		return was;
	}

	/** Char index of the caret position nearest to a mouse x (GUI units). */
	private int indexAt(double mx) {
		float[] pos = positions(displayText());
		double local = mx - (x + PAD_X) + scroll.get();
		int best = 0;
		double bestDist = Double.MAX_VALUE;
		for (int i = 0; i < pos.length; i++) {
			double d = Math.abs(pos[i] - local);
			if (d < bestDist) {
				bestDist = d;
				best = i;
			}
		}
		return editor.charIndex(best);
	}

	// ------------------------------------------------------------------ keyboard

	@Override
	public boolean keyPressed(int key, int scancode, int mods) {
		if (!isFocusedSafe() || !enabled) return false;
		boolean shift = (mods & GLFW.GLFW_MOD_SHIFT) != 0;
		boolean shortcut = (mods & SHORTCUT) != 0;
		boolean word = (mods & WORD) != 0;
		String before = editor.text();
		boolean handled = true;
		boolean edited = false;
		switch (key) {
			case GLFW.GLFW_KEY_ESCAPE -> blur();
			case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> onSubmit.accept(editor.text());
			case GLFW.GLFW_KEY_BACKSPACE -> edited = editor.deleteBackward(word);
			case GLFW.GLFW_KEY_DELETE -> edited = editor.deleteForward(word);
			case GLFW.GLFW_KEY_LEFT -> editor.moveLeft(word, shift);
			case GLFW.GLFW_KEY_RIGHT -> editor.moveRight(word, shift);
			case GLFW.GLFW_KEY_HOME, GLFW.GLFW_KEY_UP -> editor.home(shift);
			case GLFW.GLFW_KEY_END, GLFW.GLFW_KEY_DOWN -> editor.end(shift);
			case GLFW.GLFW_KEY_A -> {
				if (shortcut) editor.selectAll();
				else handled = false;
			}
			case GLFW.GLFW_KEY_C -> {
				if (shortcut) copy();
				else handled = false;
			}
			case GLFW.GLFW_KEY_X -> {
				if (shortcut) {
					if (!password && editor.hasSelection()) {
						copy();
						edited = editor.deleteSelection();
					}
				} else handled = false;
			}
			case GLFW.GLFW_KEY_V -> {
				if (shortcut) {
					edited = editor.insert(Minecraft.getInstance().keyboardHandler.getClipboard());
					if (!edited) reject();
				} else handled = false;
			}
			case GLFW.GLFW_KEY_Z -> {
				if (shortcut) edited = shift ? editor.redo() : editor.undo();
				else handled = false;
			}
			case GLFW.GLFW_KEY_Y -> {
				if (shortcut) edited = editor.redo();
				else handled = false;
			}
			default -> handled = false;
		}
		if (handled) {
			touch();
			if (edited || !before.equals(editor.text())) changed();
		}
		return handled;
	}

	@Override
	public boolean charTyped(int codepoint, int modifiers) {
		if (!isFocusedSafe() || !enabled) return false;
		if (codepoint < 0x20 || codepoint == 0x7F) return false;
		if (editor.insert(new String(Character.toChars(codepoint)))) changed();
		else reject();
		touch();
		return true;
	}

	private void copy() {
		if (!password && editor.hasSelection()) Minecraft.getInstance().keyboardHandler.setClipboard(editor.selectedText());
	}

	private void changed() {
		refreshValidity();
		floated.to(shouldFloat() ? 1f : 0f);
		onChange.accept(editor.text());
	}

	private void refreshValidity() {
		invalid.to(isValid() ? 0f : 1f);
	}

	/** Input refused (filter or length limit): a short horizontal shake. */
	private void reject() {
		shake.impulse(shake.velocity() >= 0 ? 160f : -160f);
	}

	private void touch() {
		lastActivity = System.nanoTime();
	}

	@Override
	public void dispose() {
		super.dispose();
		focus.dispose();
		floated.dispose();
		caretX.dispose();
		scroll.dispose();
		shake.dispose();
		invalid.dispose();
	}
}
