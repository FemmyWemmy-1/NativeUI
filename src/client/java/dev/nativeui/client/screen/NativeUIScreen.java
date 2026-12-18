package dev.nativeui.client.screen;

import dev.nativeui.anim.AnimatedFloat;
import dev.nativeui.anim.SpringConfig;
import dev.nativeui.client.render.UIRenderer;
import dev.nativeui.client.ui.UIContainer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * A screen whose content is a NativeUI component tree.
 *
 * <p>Opens with a spring zoom + fade and closes with the reverse before actually leaving.
 * In a world, Minecraft's own menu blur sits behind the content, which is what makes glass
 * panels look like glass. Override {@link #build()} to create the tree and
 * {@link #layoutRoot(UIContainer)} to change where it is placed (default: centred, natural size).
 */
public abstract class NativeUIScreen extends net.minecraft.client.gui.screens.Screen {
	private final AnimatedFloat open = AnimatedFloat.spring(0f, SpringConfig.of(240f, 22f));
	protected UIContainer root;
	private boolean closing;
	private boolean closeScheduled;

	protected NativeUIScreen(Component title) {
		super(title);
	}

	/** Builds the component tree (called once, on first init). */
	protected abstract UIContainer build();

	@Override
	protected void init() {
		if (root == null) {
			root = build();
			open.snap(0f);
		}
		if (!closing) {
			open.to(1f);
		}
		relayout();
	}

	/** Re-measures and re-positions the tree, e.g. after adding or resizing components. */
	public void relayout() {
		if (root == null) return;
		layoutRoot(root);
		root.layout();
	}

	protected void layoutRoot(UIContainer root) {
		float w = Math.min(root.preferredWidth(), width - 16f);
		float h = Math.min(root.preferredHeight(), height - 16f);
		root.setBounds((width - w) / 2f, (height - h) / 2f, w, h);
	}

	/** 0 = closed, 1 = open; may overshoot slightly while springing. */
	protected float openProgress() {
		return open.get();
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		super.render(g, mouseX, mouseY, delta);
		if (root == null) return;
		float p = open.get();
		float s = 0.92f + 0.08f * p;
		float cx = width / 2f, cy = height / 2f;
		float lx = cx + (mouseX - cx) / s, ly = cy + (mouseY - cy) / s;

		UIRenderer r = UIRenderer.of(g);
		r.push().scale(s, cx, cy);
		r.translate(0, (1f - Math.min(1f, p)) * 12f);
		r.pushAlpha(Math.max(0f, Math.min(1f, p)));
		root.render(r, lx, ly, delta);
		r.popAlpha();
		r.pop();

		if (closing && p < 0.04f && !closeScheduled) {
			closeScheduled = true;
			minecraft.execute(super::onClose);
		}
	}

	@Override
	public void onClose() {
		if (!closing) {
			closing = true;
			open.useSpring(SpringConfig.of(320f, 34f)).to(0f);
		}
	}

	@Override
	public void removed() {
		super.removed();
		if (root != null) {
			root.dispose();
		}
		open.dispose();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private double localX(double mx) {
		float s = 0.92f + 0.08f * open.get();
		return width / 2f + (mx - width / 2f) / s;
	}

	private double localY(double my) {
		float s = 0.92f + 0.08f * open.get();
		return height / 2f + (my - height / 2f) / s;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (!closing && root != null && root.mouseClicked(localX(event.x()), localY(event.y()), event.button())) {
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (root != null && root.mouseReleased(localX(event.x()), localY(event.y()), event.button())) {
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (!closing && root != null && root.mouseDragged(localX(event.x()), localY(event.y()), event.button(), dx, dy)) {
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		if (!closing && root != null && root.mouseScrolled(localX(mx), localY(my), sx, sy)) {
			return true;
		}
		return super.mouseScrolled(mx, my, sx, sy);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (!closing && root != null && root.keyPressed(event.key(), event.scancode(), event.modifiers())) {
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (!closing && root != null && root.charTyped(event.codepoint(), event.modifiers())) {
			return true;
		}
		return super.charTyped(event);
	}
}
