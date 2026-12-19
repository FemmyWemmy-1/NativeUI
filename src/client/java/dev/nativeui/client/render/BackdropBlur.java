package dev.nativeui.client.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.resource.CrossFrameResourcePool;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import dev.nativeui.client.NativeUIClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

/**
 * Real backdrop blur for glass surfaces ("frosted glass"): what is behind a panel, blurred.
 *
 * <p>The first time a level is needed in a frame, the main framebuffer (the world, or the title
 * panorama, already drawn when GUI elements are submitted) is copied into a private target and
 * blurred on the GPU with three horizontal+vertical box passes ({@code nativeui:post_effect/backdrop_*}),
 * which approximates a Gaussian. Panels then sample that texture inside their rounded shape, using
 * the native core's anti-aliased coverage quads as the mask.
 *
 * <p>Panels see the scene behind the GUI, not other GUI elements; nested glass should use a
 * style without blur ({@link GlassStyle#CHIP} has none). Turn it off globally with
 * {@link #setEnabled} or {@code -Dnativeui.backdropBlur=false}.
 */
public final class BackdropBlur {
	/** Blur strength. Sigma is roughly 4, 8 and 14 framebuffer pixels. */
	public enum Level {
		NONE(null),
		LIGHT("backdrop_light"),
		MEDIUM("backdrop_medium"),
		HEAVY("backdrop_heavy");

		final @Nullable Identifier effect;

		Level(@Nullable String effect) {
			this.effect = effect == null ? null : Identifier.fromNamespaceAndPath("nativeui", effect);
		}
	}

	private static final Map<Level, Slot> SLOTS = new EnumMap<>(Level.class);
	private static final CrossFrameResourcePool POOL = new CrossFrameResourcePool(3);
	private static boolean enabled = !"false".equalsIgnoreCase(System.getProperty("nativeui.backdropBlur"));
	private static long frame;

	private BackdropBlur() {
	}

	public static boolean isEnabled() {
		return enabled;
	}

	public static void setEnabled(boolean on) {
		enabled = on;
	}

	/** Called once per frame by NativeUI. */
	public static void endFrame() {
		frame++;
		POOL.endFrame();
	}

	/**
	 * The blurred backdrop for this frame (captured on first use), or null when disabled or the
	 * effect could not be loaded. Render thread only.
	 */
	static @Nullable Slot acquire(Level level) {
		if (!enabled || level == Level.NONE) return null;
		RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
		if (main.width <= 0 || main.height <= 0) return null;  // minimised window
		Slot slot = SLOTS.computeIfAbsent(level, Slot::new);
		if (slot.failed) return null;
		if (slot.frame != frame) {
			try {
				slot.capture();
				slot.frame = frame;
			} catch (RuntimeException e) {
				slot.failed = true;
				NativeUIClient.LOGGER.error("NativeUI: backdrop blur {} disabled", level, e);
				return null;
			}
		}
		return slot;
	}

	static final class Slot {
		final Level level;
		final Identifier textureId;
		private TextureTarget target;
		private Texture texture;
		long frame = -1;
		boolean failed;

		Slot(Level level) {
			this.level = level;
			this.textureId = Identifier.fromNamespaceAndPath("nativeui", "backdrop/" + level.name().toLowerCase(java.util.Locale.ROOT));
		}

		int width() {
			return target.width;
		}

		int height() {
			return target.height;
		}

		/** The blurred image, for GUI elements that sample it. */
		TextureSetup textureSetup() {
			return TextureSetup.singleTexture(texture.getTextureView(), texture.getSampler());
		}

		// PostChain.process is deprecated in favour of frame-graph passes, but it is what vanilla's
		// own menu blur (GameRenderer.processBlurEffect) still calls for a one-off chain like this.
		@SuppressWarnings("deprecation")
		void capture() {
			Minecraft mc = Minecraft.getInstance();
			RenderTarget main = mc.getMainRenderTarget();
			int w = main.width, h = main.height;
			if (target == null) {
				target = new TextureTarget("NativeUI backdrop " + level, w, h, false);
				texture = new Texture();
				mc.getTextureManager().register(textureId, texture);
			} else if (target.width != w || target.height != h) {
				target.resize(w, h);
			}
			texture.bind(target);
			RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(main.getColorTexture(), target.getColorTexture(), 0, 0, 0, 0, 0, w, h);
			PostChain chain = mc.getShaderManager().getPostChain(level.effect, Set.of(PostChain.MAIN_TARGET_ID));
			if (chain == null) throw new IllegalStateException("post effect " + level.effect + " failed to load");
			chain.process(target, POOL);
		}
	}

	/** Exposes a render target's colour buffer as a regular GUI texture. It does not own it. */
	private static final class Texture extends AbstractTexture {
		void bind(RenderTarget t) {
			this.texture = t.getColorTexture();
			this.textureView = t.getColorTextureView();
			this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
		}

		@Override
		public void close() {
			// The render target owns the GPU texture.
		}
	}
}
