package dev.nativeui.client;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.nativeui.anim.AnimationEngine;
import dev.nativeui.client.demo.DemoHud;
import dev.nativeui.client.demo.DemoScreen;
import dev.nativeui.client.overlay.Notification;
import dev.nativeui.client.render.UIRenderer;
import dev.nativeui.math.NativeMath;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

/**
 * {@code /nativeui} client commands:
 * <ul>
 *   <li>{@code /nativeui} or {@code /nativeui demo}: opens the component showcase</li>
 *   <li>{@code /nativeui hud}: toggles the live glass HUD overlay</li>
 *   <li>{@code /nativeui toast <message>}: shows a notification</li>
 *   <li>{@code /nativeui info}: prints the native backend and render statistics</li>
 * </ul>
 */
final class NativeUICommands {
	private NativeUICommands() {
	}

	static void register() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
				literal("nativeui")
						.executes(c -> openDemo())
						.then(literal("demo").executes(c -> openDemo()))
						.then(literal("hud").executes(c -> {
							DemoHud.toggle();
							return 1;
						}))
						.then(literal("toast").then(argument("message", StringArgumentType.greedyString()).executes(c -> {
							Notification.info("NativeUI", StringArgumentType.getString(c, "message")).show();
							return 1;
						})))
						.then(literal("info").executes(c -> {
							c.getSource().sendFeedback(Component.literal("NativeUI 1.0.0").withStyle(ChatFormatting.AQUA));
							c.getSource().sendFeedback(Component.literal("Math backend: " + NativeMath.describe()));
							c.getSource().sendFeedback(Component.literal("Render: " + UIRenderer.stats()));
							c.getSource().sendFeedback(Component.literal("Live animations: " + AnimationEngine.get().liveCount()));
							return 1;
						}))));
	}

	private static int openDemo() {
		NativeUIClient.openScreenNextTick(DemoScreen::new);
		return 1;
	}
}
