package dev.nativeui.client.ui;

import dev.nativeui.client.render.UIRenderer;
import dev.nativeui.layout.Align;
import dev.nativeui.layout.FlexDirection;
import dev.nativeui.layout.FlexSolver;
import dev.nativeui.layout.Insets;
import dev.nativeui.layout.Justify;

import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A flexbox container. Children are positioned by the native flex solver. */
public class UIContainer extends UIComponent {
	protected final List<UIComponent> children = new ArrayList<>();
	protected FlexDirection direction = FlexDirection.COLUMN;
	protected Justify justify = Justify.START;
	protected Align align = Align.STRETCH;
	protected float gap = 4f;
	protected Insets padding = Insets.NONE;
	private final FlexSolver solver = new FlexSolver();
	private UIComponent focusOwner;  // only used on the root container
	private final List<Popup> popups = new ArrayList<>();  // only used on the root container

	public static UIContainer column() {
		return new UIContainer().direction(FlexDirection.COLUMN);
	}

	public static UIContainer row() {
		return new UIContainer().direction(FlexDirection.ROW).align(Align.CENTER);
	}

	public UIContainer add(UIComponent... components) {
		for (UIComponent c : components) {
			c.parent = this;
			children.add(c);
		}
		return this;
	}

	public UIContainer remove(UIComponent c) {
		if (children.remove(c)) {
			UIContainer root = root();
			UIComponent f = root.focusOwner;
			for (UIComponent p = f; p != null; p = p.parent) {
				if (p == c) {
					root.setFocusOwner(null);  // the focused component left the tree
					break;
				}
			}
			c.parent = null;
		}
		return this;
	}

	// ------------------------------------------------------------------ focus (root only)

	public UIComponent focusOwner() {
		return parent == null ? focusOwner : root().focusOwner();
	}

	public void setFocusOwner(UIComponent c) {
		if (parent != null) {
			root().setFocusOwner(c);
			return;
		}
		if (c == focusOwner) return;
		UIComponent old = focusOwner;
		focusOwner = c;
		if (old != null) old.onFocusChanged(false);
		if (c != null) c.onFocusChanged(true);
	}

	/** Moves focus to the next (or previous) focusable component in tree order. Returns false if there is none. */
	public boolean focusNext(boolean backwards) {
		List<UIComponent> all = new ArrayList<>();
		root().collectFocusable(all);
		if (all.isEmpty()) return false;
		int i = all.indexOf(focusOwner());
		int next = i < 0 ? (backwards ? all.size() - 1 : 0) : Math.floorMod(i + (backwards ? -1 : 1), all.size());
		all.get(next).requestFocus();
		return true;
	}

	private void collectFocusable(List<UIComponent> out) {
		for (UIComponent c : children) {
			if (!c.visible || !c.enabled) continue;
			if (c.isFocusable()) out.add(c);
			if (c instanceof UIContainer container) container.collectFocusable(out);
		}
	}

	// ------------------------------------------------------------------ popups (root only)

	/** Shows a popup above the whole tree this container belongs to. Does nothing if it is already shown. */
	public void showPopup(Popup p) {
		UIContainer root = root();
		if (p.host == root) return;
		if (p.host != null) p.host.removePopup(p);
		p.host = root;
		root.popups.add(p);
	}

	/** Removes a popup right away (popups normally remove themselves by becoming {@link Popup#isFinished() finished}). */
	public void removePopup(Popup p) {
		UIContainer root = root();
		if (root.popups.remove(p)) {
			p.host = null;
			p.onRemoved();
		}
	}

	/** The popups shown in this tree, bottom to top. */
	public List<Popup> popups() {
		return Collections.unmodifiableList(root().popups);
	}

	private Popup popupAt(double mx, double my) {
		for (int i = popups.size() - 1; i >= 0; i--) {
			if (popups.get(i).isMouseOver(mx, my)) return popups.get(i);
		}
		return null;
	}

	public List<UIComponent> children() {
		return Collections.unmodifiableList(children);
	}

	public UIContainer direction(FlexDirection d) {
		direction = d;
		return this;
	}

	public UIContainer justify(Justify j) {
		justify = j;
		return this;
	}

	public UIContainer align(Align a) {
		align = a;
		return this;
	}

	public UIContainer gap(float g) {
		gap = g;
		return this;
	}

	public UIContainer padding(Insets p) {
		padding = p;
		return this;
	}

	public UIContainer padding(float p) {
		return padding(Insets.all(p));
	}

	// ------------------------------------------------------------------ layout

	private boolean isRow() {
		return direction == FlexDirection.ROW;
	}

	@Override
	protected float measureWidth() {
		float main = 0f, cross = 0f;
		int n = 0;
		for (UIComponent c : children) {
			if (!c.visible) continue;
			float w = c.preferredWidth();
			main += w;
			cross = Math.max(cross, w);
			n++;
		}
		float content = isRow() ? main + gap * Math.max(0, n - 1) : cross;
		return content + padding.horizontal();
	}

	@Override
	protected float measureHeight() {
		float main = 0f, cross = 0f;
		int n = 0;
		for (UIComponent c : children) {
			if (!c.visible) continue;
			float h = c.preferredHeight();
			main += h;
			cross = Math.max(cross, h);
			n++;
		}
		float content = isRow() ? cross : main + gap * Math.max(0, n - 1);
		return content + padding.vertical();
	}

	@Override
	public void layout() {
		solver.reset();
		boolean row = isRow();
		for (UIComponent c : children) {
			if (!c.visible) continue;
			float basis = row ? c.preferredWidth() : c.preferredHeight();
			float cross = row ? c.preferredHeight() : c.preferredWidth();
			float min = row ? c.minWidth : c.minHeight;
			float max = row ? c.maxWidth : c.maxHeight;
			solver.add(basis, c.grow, c.shrink, align == Align.STRETCH ? 0f : cross, min, max);
		}
		solver.solve(direction, width, height, gap, padding, justify, align);
		int i = 0;
		for (UIComponent c : children) {
			if (!c.visible) continue;
			c.setBounds(x + solver.x(i), y + solver.y(i), solver.width(i), solver.height(i));
			c.layout();
			i++;
		}
	}

	// ------------------------------------------------------------------ rendering & input

	@Override
	protected void draw(UIRenderer r, float mouseX, float mouseY, float delta) {
		boolean root = parent == null && !popups.isEmpty();
		// Components under a popup must not light up on hover.
		float mx = mouseX, my = mouseY;
		if (root && popupAt(mouseX, mouseY) != null) mx = my = -1e9f;
		drawBackground(r, mx, my, delta);
		for (UIComponent c : children) {
			c.render(r, mx, my, delta);
		}
		if (root) drawPopups(r, mouseX, mouseY, delta);
	}

	private void drawPopups(UIRenderer r, float mouseX, float mouseY, float delta) {
		for (Popup p : List.copyOf(popups)) {
			r.graphics().nextStratum();  // above everything drawn so far, text included
			p.render(r, mouseX, mouseY, delta);
		}
		for (Popup p : List.copyOf(popups)) {
			if (p.isFinished()) removePopup(p);
		}
	}

	protected void drawBackground(UIRenderer r, float mouseX, float mouseY, float delta) {
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (parent == null && !popups.isEmpty()) {
			Popup hit = popupAt(mx, my);
			if (hit != null) {
				hit.mouseClicked(mx, my, button);
				return true;
			}
			boolean consumed = false;
			for (Popup p : List.copyOf(popups)) consumed |= p.clickedOutside(mx, my, button);
			if (consumed) {
				if (focusOwner != null && !focusOwner.isMouseOver(mx, my)) setFocusOwner(null);
				return true;
			}
		}
		if (parent == null && focusOwner != null && !focusOwner.isMouseOver(mx, my)) {
			setFocusOwner(null);  // clicking anywhere else gives focus up
		}
		boolean right = button == GLFW.GLFW_MOUSE_BUTTON_RIGHT;
		for (int i = children.size() - 1; i >= 0; i--) {
			UIComponent c = children.get(i);
			if (!c.visible || !c.enabled || !c.isMouseOver(mx, my)) continue;
			if (c.mouseClicked(mx, my, button)) return true;
			// Children had their chance (containers check their own children first), so the innermost menu wins.
			if (right && c.openContextMenu((float) mx, (float) my, false)) return true;
		}
		return parent == null && right && isMouseOver(mx, my) && openContextMenu((float) mx, (float) my, false);
	}

	@Override
	public boolean mouseReleased(double mx, double my, int button) {
		boolean handled = false;
		if (parent == null) {
			for (Popup p : List.copyOf(popups)) handled |= p.mouseReleased(mx, my, button);
		}
		for (int i = children.size() - 1; i >= 0; i--) {
			UIComponent c = children.get(i);
			if (c.visible) handled |= c.mouseReleased(mx, my, button);
		}
		return handled;
	}

	@Override
	public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
		if (parent == null) {
			for (int i = popups.size() - 1; i >= 0; i--) {
				if (popups.get(i).mouseDragged(mx, my, button, dx, dy)) return true;
			}
		}
		for (int i = children.size() - 1; i >= 0; i--) {
			UIComponent c = children.get(i);
			if (c.visible && c.enabled && c.mouseDragged(mx, my, button, dx, dy)) return true;
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		if (parent == null) {
			Popup hit = popupAt(mx, my);
			if (hit != null) {
				hit.mouseScrolled(mx, my, sx, sy);
				return true;
			}
		}
		for (int i = children.size() - 1; i >= 0; i--) {
			UIComponent c = children.get(i);
			if (c.visible && c.enabled && c.isMouseOver(mx, my) && c.mouseScrolled(mx, my, sx, sy)) return true;
		}
		return false;
	}

	@Override
	public boolean keyPressed(int key, int scancode, int modifiers) {
		if (parent == null) {
			for (int i = popups.size() - 1; i >= 0; i--) {
				if (popups.get(i).keyPressed(key, scancode, modifiers)) return true;
			}
		}
		if (parent == null) {
			UIComponent f = focusOwner;
			boolean menuKey = key == GLFW.GLFW_KEY_MENU || (key == GLFW.GLFW_KEY_F10 && (modifiers & GLFW.GLFW_MOD_SHIFT) != 0);
			if (menuKey && f != null && f.visible && f.enabled) {
				for (UIComponent c = f; c != null; c = c.parent) {  // the focused component's menu, or its nearest ancestor's
					if (c.openContextMenu(f.x + 4f, f.y + f.height, true)) return true;
				}
			}
			if (f != null && f.visible && f.enabled && f.keyPressed(key, scancode, modifiers)) return true;
			if (key == GLFW.GLFW_KEY_TAB && focusNext((modifiers & GLFW.GLFW_MOD_SHIFT) != 0)) return true;
		}
		for (UIComponent c : children) {
			if (c.visible && c.enabled && c.keyPressed(key, scancode, modifiers)) return true;
		}
		return false;
	}

	@Override
	public boolean charTyped(int codepoint, int modifiers) {
		if (parent == null) {
			for (int i = popups.size() - 1; i >= 0; i--) {
				if (popups.get(i).charTyped(codepoint, modifiers)) return true;
			}
			UIComponent f = focusOwner;
			if (f != null && f.visible && f.enabled && f.charTyped(codepoint, modifiers)) return true;
		}
		for (UIComponent c : children) {
			if (c.visible && c.enabled && c.charTyped(codepoint, modifiers)) return true;
		}
		return false;
	}

	@Override
	public void dispose() {
		super.dispose();
		for (Popup p : List.copyOf(popups)) removePopup(p);
		children.forEach(UIComponent::dispose);
	}
}
