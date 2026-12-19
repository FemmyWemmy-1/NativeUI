package dev.nativeui.dashboard;

import com.mojang.blaze3d.platform.InputConstants;
import dev.nativeui.client.NativeUIClient;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * NativeUI Dashboard: a client-side mod built on NativeUI. Press J (or run {@code /dashboard}) to
 * open the dashboard; its HUD card can be pinned to a corner of the screen while playing.
 */
public final class DashboardMod implements ClientModInitializer {
	public static final String MOD_ID = "nativeui-dashboard";
	public static final Logger LOGGER = LoggerFactory.getLogger("NativeUI Dashboard");

	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static final KeyMapping OPEN = new KeyMapping("key." + MOD_ID + ".open", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, CATEGORY);
	public static final KeyMapping TOGGLE_HUD = new KeyMapping("key." + MOD_ID + ".hud", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), CATEGORY);

	@Override
	public void onInitializeClient() {
		DashboardData.load();
		KeyBindingHelper.registerKeyBinding(OPEN);
		KeyBindingHelper.registerKeyBinding(TOGGLE_HUD);

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.level == null) return;
			Stats.tick(mc);
			while (OPEN.consumeClick()) {
				if (mc.screen == null) mc.setScreen(new DashboardScreen());
			}
			while (TOGGLE_HUD.consumeClick()) {
				DashboardData.settings().hud = !DashboardData.settings().hud;
				DashboardData.save();
				DashboardHud.apply();
			}
		});

		ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> mc.execute(() -> {
			Stats.resetGraphs();
			DashboardHud.apply();
		}));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> mc.execute(DashboardData::onDisconnect));

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
				dispatcher.register(ClientCommandManager.literal("dashboard").executes(ctx -> {
					// The chat screen closes after the command runs, so open on the next tick.
					NativeUIClient.openScreenNextTick(DashboardScreen::new);
					return 1;
				})));
	}
}
