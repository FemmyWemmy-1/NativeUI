package dev.nativeui.dashboard;

import dev.nativeui.client.overlay.Anchor;
import dev.nativeui.client.overlay.HudPanel;
import dev.nativeui.client.overlay.OverlayManager;
import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.UIRenderer;
import dev.nativeui.client.text.TextRenderer;
import dev.nativeui.dashboard.ui.Theme;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.List;

/**
 * The pinned in-game card: FPS and ping, position, biome and clock, and, when a waypoint is set as
 * the target, an arrow that turns towards it with the distance. It is a NativeUI {@link HudPanel},
 * so it resizes on springs as its text changes.
 */
public final class DashboardHud extends HudPanel {
	private static DashboardHud instance;
	private static Anchor instanceAnchor;

	private DashboardHud(Anchor anchor) {
		super(anchor, DashboardHud::lines);
	}

	/** Shows, hides or moves the card to match the settings. */
	public static void apply() {
		DashboardData.Settings s = DashboardData.settings();
		Anchor anchor = anchor(s.hudCorner);
		boolean alive = instance != null && OverlayManager.get().contains(instance);
		if (alive && (!s.hud || anchor != instanceAnchor)) {
			instance.close();
			instance = null;
			alive = false;
		}
		if (s.hud && !alive) {
			instance = OverlayManager.get().add(new DashboardHud(anchor));
			instanceAnchor = anchor;
		}
	}

	public static Anchor anchor(String name) {
		try {
			return Anchor.valueOf(name);
		} catch (IllegalArgumentException | NullPointerException e) {
			return Anchor.TOP_RIGHT;
		}
	}

	private static MutableComponent key(String k) {
		return Component.literal(k + " ").withStyle(ChatFormatting.GRAY);
	}

	private static List<Component> lines() {
		Minecraft mc = Minecraft.getInstance();
		List<Component> out = new ArrayList<>(3);
		LocalPlayer p = mc.player;
		int ping = Stats.ping();
		MutableComponent perf = key("FPS").append(String.valueOf(mc.getFps()));
		if (ping > 0) perf.append(Component.literal("  ")).append(key("Ping")).append(ping + " ms");
		out.add(perf);
		if (p != null) {
			out.add(key("XYZ").append(p.getBlockX() + " " + p.getBlockY() + " " + p.getBlockZ())
					.append(Component.literal("  " + Stats.compassPoint(Stats.heading())).withStyle(ChatFormatting.AQUA)));
			out.add(Stats.biome().copy().append(Component.literal("  " + Stats.clock()).withStyle(ChatFormatting.GRAY)));
		}
		return out;
	}

	private static DashboardData.Waypoint shownTarget() {
		DashboardData.Waypoint t = DashboardData.target();
		return t != null && Stats.isHere(t) ? t : null;
	}

	@Override
	protected float extraHeight() {
		return shownTarget() != null ? 11f : 0f;
	}

	@Override
	protected void drawExtra(UIRenderer r, float x, float y, float width) {
		DashboardData.Waypoint t = shownTarget();
		if (t == null) return;
		float rel = (float) Math.toRadians(Stats.bearingTo(t.x, t.z) - Stats.heading());
		float ax = x + 5f, ay = y + 5f;
		float sx = (float) Math.sin(rel), sy = (float) -Math.cos(rel);
		float px = -sy, py = sx;
		r.circle(ax, ay, 5.5f, Colors.withAlpha(t.color, 0.25f));
		r.stroke(new float[]{
				ax - sx * 3f + px * 2.6f, ay - sy * 3f + py * 2.6f,
				ax + sx * 3.5f, ay + sy * 3.5f,
				ax - sx * 3f - px * 2.6f, ay - sy * 3f - py * 2.6f,
				ax - sx * 1.2f, ay - sy * 1.2f,
				ax - sx * 3f + px * 2.6f, ay - sy * 3f + py * 2.6f}, 1.1f, t.color);
		String dist = Stats.distanceText(Stats.distanceTo(t));
		float dw = r.textWidth(dist, Theme.VALUE);
		float ty = ay - r.textHeight(Theme.VALUE) / 2f;
		r.text(dist, x + width - dw, ty, Theme.VALUE.withColor(t.color));
		String name = TextRenderer.ellipsize(t.name, width - dw - 18f, Theme.VALUE);
		r.text(name, x + 13f, ty, Theme.VALUE);
	}
}
