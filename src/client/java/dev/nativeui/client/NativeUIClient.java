package dev.nativeui.client;

import dev.nativeui.anim.AnimationEngine;
import dev.nativeui.client.overlay.OverlayManager;
import dev.nativeui.client.render.BackdropBlur;
import dev.nativeui.client.render.UIRenderer;
import dev.nativeui.client.text.TextRenderer;
import dev.nativeui.math.NativeMath;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.Supplier;

/** NativeUI client bootstrap: loads the native core and hooks overlays into HUD and screens. */
public final class NativeUIClient implements ClientModInitializer {
	public static final String MOD_ID = "nativeui";
	public static final Logger LOGGER = LoggerFactory.getLogger("NativeUI");

	private static Supplier<Screen> pendingScreen;

	@Override
	public void onInitializeClient() {
		LOGGER.info("NativeUI math backend: {}", NativeMath.describe());

		// Parse the bundled fonts in the background now, so the first screen that uses them does not
		// stall the render thread while it reads and validates them. (Fonts is thread-safe.)
		Thread preload = new Thread(() -> {
			dev.nativeui.client.text.Fonts.inter();
			dev.nativeui.client.text.Fonts.interSemiBold();
			dev.nativeui.client.text.Fonts.interBold();
		}, "NativeUI font preload");
		preload.setDaemon(true);
		preload.start();

		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "overlays"),
				(graphics, deltaTracker) -> OverlayManager.get().renderHud(graphics, deltaTracker));

		ScreenEvents.AFTER_INIT.register((client, screen, width, height) ->
				ScreenEvents.afterRender(screen).register((s, graphics, mouseX, mouseY, delta) ->
						OverlayManager.get().renderScreen(graphics, delta)));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			Supplier<Screen> next = pendingScreen;
			if (next != null) {
				pendingScreen = null;
				client.setScreen(next.get());
			}
		});

		NativeUICommands.register();

		if (Boolean.getBoolean("nativeui.debug.showcase")) {
			// Development aid: open the showcase over the title screen, with toasts and the HUD card.
			ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
				if (screen instanceof net.minecraft.client.gui.screens.TitleScreen && !showcaseOpened) {
					showcaseOpened = true;
					openScreenNextTick(dev.nativeui.client.demo.DemoScreen::new);
					dev.nativeui.client.overlay.Notification.success("NativeUI loaded", NativeMath.describe()).show();
					dev.nativeui.client.overlay.Notification.info("Glass toasts", "They stack, time out and slide away.").show();
				}
			});
		}
	}

	private static boolean showcaseOpened;

	/** Called at the start of every rendered frame (GameRenderer mixin). */
	public static void onFrame() {
		AnimationEngine.get().frame();
		UIRenderer.endFrame();
		dev.nativeui.client.render.RenderStats.endFrame();
		TextRenderer.endFrame();
		BackdropBlur.endFrame();
	}

	/**
	 * Opens a screen on the next client tick. Use this from chat commands, where opening a screen
	 * directly would be undone by the chat screen closing itself.
	 */
	public static void openScreenNextTick(Supplier<Screen> screen) {
		pendingScreen = screen;
	}
}
