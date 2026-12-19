package dev.nativeui.client.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

/**
 * Submits a whole NativeUI shape, or a run of glyphs, to Minecraft's GUI renderer as <em>one</em>
 * element carrying all of its quads.
 *
 * <p>Why: an anti-aliased shape is tessellated into many small coverage quads (a blurred panel
 * shadow alone is over a thousand). Submitting each as its own {@code GuiGraphics.fill} makes
 * every one a separate GUI element, and since 1.21.6 the GUI renderer places each new element
 * by testing it against the elements already submitted, which grows with the square of their
 * number: a dashboard-sized screen spent most of each frame there. One element per shape keeps
 * the same pixels and the same draw order (each shape is still ordered against everything it
 * overlaps) with a few hundred elements instead of tens of thousands.
 *
 * <p>Vertices are only built when the GUI renderer asks for them, from geometry that is
 * immutable once cached, so submitting costs one small object per shape.
 */
public final class GuiMesh {
	private GuiMesh() {
	}

	/** The scissor rectangle currently applied by {@code g}, or null. */
	public static @Nullable ScreenRectangle scissor(GuiGraphics g) {
		return g.scissorStack.peek();
	}

	/**
	 * GUI-space bounds of a local-pixel box under {@code pose}, clipped to the scissor, or null if
	 * nothing of it is visible.
	 */
	static @Nullable ScreenRectangle bounds(float minX, float minY, float maxX, float maxY, Matrix3x2fc pose, @Nullable ScreenRectangle scissor) {
		int x0 = (int) Math.floor(minX), y0 = (int) Math.floor(minY);
		int x1 = (int) Math.ceil(maxX), y1 = (int) Math.ceil(maxY);
		if (x1 <= x0 || y1 <= y0) return null;
		ScreenRectangle b = new ScreenRectangle(x0, y0, x1 - x0, y1 - y0).transformMaxBounds(pose);
		if (scissor != null) {
			b = scissor.intersection(b);
			if (b == null) return null;
		}
		return b.width() > 0 && b.height() > 0 ? b : null;
	}

	/** Adds an element to the frame's GUI; false if it has no visible area. */
	public static boolean submit(GuiGraphics g, @Nullable Element e) {
		if (e == null || e.bounds == null) return false;
		g.guiRenderState.submitGuiElement(e);
		RenderStats.elements++;
		return true;
	}

	/** Base of NativeUI's GUI elements: pose, scissor and bounds are fixed at submission. */
	public abstract static class Element implements GuiElementRenderState {
		final Matrix3x2f pose;
		final @Nullable ScreenRectangle scissor;
		@Nullable ScreenRectangle bounds;

		Element(Matrix3x2f pose, @Nullable ScreenRectangle scissor) {
			this.pose = pose;
			this.scissor = scissor;
		}

		@Override
		public @Nullable ScreenRectangle scissorArea() {
			return scissor;
		}

		@Override
		public @Nullable ScreenRectangle bounds() {
			return bounds;
		}
	}

	/**
	 * Coverage quads of one shape filled with a colour, or a vertical gradient sampled from a LUT
	 * between {@code gy0} and {@code gy1} (quads crossing those rows are split so the ramp stays
	 * exact, as before).
	 */
	static final class Shape extends Element {
		private final float[] data;
		private final int count;
		private final float alpha;
		private final int color;
		private final int @Nullable [] lut;
		private final int gy0, gy1;

		Shape(Matrix3x2f pose, @Nullable ScreenRectangle scissor, GeometryCache.Geometry geo, float alpha, int color, int @Nullable [] lut,
			  int gy0, int gy1) {
			super(pose, scissor);
			this.data = geo.data();
			this.count = geo.count();
			this.alpha = alpha;
			this.color = color;
			this.lut = lut;
			this.gy0 = gy0;
			this.gy1 = gy1;
			this.bounds = GuiMesh.bounds(geo.minX(), geo.minY(), geo.maxX(), geo.maxY(), pose, scissor);
		}

		@Override
		public RenderPipeline pipeline() {
			return RenderPipelines.GUI;
		}

		@Override
		public TextureSetup textureSetup() {
			return TextureSetup.noTexture();
		}

		@Override
		public void buildVertices(VertexConsumer vc) {
			float[] d = data;
			for (int i = 0; i < count; i++) {
				int o = i * 5;
				float a = d[o + 4] * alpha;
				if (a < 0.004f) continue;
				float x0 = (int) d[o], y0 = (int) d[o + 1], x1 = (int) d[o + 2], y1 = (int) d[o + 3];
				if (lut == null) {
					quad(vc, x0, y0, x1, y1, Colors.mulAlpha(color, a), Colors.mulAlpha(color, a));
					continue;
				}
				int s0 = (int) y0, end = (int) y1;
				while (s0 < end) {
					int s1 = end;
					if (s0 < gy0 && gy0 < s1) s1 = gy0;
					else if (s0 < gy1 && gy1 < s1) s1 = gy1;
					int c0 = Colors.mulAlpha(sample(lut, s0, gy0, gy1), a);
					int c1 = Colors.mulAlpha(sample(lut, s1, gy0, gy1), a);
					if (Colors.alpha(c0) != 0 || Colors.alpha(c1) != 0) quad(vc, x0, s0, x1, s1, c0, c1);
					s0 = s1;
				}
			}
		}

		private void quad(VertexConsumer vc, float x0, float y0, float x1, float y1, int top, int bottom) {
			RenderStats.vertices += 4;
			vc.addVertexWith2DPose(pose, x0, y0).setColor(top);
			vc.addVertexWith2DPose(pose, x0, y1).setColor(bottom);
			vc.addVertexWith2DPose(pose, x1, y1).setColor(bottom);
			vc.addVertexWith2DPose(pose, x1, y0).setColor(top);
		}

		private static int sample(int[] lut, int y, int gy0, int gy1) {
			if (y <= gy0) return lut[0];
			if (y >= gy1) return lut[lut.length - 1];
			float t = (y - gy0) / (float) (gy1 - gy0);
			return lut[Math.round(t * (lut.length - 1))];
		}
	}

	/**
	 * Coverage quads of one shape textured with the blurred backdrop: each vertex samples the
	 * blurred framebuffer at the screen pixel it lands on, so the frosted image lines up with the
	 * scene behind the panel.
	 */
	static final class Backdrop extends Element {
		private final float[] data;
		private final int count;
		private final float alpha;
		private final TextureSetup texture;
		private final float guiScale;
		private final float texW, texH;

		Backdrop(Matrix3x2f pose, @Nullable ScreenRectangle scissor, GeometryCache.Geometry geo, float alpha, TextureSetup texture,
				 float guiScale, int texW, int texH) {
			super(pose, scissor);
			this.data = geo.data();
			this.count = geo.count();
			this.alpha = alpha;
			this.texture = texture;
			this.guiScale = guiScale;
			this.texW = texW;
			this.texH = texH;
			this.bounds = GuiMesh.bounds(geo.minX(), geo.minY(), geo.maxX(), geo.maxY(), pose, scissor);
		}

		@Override
		public RenderPipeline pipeline() {
			return RenderPipelines.GUI_TEXTURED;
		}

		@Override
		public TextureSetup textureSetup() {
			return texture;
		}

		@Override
		public void buildVertices(VertexConsumer vc) {
			float[] d = data;
			for (int i = 0; i < count; i++) {
				int o = i * 5;
				float a = d[o + 4] * alpha;
				if (a < 0.004f) continue;
				int c = Colors.withAlpha(0xFFFFFF, a);
				RenderStats.vertices += 4;
				float x0 = (int) d[o], y0 = (int) d[o + 1], x1 = (int) d[o + 2], y1 = (int) d[o + 3];
				vertex(vc, x0, y0, c);
				vertex(vc, x0, y1, c);
				vertex(vc, x1, y1, c);
				vertex(vc, x1, y0, c);
			}
		}

		private void vertex(VertexConsumer vc, float x, float y, int color) {
			// Screen pixel this vertex lands on; render targets are stored bottom-up, so V is flipped.
			float sx = (pose.m00() * x + pose.m10() * y + pose.m20()) * guiScale;
			float sy = (pose.m01() * x + pose.m11() * y + pose.m21()) * guiScale;
			vc.addVertexWith2DPose(pose, x, y).setUv(sx / texW, 1f - sy / texH).setColor(color);
		}
	}

	/** Textured quads from one atlas page, e.g. every glyph of one text draw (glow, shadow and fill). */
	public static final class Quads extends Element {
		private final TextureSetup texture;
		private float[] q = new float[8 * 16];
		private int[] colors = new int[16];
		private int n;
		private float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;

		public Quads(Matrix3x2f pose, @Nullable ScreenRectangle scissor, TextureSetup texture) {
			super(pose, scissor);
			this.texture = texture;
		}

		public void add(float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1, int color) {
			if (n == colors.length) {
				q = java.util.Arrays.copyOf(q, q.length * 2);
				colors = java.util.Arrays.copyOf(colors, colors.length * 2);
			}
			int o = n * 8;
			q[o] = x0;
			q[o + 1] = y0;
			q[o + 2] = x1;
			q[o + 3] = y1;
			q[o + 4] = u0;
			q[o + 5] = v0;
			q[o + 6] = u1;
			q[o + 7] = v1;
			colors[n++] = color;
			minX = Math.min(minX, x0);
			minY = Math.min(minY, y0);
			maxX = Math.max(maxX, x1);
			maxY = Math.max(maxY, y1);
		}

		public int size() {
			return n;
		}

		/** Computes the bounds; call once all quads are added, before {@link #submit}. */
		public Quads seal() {
			bounds = n == 0 ? null : GuiMesh.bounds(minX, minY, maxX, maxY, pose, scissor);
			return this;
		}

		@Override
		public RenderPipeline pipeline() {
			return RenderPipelines.GUI_TEXTURED;
		}

		@Override
		public TextureSetup textureSetup() {
			return texture;
		}

		@Override
		public void buildVertices(VertexConsumer vc) {
			RenderStats.vertices += 4 * n;
			for (int i = 0; i < n; i++) {
				int o = i * 8, c = colors[i];
				vc.addVertexWith2DPose(pose, q[o], q[o + 1]).setUv(q[o + 4], q[o + 5]).setColor(c);
				vc.addVertexWith2DPose(pose, q[o], q[o + 3]).setUv(q[o + 4], q[o + 7]).setColor(c);
				vc.addVertexWith2DPose(pose, q[o + 2], q[o + 3]).setUv(q[o + 6], q[o + 7]).setColor(c);
				vc.addVertexWith2DPose(pose, q[o + 2], q[o + 1]).setUv(q[o + 6], q[o + 5]).setColor(c);
			}
		}
	}
}
