package dev.nativeui.dashboard.ui;

import dev.nativeui.anim.AnimatedFloat;
import dev.nativeui.anim.SpringConfig;
import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.UIRenderer;
import dev.nativeui.client.text.TextRenderer;
import dev.nativeui.client.ui.ContextMenu;
import dev.nativeui.client.ui.UIComponent;
import dev.nativeui.dashboard.DashboardData;
import dev.nativeui.dashboard.DashboardData.Waypoint;
import dev.nativeui.dashboard.Stats;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The waypoints of the current world, each with its distance and an arrow that points to it as
 * you turn. Click a row to make it the HUD target (click again to clear it), right-click for
 * its menu. Scrolls with the wheel. With focus: ↑/↓ select, Enter toggles the target, Delete
 * removes, the Menu key or Shift+F10 opens the row menu.
 */
public final class WaypointList extends UIComponent {
	public enum Sort {
		NEAREST("Nearest"), NAME("Name"), NEWEST("Newest");

		public final String label;

		Sort(String label) {
			this.label = label;
		}
	}

	private static final float ROW_H = 19f;

	private final Function<Waypoint, ContextMenu> menuFactory;
	private final Consumer<Waypoint> onDelete;
	private final AnimatedFloat scroll = AnimatedFloat.spring(0f, SpringConfig.of(260f, 30f).forPixels());
	private float scrollTarget;
	private Sort sort = Sort.NEAREST;
	private Waypoint selected;
	private List<Waypoint> rows = List.of();

	public WaypointList(Function<Waypoint, ContextMenu> menuFactory, Consumer<Waypoint> onDelete) {
		this.menuFactory = menuFactory;
		this.onDelete = onDelete;
	}

	public WaypointList sort(Sort s) {
		sort = s;
		return this;
	}

	/** Selects a waypoint and scrolls it into view. */
	public void select(Waypoint w) {
		selected = w;
		refresh();
		int i = rows.indexOf(w);
		if (i < 0) return;
		float top = i * ROW_H, bottom = top + ROW_H;
		if (top < scrollTarget) scrollTarget = top;
		else if (bottom > scrollTarget + height) scrollTarget = bottom - height;
		clampScroll();
	}

	@Override
	protected float measureWidth() {
		return 150f;
	}

	@Override
	protected float measureHeight() {
		return ROW_H * 4;
	}

	@Override
	public boolean isFocusable() {
		return true;
	}

	private void refresh() {
		List<Waypoint> list = new ArrayList<>(DashboardData.waypoints());
		Comparator<Waypoint> order = switch (sort) {
			case NEAREST -> Comparator.<Waypoint, Boolean>comparing(w -> !Stats.isHere(w))
					.thenComparingDouble(w -> Stats.isHere(w) ? Stats.distanceTo(w) : 0)
					.thenComparing(w -> w.name, String.CASE_INSENSITIVE_ORDER);
			case NAME -> Comparator.comparing(w -> w.name, String.CASE_INSENSITIVE_ORDER);
			case NEWEST -> Comparator.<Waypoint>comparingLong(w -> w.created).reversed();
		};
		list.sort(order);
		rows = list;
		if (selected != null && !rows.contains(selected)) selected = null;
	}

	private void clampScroll() {
		float max = Math.max(0f, rows.size() * ROW_H - height);
		scrollTarget = Math.max(0f, Math.min(max, scrollTarget));
		scroll.to(scrollTarget);
	}

	private int rowAt(double mx, double my) {
		if (!isMouseOver(mx, my)) return -1;
		int i = (int) Math.floor((my - y + scroll.get()) / ROW_H);
		return i >= 0 && i < rows.size() ? i : -1;
	}

	@Override
	protected void draw(UIRenderer r, float mouseX, float mouseY, float delta) {
		refresh();
		clampScroll();
		if (rows.isEmpty()) {
			r.textCentered("No waypoints in this world yet.", x + width / 2f, y + height / 2f - 9f, Theme.KEY);
			r.textCentered("Name one below and press Add.", x + width / 2f, y + height / 2f + 1f, Theme.SMALL);
			return;
		}
		Waypoint target = DashboardData.target();
		float heading = Stats.heading();
		int hoverRow = rowAt(mouseX, mouseY);
		float off = scroll.get();
		boolean overflow = rows.size() * ROW_H > height + 0.5f;
		float rw = overflow ? width - 5f : width;

		r.scissor(x - 2, y, width + 4, height);
		for (int i = 0; i < rows.size(); i++) {
			float ry = y + i * ROW_H - off;
			if (ry + ROW_H < y || ry > y + height) continue;
			Waypoint w = rows.get(i);
			boolean here = Stats.isHere(w);
			float bx = x, bw = rw, bh = ROW_H - 2f;

			if (w == target) {
				r.roundedRect(bx, ry, bw, bh, 5f, Colors.withAlpha(w.color, 0.22f), Colors.withAlpha(w.color, 0.12f));
			}
			if (i == hoverRow) {
				r.roundedRect(bx, ry, bw, bh, 5f, 0x16FFFFFF);
			}
			if (w == selected && isFocused()) {
				r.outline(bx, ry, bw, bh, 5f, 1f, Colors.withAlpha(Colors.ACCENT, 0.8f));
			}

			r.circle(bx + 7f, ry + bh / 2f, 2.6f, here ? w.color : Colors.withAlpha(w.color, 0.45f));
			if (w == target) r.arc(bx + 7f, ry + bh / 2f, 4.6f, 0.9f, 0f, 360f, Colors.withAlpha(w.color, 0.8f));

			float right = bx + bw - 4f;
			String dist;
			if (here) {
				// arrow towards the waypoint, relative to where the player faces
				float rel = (float) Math.toRadians(Stats.bearingTo(w.x, w.z) - heading);
				float ax = right - 4f, ay = ry + bh / 2f;
				float sx = (float) Math.sin(rel), sy = (float) -Math.cos(rel);
				float px = -sy, py = sx;
				r.stroke(new float[]{
						ax - sx * 3.5f + px * 3f, ay - sy * 3.5f + py * 3f,
						ax + sx * 4f, ay + sy * 4f,
						ax - sx * 3.5f - px * 3f, ay - sy * 3.5f - py * 3f,
						ax - sx * 1.5f, ay - sy * 1.5f,
						ax - sx * 3.5f + px * 3f, ay - sy * 3.5f + py * 3f}, 1.1f, w == target ? w.color : Colors.TEXT);
				dist = Stats.distanceText(Stats.distanceTo(w));
				right -= 12f;
			} else {
				dist = Stats.dimensionName(w.dimension);
			}
			var distStyle = here ? Theme.VALUE : Theme.SMALL;
			float dw = r.textWidth(dist, distStyle);
			r.text(dist, right - dw, ry + (bh - r.textHeight(distStyle)) / 2f, distStyle);

			float tx = bx + 14f, maxW = right - dw - 6f - tx;
			r.text(TextRenderer.ellipsize(w.name, maxW, Theme.VALUE), tx, ry + 1.5f, here ? Theme.VALUE : Theme.VALUE.withColor(Colors.TEXT_MUTED));
			r.text(TextRenderer.ellipsize(w.coords(), maxW, Theme.SMALL), tx, ry + 9.5f, Theme.SMALL);
		}
		r.endScissor();

		if (overflow) {
			float total = rows.size() * ROW_H;
			float th = Math.max(12f, height * height / total);
			float ty = y + (height - th) * (off / (total - height));
			r.roundedRect(x + width - 2.5f, y, 2.5f, height, 1.25f, 0x14FFFFFF);
			r.roundedRect(x + width - 2.5f, ty, 2.5f, th, 1.25f, 0x60FFFFFF);
		}
	}

	private void toggleTarget(Waypoint w) {
		DashboardData.target(DashboardData.target() == w ? null : w);
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		int i = rowAt(mx, my);
		if (i < 0) return false;
		Waypoint w = rows.get(i);
		selected = w;
		requestFocus();
		if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			toggleTarget(w);
			return true;
		}
		if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
			menuFactory.apply(w).show(this, (float) mx, (float) my);
			return true;
		}
		return false;
	}

	@Override
	public boolean openContextMenu(float mx, float my, boolean fromKeyboard) {
		if (selected == null) return super.openContextMenu(mx, my, fromKeyboard);
		int i = rows.indexOf(selected);
		float ry = y + i * ROW_H - scroll.get() + ROW_H - 2f;
		menuFactory.apply(selected).show(this, x + 12f, Math.max(y, Math.min(y + height, ry)), fromKeyboard);
		return true;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		if (rows.size() * ROW_H <= height) return false;
		scrollTarget -= (float) sy * ROW_H * 1.5f;
		clampScroll();
		return true;
	}

	@Override
	public boolean keyPressed(int key, int scancode, int mods) {
		if (!isFocused() || rows.isEmpty()) return false;
		int i = selected == null ? -1 : rows.indexOf(selected);
		switch (key) {
			case GLFW.GLFW_KEY_DOWN -> {
				select(rows.get(Math.min(rows.size() - 1, i + 1)));
				return true;
			}
			case GLFW.GLFW_KEY_UP -> {
				select(rows.get(Math.max(0, i - 1)));
				return true;
			}
			case GLFW.GLFW_KEY_HOME -> {
				select(rows.getFirst());
				return true;
			}
			case GLFW.GLFW_KEY_END -> {
				select(rows.getLast());
				return true;
			}
			case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_SPACE -> {
				if (selected == null) return false;
				toggleTarget(selected);
				return true;
			}
			case GLFW.GLFW_KEY_DELETE, GLFW.GLFW_KEY_BACKSPACE -> {
				if (selected == null) return false;
				Waypoint w = selected;
				int next = Math.min(i, rows.size() - 2);
				onDelete.accept(w);
				refresh();
				selected = next >= 0 && next < rows.size() ? rows.get(next) : null;
				return true;
			}
			default -> {
				return false;
			}
		}
	}

	@Override
	public void dispose() {
		super.dispose();
		scroll.dispose();
	}
}
