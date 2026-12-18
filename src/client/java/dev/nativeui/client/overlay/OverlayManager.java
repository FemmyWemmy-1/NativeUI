package dev.nativeui.client.overlay;

import dev.nativeui.client.render.UIRenderer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Global registry of dynamic overlays. NativeUI renders it on the HUD (Fabric
 * {@code HudElementRegistry}) and above every screen (Fabric {@code ScreenEvents.afterRender}).
 */
public final class OverlayManager {
	private static final OverlayManager INSTANCE = new OverlayManager();

	private final CopyOnWriteArrayList<Overlay> overlays = new CopyOnWriteArrayList<>();
	private final NotificationStack notifications = new NotificationStack();

	private OverlayManager() {
		overlays.add(notifications);
	}

	public static OverlayManager get() {
		return INSTANCE;
	}

	public NotificationStack notifications() {
		return notifications;
	}

	public <T extends Overlay> T add(T overlay) {
		overlays.addIfAbsent(overlay);
		return overlay;
	}

	public void remove(Overlay overlay) {
		if (overlay != notifications) {
			overlays.remove(overlay);
		}
	}

	public boolean contains(Overlay overlay) {
		return overlays.contains(overlay);
	}

	/** HUD pass. Overlays that also show on screens are skipped here while a screen is open. */
	public void renderHud(GuiGraphics g, DeltaTracker deltaTracker) {
		Minecraft mc = Minecraft.getInstance();
		boolean screenOpen = mc.screen != null;
		UIRenderer r = null;
		for (Overlay o : overlays) {
			if (!o.showInHud() || (screenOpen && o.showOnScreens())) continue;
			if (r == null) r = UIRenderer.of(g);
			// A new stratum per overlay: text drawn earlier in the frame must not end up above our glass.
			g.nextStratum();
			o.render(r, g.guiWidth(), g.guiHeight(), deltaTracker.getGameTimeDeltaPartialTick(false));
		}
		prune();
	}

	/** Screen pass, after the screen itself has rendered. */
	public void renderScreen(GuiGraphics g, float delta) {
		UIRenderer r = null;
		for (Overlay o : overlays) {
			if (!o.showOnScreens()) continue;
			if (r == null) r = UIRenderer.of(g);
			g.nextStratum();
			o.render(r, g.guiWidth(), g.guiHeight(), delta);
		}
		prune();
	}

	private void prune() {
		overlays.removeIf(o -> o != notifications && o.isFinished());
	}
}
