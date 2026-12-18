package dev.nativeui.client.render;

import dev.nativeui.client.text.TextRenderer;
import dev.nativeui.client.text.TextStyle;
import dev.nativeui.math.ColorSpace;
import dev.nativeui.math.NativeMath;
import dev.nativeui.math.QuadBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fStack;

/**
 * Immediate-mode drawing API for NativeUI on top of Minecraft's {@link GuiGraphics}.
 *
 * <p>All coordinates are GUI units (what screens use), as floats. Shapes are tessellated by the
 * native core in <em>framebuffer pixels</em> (GUI units times GUI scale), so edges are
 * anti-aliased at the real screen resolution, and then submitted as plain coloured rectangles
 * through {@code GuiGraphics.fill / fillGradient}, i.e. the regular GUI pipeline, which keeps
 * NativeUI compatible with every other mod and with Minecraft's own layering and blur.
 *
 * <p>Create one per frame with {@link #of(GuiGraphics)}; it is cheap.
 */
public final class UIRenderer {
	private static final GeometryCache CACHE = new GeometryCache(768);
	private static final int LUT_SIZE = 48;
	private static final int[] LUT = new int[LUT_SIZE];
	private static int lutTop;
	private static int lutBottom;
	private static boolean lutValid;
	private static long quadsThisFrame;
	private static long quadsLastFrame;

	private final GuiGraphics g;
	private final Font font;
	private final float scale;
	private final float[] alphaStack = new float[32];
	private int alphaDepth;
	private float alpha = 1f;

	private UIRenderer(GuiGraphics g) {
		this.g = g;
		Minecraft mc = Minecraft.getInstance();
		this.font = mc.font;
		this.scale = Math.max(1, mc.getWindow().getGuiScale());
	}

	public static UIRenderer of(GuiGraphics g) {
		return new UIRenderer(g);
	}

	/** Called once per frame by NativeUI to roll the statistics over. */
	public static void endFrame() {
		quadsLastFrame = quadsThisFrame;
		quadsThisFrame = 0;
	}

	public static String stats() {
		return String.format("%d quads/frame, geometry cache %d entries (%d hits / %d misses)",
				quadsLastFrame, CACHE.size(), CACHE.hits(), CACHE.misses());
	}

	public GuiGraphics graphics() {
		return g;
	}

	public Font font() {
		return font;
	}

	public float guiScale() {
		return scale;
	}

	// ------------------------------------------------------------------ state

	/** Multiplies the opacity of everything drawn until the matching {@link #popAlpha()}. */
	public UIRenderer pushAlpha(float a) {
		alphaStack[alphaDepth++] = alpha;
		alpha *= Math.max(0f, Math.min(1f, a));
		return this;
	}

	public UIRenderer popAlpha() {
		alpha = alphaStack[--alphaDepth];
		return this;
	}

	public float alpha() {
		return alpha;
	}

	public Matrix3x2fStack pose() {
		return g.pose();
	}

	public UIRenderer push() {
		g.pose().pushMatrix();
		return this;
	}

	public UIRenderer pop() {
		g.pose().popMatrix();
		return this;
	}

	public UIRenderer translate(float x, float y) {
		g.pose().translate(x, y);
		return this;
	}

	/** Scales around a pivot point. */
	public UIRenderer scale(float s, float pivotX, float pivotY) {
		g.pose().translate(pivotX, pivotY);
		g.pose().scale(s, s);
		g.pose().translate(-pivotX, -pivotY);
		return this;
	}

	public UIRenderer rotate(float degrees, float pivotX, float pivotY) {
		g.pose().translate(pivotX, pivotY);
		g.pose().rotate((float) Math.toRadians(degrees));
		g.pose().translate(-pivotX, -pivotY);
		return this;
	}

	public UIRenderer scissor(float x, float y, float w, float h) {
		g.enableScissor((int) Math.floor(x), (int) Math.floor(y), (int) Math.ceil(x + w), (int) Math.ceil(y + h));
		return this;
	}

	public UIRenderer endScissor() {
		g.disableScissor();
		return this;
	}

	// ------------------------------------------------------------------ shapes

	public void rect(float x, float y, float w, float h, int color) {
		roundedRect(x, y, w, h, Radii.NONE, color, color);
	}

	public void roundedRect(float x, float y, float w, float h, float radius, int color) {
		roundedRect(x, y, w, h, Radii.all(radius), color, color);
	}

	public void roundedRect(float x, float y, float w, float h, float radius, int colorTop, int colorBottom) {
		roundedRect(x, y, w, h, Radii.all(radius), colorTop, colorBottom);
	}

	/** Anti-aliased rounded rectangle with an optional vertical gradient (blended in OKLab). */
	public void roundedRect(float x, float y, float w, float h, Radii r, int colorTop, int colorBottom) {
		if (w <= 0 || h <= 0 || (Colors.alpha(colorTop) == 0 && Colors.alpha(colorBottom) == 0)) return;
		float s = scale;
		float[] p = {x * s, y * s, w * s, h * s, r.tl() * s, r.tr() * s, r.br() * s, r.bl() * s, 1f};
		draw(CACHE.get(NativeMath.Shape.ROUNDED_RECT, p), colorTop, colorBottom, y * s, (y + h) * s);
	}

	public void circle(float cx, float cy, float radius, int color) {
		roundedRect(cx - radius, cy - radius, radius * 2, radius * 2, radius, color);
	}

	/** Outline of a rounded rectangle, drawn inside its bounds. */
	public void outline(float x, float y, float w, float h, Radii r, float thickness, int colorTop, int colorBottom) {
		if (w <= 0 || h <= 0 || thickness <= 0) return;
		float s = scale;
		float[] p = {x * s, y * s, w * s, h * s, r.tl() * s, r.tr() * s, r.br() * s, r.bl() * s, thickness * s, 1f};
		draw(CACHE.get(NativeMath.Shape.ROUNDED_RING, p), colorTop, colorBottom, y * s, (y + h) * s);
	}

	public void outline(float x, float y, float w, float h, float radius, float thickness, int color) {
		outline(x, y, w, h, Radii.all(radius), thickness, color, color);
	}

	/**
	 * Arc / ring segment with round caps. Angles in degrees, 0 = 12 o'clock, clockwise;
	 * {@code sweep >= 360} draws a full ring.
	 */
	public void arc(float cx, float cy, float radius, float thickness, float startDeg, float sweepDeg, int color) {
		if (thickness <= 0 || sweepDeg == 0) return;
		float s = scale;
		// Quantise the angles so a spinning arc reuses cached geometry instead of re-tessellating every frame.
		float start = Math.round(startDeg * 2f) / 2f;
		float sweep = Math.round(sweepDeg * 2f) / 2f;
		float[] p = {cx * s, cy * s, radius * s, thickness * s, start % 360f, sweep, 1f};
		draw(CACHE.get(NativeMath.Shape.ARC, p), color, color, 0, 0);
	}

	/**
	 * Anti-aliased stroke through {@code points} ({@code x0, y0, x1, y1, ...}) with round caps and
	 * joins, e.g. chevrons, check marks, sparklines. A single point draws a dot.
	 */
	public void stroke(float[] points, float thickness, int color) {
		if (points.length < 2 || thickness <= 0) return;
		float s = scale;
		int n = Math.min(points.length / 2, NativeMath.MAX_POLYLINE_POINTS);
		float[] p = new float[2 + 2 * n];
		p[0] = thickness * s;
		p[1] = 1f;
		for (int i = 0; i < 2 * n; i++) p[2 + i] = points[i] * s;
		draw(CACHE.get(NativeMath.Shape.POLYLINE, p), color, color, 0, 0);
	}

	public void line(float x0, float y0, float x1, float y1, float thickness, int color) {
		stroke(new float[]{x0, y0, x1, y1}, thickness, color);
	}

	/** Soft shadow behind a rounded rectangle. With {@code cutout}, nothing is drawn under the shape itself. */
	public void shadow(float x, float y, float w, float h, Radii r, Shadow shadow, boolean cutout) {
		if (!shadow.isVisible() || w <= 0 || h <= 0) return;
		float s = scale;
		float opacity = Colors.alpha(shadow.color()) / 255f;
		float[] p = {(x + shadow.offsetX()) * s, (y + shadow.offsetY()) * s, w * s, h * s, r.tl() * s, r.tr() * s, r.br() * s,
				r.bl() * s, shadow.blur() * s, shadow.spread() * s, opacity, cutout ? 1f : 0f};
		int opaque = shadow.color() | 0xFF000000;
		draw(CACHE.get(NativeMath.Shape.SHADOW, p), opaque, opaque, 0, 0);
	}

	/** A complete glassmorphism surface: shadow, tinted body, specular sheen and light-catching rim. */
	public void glass(float x, float y, float w, float h, GlassStyle style) {
		glass(x, y, w, h, Radii.all(style.radius()), style);
	}

	public void glass(float x, float y, float w, float h, Radii r, GlassStyle style) {
		if (w <= 0 || h <= 0) return;
		shadow(x, y, w, h, r, style.shadow(), true);
		backdrop(x, y, w, h, r, style.blur());
		roundedRect(x, y, w, h, r, style.tintTop(), style.tintBottom());
		if (style.sheen() > 0f) {
			// Highlight fading out over the top ~55% of the surface, clipped to the same shape.
			float s = scale;
			float[] p = {x * s, y * s, w * s, h * s, r.tl() * s, r.tr() * s, r.br() * s, r.bl() * s, 1f};
			draw(CACHE.get(NativeMath.Shape.ROUNDED_RECT, p), Colors.withAlpha(0xFFFFFF, style.sheen()), 0x00FFFFFF,
					y * s, (y + h * 0.55f) * s);
		}
		if (style.borderWidth() > 0f) {
			outline(x, y, w, h, r, style.borderWidth(), style.borderTop(), style.borderBottom());
		}
	}

	/**
	 * Fills a rounded rectangle with the blurred scene behind it (see {@link BackdropBlur}); the
	 * frosted layer under a glass tint. Does nothing when blur is off.
	 */
	public void backdrop(float x, float y, float w, float h, Radii r, BackdropBlur.Level level) {
		if (w <= 0 || h <= 0 || alpha <= 0.002f || level == BackdropBlur.Level.NONE) return;
		BackdropBlur.Slot slot = BackdropBlur.acquire(level);
		if (slot == null) return;
		float s = scale;
		float[] p = {x * s, y * s, w * s, h * s, r.tl() * s, r.tr() * s, r.br() * s, r.bl() * s, 1f};
		QuadBuffer q = CACHE.get(NativeMath.Shape.ROUNDED_RECT, p);
		if (q.count == 0) return;
		// Quads are in local pixels; the texture is in screen pixels. Map through the current pose
		// (translation and scale; rotation is not supported for backdrops).
		Matrix3x2f m = new Matrix3x2f(g.pose());
		int texW = slot.width(), texH = slot.height();
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		pose.scale(1f / s, 1f / s);
		float[] d = q.data;
		for (int i = 0; i < q.count; i++) {
			int o = i * QuadBuffer.STRIDE;
			float a = d[o + 4] * alpha;
			if (a < 0.004f) continue;
			int x0 = (int) d[o], y0 = (int) d[o + 1], x1 = (int) d[o + 2], y1 = (int) d[o + 3];
			float sx0 = (m.m00 * (x0 / s) + m.m10 * (y0 / s) + m.m20) * s;
			float sy0 = (m.m01 * (x0 / s) + m.m11 * (y0 / s) + m.m21) * s;
			float sx1 = (m.m00 * (x1 / s) + m.m10 * (y1 / s) + m.m20) * s;
			float sy1 = (m.m01 * (x1 / s) + m.m11 * (y1 / s) + m.m21) * s;
			int rw = Math.max(1, Math.round(sx1 - sx0)), rh = Math.max(1, Math.round(sy1 - sy0));
			// Render-target textures are stored bottom-up: sample with V flipped.
			g.blit(RenderPipelines.GUI_TEXTURED, slot.textureId, x0, y0, sx0, texH - sy0, x1 - x0, y1 - y0, rw, -rh, texW, texH,
					Colors.withAlpha(0xFFFFFF, a));
			quadsThisFrame++;
		}
		pose.popMatrix();
	}

	// ------------------------------------------------------------------ text (custom fonts)

	/** Draws text in a {@link TextStyle} (custom font, glow, shadow) with its box's top-left at (x, y). */
	public void text(String text, float x, float y, TextStyle style) {
		TextRenderer.draw(g, text, x, y, style, alpha);
	}

	public void textCentered(String text, float centerX, float y, TextStyle style) {
		TextRenderer.draw(g, text, centerX - TextRenderer.width(text, style) / 2f, y, style, alpha);
	}

	public float textWidth(String text, TextStyle style) {
		return TextRenderer.width(text, style);
	}

	/** Ascender-to-descender height of a style, for vertical centring. */
	public float textHeight(TextStyle style) {
		return TextRenderer.boxHeight(style);
	}

	// ------------------------------------------------------------------ text (vanilla font)

	public int textWidth(String text) {
		return font.width(text);
	}

	public int textWidth(Component text) {
		return font.width(text);
	}

	public int lineHeight() {
		return font.lineHeight;
	}

	public void text(String text, float x, float y, int color) {
		text(Component.literal(text), x, y, color, false);
	}

	public void text(Component text, float x, float y, int color) {
		text(text, x, y, color, false);
	}

	public void text(Component text, float x, float y, int color, boolean shadow) {
		int c = Colors.mulAlpha(color, alpha);
		if (Colors.alpha(c) < 4) return;
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		pose.translate(x, y);
		g.drawString(font, text, 0, 0, c, shadow);
		pose.popMatrix();
	}

	public void text(FormattedCharSequence text, float x, float y, int color, boolean shadow) {
		int c = Colors.mulAlpha(color, alpha);
		if (Colors.alpha(c) < 4) return;
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		pose.translate(x, y);
		g.drawString(font, text, 0, 0, c, shadow);
		pose.popMatrix();
	}

	public void textCentered(Component text, float centerX, float y, int color) {
		text(text, centerX - font.width(text) / 2f, y, color, false);
	}

	/** Text scaled around its top-left corner (e.g. 1.5f for headings). */
	public void textScaled(Component text, float x, float y, float textScale, int color, boolean shadow) {
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		pose.translate(x, y);
		pose.scale(textScale, textScale);
		text(text, 0, 0, color, shadow);
		pose.popMatrix();
	}

	// ------------------------------------------------------------------ internals

	private void draw(QuadBuffer q, int colorTop, int colorBottom, float gradientStart, float gradientEnd) {
		if (q.count == 0 || alpha <= 0.002f) return;
		boolean gradient = colorTop != colorBottom && gradientEnd > gradientStart;
		if (gradient) {
			prepareLut(colorTop, colorBottom);
		}
		int gy0 = Math.round(gradientStart);
		int gy1 = Math.round(gradientEnd);
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		pose.scale(1f / scale, 1f / scale);
		float[] d = q.data;
		for (int i = 0; i < q.count; i++) {
			int o = i * QuadBuffer.STRIDE;
			float a = d[o + 4] * alpha;
			if (a < 0.004f) continue;
			int x0 = (int) d[o], y0 = (int) d[o + 1], x1 = (int) d[o + 2], y1 = (int) d[o + 3];
			if (!gradient) {
				g.fill(x0, y0, x1, y1, Colors.mulAlpha(colorTop, a));
				quadsThisFrame++;
				continue;
			}
			// Split quads at the gradient's ends so the colour ramp stays exact.
			int s0 = y0;
			while (s0 < y1) {
				int s1 = y1;
				if (s0 < gy0 && gy0 < s1) s1 = gy0;
				else if (s0 < gy1 && gy1 < s1) s1 = gy1;
				int c0 = Colors.mulAlpha(sample(s0, gy0, gy1), a);
				int c1 = Colors.mulAlpha(sample(s1, gy0, gy1), a);
				if (Colors.alpha(c0) != 0 || Colors.alpha(c1) != 0) {
					if (c0 == c1) g.fill(x0, s0, x1, s1, c0);
					else g.fillGradient(x0, s0, x1, s1, c0, c1);
					quadsThisFrame++;
				}
				s0 = s1;
			}
		}
		pose.popMatrix();
	}

	private static void prepareLut(int top, int bottom) {
		if (lutValid && lutTop == top && lutBottom == bottom) return;
		NativeMath.gradient(new int[]{top, bottom}, new float[]{0f, 1f}, LUT, ColorSpace.OKLAB);
		lutTop = top;
		lutBottom = bottom;
		lutValid = true;
	}

	private static int sample(int y, int gy0, int gy1) {
		if (y <= gy0) return LUT[0];
		if (y >= gy1) return LUT[LUT_SIZE - 1];
		float t = (y - gy0) / (float) (gy1 - gy0);
		return LUT[Math.round(t * (LUT_SIZE - 1))];
	}
}
