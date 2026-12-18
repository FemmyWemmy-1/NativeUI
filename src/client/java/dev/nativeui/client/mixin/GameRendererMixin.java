package dev.nativeui.client.mixin;

import dev.nativeui.client.NativeUIClient;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Advances all NativeUI animations once per frame (one batched native call). */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
	@Inject(method = "render", at = @At("HEAD"))
	private void nativeui$frame(DeltaTracker deltaTracker, boolean tick, CallbackInfo ci) {
		NativeUIClient.onFrame();
	}
}
