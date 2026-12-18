package dev.nativeui.client.demo;

import dev.nativeui.client.overlay.Anchor;
import dev.nativeui.client.overlay.HudPanel;
import dev.nativeui.client.overlay.OverlayManager;
import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.UIRenderer;
import dev.nativeui.math.NativeMath;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Live HUD card: FPS with a sparkline, position, facing. Resizes itself with springs. */
public final class DemoHud extends HudPanel {
	private static DemoHud instance;

	private final float[] history = new float[48];
	private int head;
	private long lastSample;

	private DemoHud() {
		super(Anchor.TOP_LEFT, DemoHud::lines);
	}

	public static boolean active() {
		return instance != null && instance.isShown() && OverlayManager.get().contains(instance);
	}

	public static void set(boolean shown) {
		if (shown && !active()) {
			instance = OverlayManager.get().add(new DemoHud());
		} else if (!shown && instance != null) {
			instance.close();
			instance = null;
		}
	}

	public static void toggle() {
		set(!active());
	}

	private static List<Component> lines() {
		Minecraft mc = Minecraft.getInstance();
		List<Component> out = new ArrayList<>();
		out.add(Component.literal("NativeUI ").withStyle(ChatFormatting.AQUA)
				.append(Component.literal(NativeMath.isNative() ? "native" : "java").withStyle(ChatFormatting.GRAY)));
		out.add(Component.literal("FPS ").withStyle(ChatFormatting.GRAY).append(Component.literal(String.valueOf(mc.getFps()))));
		if (mc.player != null) {
			BlockPos p = mc.player.blockPosition();
			out.add(Component.literal("XYZ ").withStyle(ChatFormatting.GRAY).append(p.getX() + " " + p.getY() + " " + p.getZ()));
			out.add(Component.literal("Facing ").withStyle(ChatFormatting.GRAY).append(mc.player.getDirection().getName()));
		}
		return out;
	}

	@Override
	protected float extraHeight() {
		return 20f;
	}

	@Override
	protected void drawExtra(UIRenderer r, float x, float y, float width) {
		long now = System.nanoTime();
		if (now - lastSample > 100_000_000L) {
			lastSample = now;
			history[head] = Minecraft.getInstance().getFps();
			head = (head + 1) % history.length;
		}
		float max = 30f;
		for (float v : history) max = Math.max(max, v);
		float bw = width / history.length;
		for (int i = 0; i < history.length; i++) {
			float v = history[(head + i) % history.length] / max;
			float bh = Math.max(1f, v * 20f);
			int c = Colors.mix(Colors.DANGER, Colors.SUCCESS, Math.min(1f, v * 1.4f));
			r.roundedRect(x + i * bw, y + 20 - bh, Math.max(0.6f, bw - 0.6f), bh, 0.6f, c, Colors.withAlpha(c, 0.35f));
		}
	}
}
