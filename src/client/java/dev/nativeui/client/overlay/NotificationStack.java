package dev.nativeui.client.overlay;

import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.GlassStyle;
import dev.nativeui.client.render.Radii;
import dev.nativeui.client.render.UIRenderer;
import dev.nativeui.client.text.TextRenderer;
import dev.nativeui.client.text.TextStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Renders queued {@link Notification}s as a self-reflowing stack. */
public final class NotificationStack implements Overlay {
	private static final GlassStyle STYLE = GlassStyle.DARK.withRadius(8f).withShadow(GlassStyle.DARK.shadow());

	private final ConcurrentLinkedQueue<Notification> incoming = new ConcurrentLinkedQueue<>();
	private final List<Notification> active = new ArrayList<>();
	private Anchor anchor = Anchor.TOP_RIGHT;
	private float width = 170f;
	private float margin = 8f;
	private int maxVisible = 5;
	private boolean sound = true;

	public NotificationStack anchor(Anchor a) {
		this.anchor = a;
		return this;
	}

	public NotificationStack width(float w) {
		this.width = w;
		return this;
	}

	public NotificationStack maxVisible(int n) {
		this.maxVisible = n;
		return this;
	}

	public NotificationStack sound(boolean s) {
		this.sound = s;
		return this;
	}

	/** Thread-safe. */
	public void push(Notification n) {
		incoming.add(n);
	}

	public void clear() {
		active.forEach(Notification::dismiss);
	}

	@Override
	public boolean showOnScreens() {
		return true;
	}

	@Override
	public void render(UIRenderer r, float sw, float sh, float delta) {
		Notification n;
		while ((n = incoming.poll()) != null) {
			n.shownAtNanos = System.nanoTime();
			n.enter.to(1f);
			active.add(0, n);
			if (sound) {
				Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_IN, 1.2f, 0.6f));
			}
		}
		if (active.isEmpty()) return;

		boolean fromBottom = anchor.fy > 0.5f;
		float cursor = 0f;
		int visible = 0;
		int drawn = 0;
		Iterator<Notification> it = active.iterator();
		while (it.hasNext()) {
			n = it.next();
			if (!n.exiting && (visible >= maxVisible || (n.durationMs > 0 && n.lifeFraction() >= 1f))) {
				n.dismiss();
			}
			if (n.exiting && n.enter.get() < 0.02f) {
				n.dispose();
				it.remove();
				continue;
			}
			float h = height(r, n);
			if (!n.placed) {
				n.offsetY.snap(cursor);
				n.placed = true;
			}
			n.offsetY.to(cursor);
			if (!n.exiting) {
				cursor += h + 6f;
				visible++;
			}
			if (drawn++ > 0) r.graphics().nextStratum();  // toasts can overlap while they re-flow
			drawOne(r, n, sw, sh, h, fromBottom);
		}
	}

	private static TextStyle titleStyle(Notification n) {
		return TextStyle.of(n.font, 11f, Colors.TEXT).withShadow(0x50000000, 0.5f);
	}

	private static TextStyle messageStyle(Notification n) {
		return TextStyle.of(n.font, 10f, Colors.TEXT_MUTED);
	}

	private float height(UIRenderer r, Notification n) {
		if (n.font != null) {
			TextStyle ms = messageStyle(n);
			int lines = TextRenderer.wrap(n.message.getString(), width - 44, ms).size();
			return 22f + lines * TextRenderer.lineHeight(ms) + 4f;
		}
		int lines = r.font().split(n.message, (int) (width - 44)).size();
		return 22f + Math.max(0, lines) * 10f + 4f;
	}

	private void drawOne(UIRenderer r, Notification n, float sw, float sh, float h, boolean fromBottom) {
		float e = n.enter.get();
		float a = Math.max(0f, Math.min(1f, e));
		float baseX = anchor.x(sw, width, margin);
		float slide = (1f - e) * (width * 0.6f) * (anchor.fx >= 0.5f ? 1f : -1f);
		float x = baseX + slide;
		float y = fromBottom ? sh - margin - h - n.offsetY.get() : margin + n.offsetY.get();

		r.pushAlpha(a);
		r.push().scale(0.94f + 0.06f * a, x + width / 2f, y + h / 2f);
		r.glass(x, y, width, h, STYLE);
		// accent rail + icon
		r.roundedRect(x + 4, y + 6, 2.5f, h - 12, 1.25f, n.accent, Colors.withAlpha(n.accent, 0.5f));
		float ix = x + 18, iy = y + 13;
		r.circle(ix, iy, 7f, Colors.withAlpha(n.accent, 0.22f));
		r.outline(ix - 7, iy - 7, 14, 14, 7, 1f, Colors.withAlpha(n.accent, 0.7f));
		Component glyph = Component.literal(n.glyph);
		r.text(glyph, ix - r.textWidth(glyph) / 2f + 0.5f, iy - 3.5f, n.accent);

		if (n.font != null) {
			TextStyle ts = titleStyle(n), ms = messageStyle(n);
			r.text(n.title.getString(), x + 30, y + 6, ts);
			float ly = y + 19, lh = TextRenderer.lineHeight(ms);
			for (String line : TextRenderer.wrap(n.message.getString(), width - 44, ms)) {
				r.text(line, x + 30, ly, ms);
				ly += lh;
			}
		} else {
			r.text(n.title, x + 30, y + 7, Colors.TEXT, true);
			float ly = y + 19;
			for (FormattedCharSequence line : r.font().split(n.message, (int) (width - 44))) {
				r.text(line, x + 30, ly, Colors.TEXT_MUTED, false);
				ly += 10f;
			}
		}
		if (n.durationMs > 0) {
			float life = 1f - n.lifeFraction();
			float bw = (width - 16) * life;
			if (bw > 1f) {
				r.roundedRect(x + 8, y + h - 4, bw, 1.5f, Radii.all(0.75f), Colors.withAlpha(n.accent, 0.8f), Colors.withAlpha(n.accent, 0.8f));
			}
		}
		r.pop();
		r.popAlpha();
	}
}
