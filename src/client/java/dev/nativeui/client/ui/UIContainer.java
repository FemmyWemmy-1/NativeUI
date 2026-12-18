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
		drawBackground(r, mouseX, mouseY, delta);
		for (UIComponent c : children) {
			c.render(r, mouseX, mouseY, delta);
		}
	}

	protected void drawBackground(UIRenderer r, float mouseX, float mouseY, float delta) {
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (parent == null && focusOwner != null && !focusOwner.isMouseOver(mx, my)) {
			setFocusOwner(null);  // clicking anywhere else gives focus up
		}
		for (int i = children.size() - 1; i >= 0; i--) {
			UIComponent c = children.get(i);
			if (c.visible && c.enabled && c.isMouseOver(mx, my) && c.mouseClicked(mx, my, button)) return true;
		}
		return false;
	}

	@Override
	public boolean mouseReleased(double mx, double my, int button) {
		boolean handled = false;
		for (int i = children.size() - 1; i >= 0; i--) {
			UIComponent c = children.get(i);
			if (c.visible) handled |= c.mouseReleased(mx, my, button);
		}
		return handled;
	}

	@Override
	public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
		for (int i = children.size() - 1; i >= 0; i--) {
			UIComponent c = children.get(i);
			if (c.visible && c.enabled && c.mouseDragged(mx, my, button, dx, dy)) return true;
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		for (int i = children.size() - 1; i >= 0; i--) {
			UIComponent c = children.get(i);
			if (c.visible && c.enabled && c.isMouseOver(mx, my) && c.mouseScrolled(mx, my, sx, sy)) return true;
		}
		return false;
	}

	@Override
	public boolean keyPressed(int key, int scancode, int modifiers) {
		if (parent == null) {
			UIComponent f = focusOwner;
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
		children.forEach(UIComponent::dispose);
	}
}
