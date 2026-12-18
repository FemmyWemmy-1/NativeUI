package dev.nativeui.client.ui;

import dev.nativeui.client.render.UIRenderer;

/**
 * A floating layer drawn above an entire component tree, such as a dropdown list or a menu.
 *
 * <p>Show one with {@link UIContainer#showPopup(Popup)} on any container of the tree. Popups are
 * drawn after every component, in their own GUI stratum, so nothing in the tree covers them.
 * They also get mouse input first: a click on a popup never reaches the components under it,
 * and a click elsewhere is offered to {@link #clickedOutside} before the tree sees it. While the
 * mouse is over a popup, the components under it do not show hover.
 *
 * <p>Keys go to the popups first, topmost first, then to the focused component. A popup that
 * leaves keys to its owner (like a dropdown list, whose field holds focus) returns false.
 */
public abstract class Popup {
	UIContainer host;

	/** The root container this popup is shown in, or null if it is not shown. */
	public UIContainer host() {
		return host;
	}

	public boolean isShown() {
		return host != null;
	}

	/** Draws the popup in GUI coordinates. */
	public abstract void render(UIRenderer r, float mouseX, float mouseY, float delta);

	/** Whether the point is on the popup (where it takes mouse input). */
	public abstract boolean isMouseOver(double mx, double my);

	/**
	 * True once the popup is done, for example after a closing animation. It is then removed
	 * from its host after the frame.
	 */
	public abstract boolean isFinished();

	/** A click on the popup. It is consumed whatever this returns. */
	public boolean mouseClicked(double mx, double my, int button) {
		return true;
	}

	/**
	 * A click that hit no popup. Return true to consume it, so the components under it never
	 * see it (for example, a menu that closes on an outside click).
	 */
	public boolean clickedOutside(double mx, double my, int button) {
		return false;
	}

	public boolean mouseReleased(double mx, double my, int button) {
		return false;
	}

	public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
		return false;
	}

	/** Scrolling over the popup. It is consumed whatever this returns. */
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		return true;
	}

	public boolean keyPressed(int key, int scancode, int modifiers) {
		return false;
	}

	public boolean charTyped(int codepoint, int modifiers) {
		return false;
	}

	/** Called when the popup leaves its host (finished, or the tree was disposed). */
	protected void onRemoved() {
	}
}
