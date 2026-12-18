package dev.nativeui.client.overlay;

import dev.nativeui.anim.AnimatedFloat;
import dev.nativeui.anim.SpringConfig;
import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.GlassStyle;
import dev.nativeui.client.render.UIRenderer;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Supplier;

/**
 * A dynamic glass HUD card. Its content is polled every frame and the card's width / height
 * follow the content through springs, so it smoothly morphs when lines appear, disappear or
 * change length. {@link #show()} / {@link #hide()} animate it in and out.
 *
 * <pre>{@code
 * OverlayManager.get().add(new HudPanel(Anchor.TOP_LEFT, () -> List.of(
 *         Component.literal("FPS " + Minecraft.getInstance().getFps()))));
 * }</pre>
 */
public class HudPanel implements Overlay {
	private final Anchor anchor;
	private final Supplier<List<Component>> lines;
	private GlassStyle style = GlassStyle.DARK.withRadius(7f);
	private float margin = 6f;
	private float padding = 6f;
	private final AnimatedFloat w = AnimatedFloat.spring(0f, SpringConfig.of(260f, 26f).forPixels());
	private final AnimatedFloat h = AnimatedFloat.spring(0f, SpringConfig.of(260f, 26f).forPixels());
	private final AnimatedFloat visibility = AnimatedFloat.spring(0f, SpringConfig.of(220f, 22f));
	private boolean sized;
	private boolean removeWhenHidden;
	private boolean hidden;

	public HudPanel(Anchor anchor, Supplier<List<Component>> lines) {
		this.anchor = anchor;
		this.lines = lines;
		show();
	}

	public HudPanel style(GlassStyle s) {
		this.style = s;
		return this;
	}

	public HudPanel margin(float m) {
		this.margin = m;
		return this;
	}

	public HudPanel show() {
		hidden = false;
		visibility.to(1f);
		return this;
	}

	public HudPanel hide() {
		hidden = true;
		visibility.to(0f);
		return this;
	}

	/** Hides and then removes this overlay from the manager. */
	public HudPanel close() {
		removeWhenHidden = true;
		return hide();
	}

	public boolean isShown() {
		return !hidden;
	}

	@Override
	public boolean isFinished() {
		return removeWhenHidden && hidden && visibility.get() < 0.02f;
	}

	/** Extra content height drawn by {@link #drawExtra}. */
	protected float extraHeight() {
		return 0f;
	}

	/** Hook for custom drawing below the text lines (e.g. graphs). */
	protected void drawExtra(UIRenderer r, float x, float y, float width) {
	}

	@Override
	public void render(UIRenderer r, float sw, float sh, float delta) {
		float v = visibility.get();
		if (v < 0.01f && hidden) return;
		List<Component> content = lines.get();
		float cw = 0f;
		for (Component c : content) cw = Math.max(cw, r.textWidth(c));
		float extra = extraHeight();
		cw = Math.max(cw, extra > 0 ? 90f : 0f) + padding * 2;
		float ch = content.size() * 10f - 1f + (extra > 0 ? extra + 4f : 0f) + padding * 2;
		if (!sized) {
			w.snap(cw);
			h.snap(ch);
			sized = true;
		}
		w.to(cw);
		h.to(ch);
		float pw = w.get(), ph = h.get();
		float x = anchor.x(sw, pw, margin), y = anchor.y(sh, ph, margin);

		float a = Math.max(0f, Math.min(1f, v));
		r.pushAlpha(a);
		r.push().scale(0.9f + 0.1f * a, x + pw * anchor.fx, y + ph * anchor.fy);
		r.glass(x, y, pw, ph, style);
		r.scissor(x, y, pw, ph);
		float ty = y + padding;
		for (Component c : content) {
			r.text(c, x + padding, ty, Colors.TEXT, true);
			ty += 10f;
		}
		if (extra > 0) {
			drawExtra(r, x + padding, ty + 3f, pw - padding * 2);
		}
		r.endScissor();
		r.pop();
		r.popAlpha();
	}
}
