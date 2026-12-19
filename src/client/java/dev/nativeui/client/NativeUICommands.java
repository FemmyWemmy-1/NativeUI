package dev.nativeui.client;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.nativeui.anim.AnimationEngine;
import dev.nativeui.client.demo.DemoHud;
import dev.nativeui.client.demo.DemoScreen;
import dev.nativeui.client.overlay.Notification;
import dev.nativeui.client.render.BackdropBlur;
import dev.nativeui.client.render.UIRenderer;
import dev.nativeui.client.text.Fonts;
import dev.nativeui.client.text.TextRenderer;
import dev.nativeui.math.NativeMath;
import dev.nativeui.text.FontRequest;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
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
 *   <li>{@code /nativeui font <family> [weight]}: downloads a font from Fontsource and shows a sample</li>
 *   <li>{@code /nativeui fonts}: lists loaded fonts</li>
 *   <li>{@code /nativeui blur on|off}: toggles backdrop blur behind glass</li>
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
						.then(literal("font").then(argument("family", StringArgumentType.string())
								.executes(c -> loadFont(c.getSource(), StringArgumentType.getString(c, "family"), 400))
								.then(argument("weight", IntegerArgumentType.integer(100, 900))
										.executes(c -> loadFont(c.getSource(), StringArgumentType.getString(c, "family"),
												IntegerArgumentType.getInteger(c, "weight"))))))
						.then(literal("fonts").executes(c -> {
							c.getSource().sendFeedback(Component.literal("Fonts: " + String.join(", ", Fonts.names())));
							return 1;
						}))
						.then(literal("blur").then(literal("on").executes(c -> setBlur(c.getSource(), true)))
								.then(literal("off").executes(c -> setBlur(c.getSource(), false))))
						.then(literal("info").executes(c -> {
							c.getSource().sendFeedback(Component.literal("NativeUI 1.0.0").withStyle(ChatFormatting.AQUA));
							c.getSource().sendFeedback(Component.literal("Math backend: " + NativeMath.describe()));
							c.getSource().sendFeedback(Component.literal("Render: " + UIRenderer.stats()));
							c.getSource().sendFeedback(Component.literal("Last frame: " + dev.nativeui.client.render.RenderStats.summary()));
							c.getSource().sendFeedback(Component.literal("Text: " + TextRenderer.stats()));
							c.getSource().sendFeedback(Component.literal("Backdrop blur: " + (BackdropBlur.isEnabled() ? "on" : "off")));
							c.getSource().sendFeedback(Component.literal("Live animations: " + AnimationEngine.get().liveCount()));
							return 1;
						}))));
	}

	private static int loadFont(FabricClientCommandSource source, String family, int weight) {
		FontRequest request;
		try {
			request = FontRequest.of(family, weight);
		} catch (IllegalArgumentException e) {
			source.sendError(Component.literal(e.getMessage()));
			return 0;
		}
		source.sendFeedback(Component.literal("Fetching " + request + "\u2026").withStyle(ChatFormatting.GRAY));
		Fonts.download(request).whenComplete((font, err) -> {
			if (err != null) {
				Notification.error("Font unavailable", family + ": " + err.getMessage()).show();
				return;
			}
			Notification.builder()
					.title(request.family() + " " + request.weight())
					.message("The quick brown fox jumps over the lazy dog")
					.font(font)
					.type(Notification.Type.SUCCESS)
					.show();
		});
		return 1;
	}

	private static int setBlur(FabricClientCommandSource source, boolean on) {
		BackdropBlur.setEnabled(on);
		source.sendFeedback(Component.literal("Backdrop blur " + (on ? "on" : "off")));
		return 1;
	}

	private static int openDemo() {
		NativeUIClient.openScreenNextTick(DemoScreen::new);
		return 1;
	}
}
