package dev.nativeui.client.ui;

import dev.nativeui.anim.AnimatedFloat;
import dev.nativeui.anim.SpringConfig;
import dev.nativeui.client.render.UIRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

import java.util.function.Supplier;

/**
 * Base class of every NativeUI widget.
 *
 * <p>Bounds ({@link #x()}, {@link #y()}, {@link #width()}, {@link #height()}) are absolute GUI
 * coordinates assigned by the parent {@link UIContainer}'s (native) flex layout. Every component
 * carries a hover and a press spring that subclasses use to animate their look.
 */
public abstract class UIComponent {
	protected float x, y, width, height;
	protected float prefWidth = -1, prefHeight = -1;
	protected float minWidth, minHeight, maxWidth, maxHeight;
	protected float grow, shrink = 1f;
	protected boolean visible = true;
	protected boolean enabled = true;
	protected boolean hovered;
	protected boolean pressed;
	protected UIContainer parent;
	protected Supplier<ContextMenu> contextMenu;

	protected final AnimatedFloat hover = AnimatedFloat.spring(0f, SpringConfig.SNAPPY);
	protected final AnimatedFloat press = AnimatedFloat.spring(0f, SpringConfig.SNAPPY);

	// ------------------------------------------------------------------ fluent configuration

	@SuppressWarnings("unchecked")
	protected <T extends UIComponent> T self() {
		return (T) this;
	}

	public <T extends UIComponent> T size(float w, float h) {
		prefWidth = w;
		prefHeight = h;
		return self();
	}

	public <T extends UIComponent> T width(float w) {
		prefWidth = w;
		return self();
	}

	public <T extends UIComponent> T height(float h) {
		prefHeight = h;
		return self();
	}

	/** Flex grow factor: share of leftover space along the parent's main axis. */
	public <T extends UIComponent> T grow(float g) {
		grow = g;
		return self();
	}

	public <T extends UIComponent> T shrink(float s) {
		shrink = s;
		return self();
	}

	public <T extends UIComponent> T minSize(float w, float h) {
		minWidth = w;
		minHeight = h;
		return self();
	}

	/** Maximum size ({@code <= 0}: unbounded). */
	public <T extends UIComponent> T maxSize(float w, float h) {
		maxWidth = w;
		maxHeight = h;
		return self();
	}

	public <T extends UIComponent> T visible(boolean v) {
		visible = v;
		return self();
	}

	public <T extends UIComponent> T enabled(boolean e) {
		enabled = e;
		return self();
	}

	/**
	 * A menu shown when this component is right-clicked (or, while it has focus, on the Menu key
	 * or Shift+F10). The supplier runs each time, so the menu can reflect the current state.
	 * The innermost component with a menu wins.
	 */
	public <T extends UIComponent> T contextMenu(Supplier<ContextMenu> menu) {
		contextMenu = menu;
		return self();
	}

	/** Opens this component's context menu at a point; returns false if it has none. */
	public boolean openContextMenu(float x, float y, boolean fromKeyboard) {
		if (contextMenu == null) return false;
		ContextMenu menu = contextMenu.get();
		if (menu == null) return false;
		menu.show(this, x, y, fromKeyboard);
		return true;
	}

	// ------------------------------------------------------------------ layout

	public float preferredWidth() {
		return prefWidth >= 0 ? prefWidth : measureWidth();
	}

	public float preferredHeight() {
		return prefHeight >= 0 ? prefHeight : measureHeight();
	}

	/** Natural width when no explicit width is set. */
	protected float measureWidth() {
		return 0f;
	}

	/** Natural height when no explicit height is set. */
	protected float measureHeight() {
		return 0f;
	}

	public void setBounds(float x, float y, float w, float h) {
		this.x = x;
		this.y = y;
		this.width = w;
		this.height = h;
	}

	/** Positions children (containers). Called after {@link #setBounds}. */
	public void layout() {
	}

	public float x() { return x; }
	public float y() { return y; }
	public float width() { return width; }
	public float height() { return height; }
	public boolean isVisible() { return visible; }
	public boolean isEnabled() { return enabled; }
	public boolean isHovered() { return hovered; }
	public UIContainer parent() { return parent; }

	// ------------------------------------------------------------------ rendering

	public final void render(UIRenderer r, float mouseX, float mouseY, float delta) {
		if (!visible) return;
		boolean over = enabled && isMouseOver(mouseX, mouseY);
		if (over != hovered) {
			hovered = over;
			hover.to(over ? 1f : 0f);
			onHoverChanged(over);
		}
		draw(r, mouseX, mouseY, delta);
	}

	protected abstract void draw(UIRenderer r, float mouseX, float mouseY, float delta);

	protected void onHoverChanged(boolean hovered) {
	}

	public boolean isMouseOver(double mx, double my) {
		return mx >= x && my >= y && mx < x + width && my < y + height;
	}

	// ------------------------------------------------------------------ keyboard focus

	/**
	 * Whether this component takes keyboard focus (by click or Tab). The focused component gets
	 * key and character events first; the root container keeps track of it.
	 */
	public boolean isFocusable() {
		return false;
	}

	public final boolean isFocused() {
		return root().focusOwner() == this;
	}

	/** Makes this the focused component of its tree. */
	public void requestFocus() {
		root().setFocusOwner(this);
	}

	/** Gives focus up if this component has it. */
	public void blur() {
		UIContainer root = root();
		if (root.focusOwner() == this) root.setFocusOwner(null);
	}

	/** Called when this component gains or loses keyboard focus. */
	protected void onFocusChanged(boolean focused) {
	}

	/** The top of this component's tree (itself if it is a parentless container). */
	public UIContainer root() {
		UIComponent c = this;
		while (c.parent != null) c = c.parent;
		if (c instanceof UIContainer container) return container;
		throw new IllegalStateException(this + " is not inside a UIContainer");
	}

	// ------------------------------------------------------------------ input (GUI coordinates)

	public boolean mouseClicked(double mx, double my, int button) {
		return false;
	}

	public boolean mouseReleased(double mx, double my, int button) {
		return false;
	}

	public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
		return false;
	}

	public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
		return false;
	}

	public boolean keyPressed(int key, int scancode, int modifiers) {
		return false;
	}

	public boolean charTyped(int codepoint, int modifiers) {
		return false;
	}

	/** Frees animation slots early (they are also reclaimed automatically when collected). */
	public void dispose() {
		hover.dispose();
		press.dispose();
	}

	protected static void playClick() {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
	}

	protected static float clamp01(float v) {
		return v < 0f ? 0f : (v > 1f ? 1f : v);
	}
}
