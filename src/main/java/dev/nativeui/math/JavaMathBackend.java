package dev.nativeui.math;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Pure-Java port of the native core, used only when {@code libnativeui} is unavailable for the
 * running platform (or {@code -Dnativeui.forceJava=true}). Mirrors {@code native/src/*.cpp}
 * line for line; {@code BackendParityTest} checks that both produce the same results.
 */
public final class JavaMathBackend implements MathBackend {
	// animation layout (core.hpp)
	static final int STRIDE = 16;
	static final int A_MODE = 0, A_VALUE = 1, A_VELOCITY = 2, A_TARGET = 3, A_FROM = 4, A_ELAPSED = 5,
			A_DURATION = 6, A_DELAY = 7, A_EASING = 8, A_STIFFNESS = 9, A_DAMPING = 10, A_MASS = 11,
			A_PRECISION = 12, A_FLAGS = 13;

	@Override
	public String name() {
		return "java-fallback";
	}

	@Override
	public boolean isNative() {
		return false;
	}

	// ------------------------------------------------------------------ easing

	private static final double C1 = 1.70158, C2 = C1 * 1.525, C3 = C1 + 1.0;
	private static final double C4 = (2.0 * Math.PI) / 3.0, C5 = (2.0 * Math.PI) / 4.5;

	private static double outBounce(double x) {
		final double n1 = 7.5625, d1 = 2.75;
		if (x < 1.0 / d1) return n1 * x * x;
		if (x < 2.0 / d1) { x -= 1.5 / d1; return n1 * x * x + 0.75; }
		if (x < 2.5 / d1) { x -= 2.25 / d1; return n1 * x * x + 0.9375; }
		x -= 2.625 / d1;
		return n1 * x * x + 0.984375;
	}

	@Override
	public double cubicBezier(double x1, double y1, double x2, double y2, double t) {
		if (t <= 0.0) return 0.0;
		if (t >= 1.0) return 1.0;
		double cx = 3.0 * x1, bx = 3.0 * (x2 - x1) - cx, ax = 1.0 - cx - bx;
		double cy = 3.0 * y1, by = 3.0 * (y2 - y1) - cy, ay = 1.0 - cy - by;
		double s = t;
		boolean solved = false;
		for (int i = 0; i < 8; i++) {
			double err = ((ax * s + bx) * s + cx) * s - t;
			if (Math.abs(err) < 1e-7) { solved = true; break; }
			double d = (3.0 * ax * s + 2.0 * bx) * s + cx;
			if (Math.abs(d) < 1e-6) break;
			s -= err / d;
		}
		if (!solved) {
			double lo = 0.0, hi = 1.0;
			s = t;
			for (int i = 0; i < 32; i++) {
				double x = ((ax * s + bx) * s + cx) * s;
				if (Math.abs(x - t) < 1e-7) break;
				if (x < t) lo = s; else hi = s;
				s = 0.5 * (lo + hi);
			}
		}
		return ((ay * s + by) * s + cy) * s;
	}

	@Override
	public double ease(int type, double x) {
		if (x <= 0.0) return 0.0;
		if (x >= 1.0) return 1.0;
		return switch (type) {
			case 0 -> x;
			case 1 -> x * x;
			case 2 -> 1.0 - (1.0 - x) * (1.0 - x);
			case 3 -> x < 0.5 ? 2.0 * x * x : 1.0 - Math.pow(-2.0 * x + 2.0, 2.0) / 2.0;
			case 4 -> x * x * x;
			case 5 -> 1.0 - Math.pow(1.0 - x, 3.0);
			case 6 -> x < 0.5 ? 4.0 * x * x * x : 1.0 - Math.pow(-2.0 * x + 2.0, 3.0) / 2.0;
			case 7 -> x * x * x * x;
			case 8 -> 1.0 - Math.pow(1.0 - x, 4.0);
			case 9 -> x < 0.5 ? 8.0 * x * x * x * x : 1.0 - Math.pow(-2.0 * x + 2.0, 4.0) / 2.0;
			case 10 -> x * x * x * x * x;
			case 11 -> 1.0 - Math.pow(1.0 - x, 5.0);
			case 12 -> x < 0.5 ? 16.0 * x * x * x * x * x : 1.0 - Math.pow(-2.0 * x + 2.0, 5.0) / 2.0;
			case 13 -> 1.0 - Math.cos((x * Math.PI) / 2.0);
			case 14 -> Math.sin((x * Math.PI) / 2.0);
			case 15 -> -(Math.cos(Math.PI * x) - 1.0) / 2.0;
			case 16 -> Math.pow(2.0, 10.0 * x - 10.0);
			case 17 -> 1.0 - Math.pow(2.0, -10.0 * x);
			case 18 -> x < 0.5 ? Math.pow(2.0, 20.0 * x - 10.0) / 2.0 : (2.0 - Math.pow(2.0, -20.0 * x + 10.0)) / 2.0;
			case 19 -> 1.0 - Math.sqrt(1.0 - x * x);
			case 20 -> Math.sqrt(1.0 - (x - 1.0) * (x - 1.0));
			case 21 -> x < 0.5 ? (1.0 - Math.sqrt(1.0 - Math.pow(2.0 * x, 2.0))) / 2.0
					: (Math.sqrt(1.0 - Math.pow(-2.0 * x + 2.0, 2.0)) + 1.0) / 2.0;
			case 22 -> C3 * x * x * x - C1 * x * x;
			case 23 -> 1.0 + C3 * Math.pow(x - 1.0, 3.0) + C1 * Math.pow(x - 1.0, 2.0);
			case 24 -> x < 0.5 ? (Math.pow(2.0 * x, 2.0) * ((C2 + 1.0) * 2.0 * x - C2)) / 2.0
					: (Math.pow(2.0 * x - 2.0, 2.0) * ((C2 + 1.0) * (x * 2.0 - 2.0) + C2) + 2.0) / 2.0;
			case 25 -> -Math.pow(2.0, 10.0 * x - 10.0) * Math.sin((x * 10.0 - 10.75) * C4);
			case 26 -> Math.pow(2.0, -10.0 * x) * Math.sin((x * 10.0 - 0.75) * C4) + 1.0;
			case 27 -> x < 0.5 ? -(Math.pow(2.0, 20.0 * x - 10.0) * Math.sin((20.0 * x - 11.125) * C5)) / 2.0
					: (Math.pow(2.0, -20.0 * x + 10.0) * Math.sin((20.0 * x - 11.125) * C5)) / 2.0 + 1.0;
			case 28 -> 1.0 - outBounce(1.0 - x);
			case 29 -> outBounce(x);
			case 30 -> x < 0.5 ? (1.0 - outBounce(1.0 - 2.0 * x)) / 2.0 : (1.0 + outBounce(2.0 * x - 1.0)) / 2.0;
			case 31 -> x * x * (3.0 - 2.0 * x);
			case 32 -> x * x * x * (x * (x * 6.0 - 15.0) + 10.0);
			case 33 -> cubicBezier(0.2, 0.0, 0.0, 1.0, x);
			case 34 -> cubicBezier(0.1, 0.9, 0.2, 1.0, x);
			default -> x;
		};
	}

	@Override
	public void easeBatch(int type, float[] in, float[] out, int count) {
		for (int i = 0; i < count; i++) out[i] = (float) ease(type, in[i]);
	}

	// ------------------------------------------------------------------ animation

	@Override
	public void tickAnimations(float[] state, int slots, float dtIn) {
		double frame = dtIn < 0f ? 0.0 : (dtIn > 0.25f ? 0.25 : dtIn);
		for (int i = 0; i < slots; i++) {
			int o = i * STRIDE;
			int mode = (int) state[o + A_MODE];
			if (mode == 0) continue;
			if ((((int) state[o + A_FLAGS]) & 1) != 0) continue;
			double dt = frame;
			if (state[o + A_DELAY] > 0f) {
				double left = (double) state[o + A_DELAY] - dt;
				if (left > 0.0) { state[o + A_DELAY] = (float) left; continue; }
				state[o + A_DELAY] = 0f;
				dt = -left;
			}
			if (mode == 1) stepTween(state, o, dt);
			else if (mode == 2) stepSpring(state, o, dt);
		}
	}

	private void stepTween(float[] s, int o, double dt) {
		double previous = s[o + A_VALUE];
		double duration = s[o + A_DURATION];
		double elapsed = (double) s[o + A_ELAPSED] + dt;
		double t = duration <= 0.0 ? 1.0 : elapsed / duration;
		if (t >= 1.0) {
			elapsed = duration;
			s[o + A_VALUE] = s[o + A_TARGET];
			s[o + A_FLAGS] = 1f;
		} else {
			double from = s[o + A_FROM];
			double eased = ease((int) s[o + A_EASING], t);
			s[o + A_VALUE] = (float) (from + ((double) s[o + A_TARGET] - from) * eased);
			s[o + A_FLAGS] = 0f;
		}
		s[o + A_ELAPSED] = (float) elapsed;
		s[o + A_VELOCITY] = dt > 0.0 ? (float) ((s[o + A_VALUE] - previous) / dt) : 0f;
	}

	private static void stepSpring(float[] s, int o, double dt) {
		double k = s[o + A_STIFFNESS] > 0f ? s[o + A_STIFFNESS] : 1.0;
		double c = s[o + A_DAMPING] >= 0f ? s[o + A_DAMPING] : 0.0;
		double m = s[o + A_MASS] > 0f ? s[o + A_MASS] : 1.0;
		double target = s[o + A_TARGET];
		double x0 = (double) s[o + A_VALUE] - target;
		double v0 = s[o + A_VELOCITY];
		double w0 = Math.sqrt(k / m);
		double zeta = c / (2.0 * Math.sqrt(k * m));
		double x, v;
		if (zeta < 1.0 - 1e-6) {
			double wd = w0 * Math.sqrt(1.0 - zeta * zeta);
			double env = Math.exp(-zeta * w0 * dt);
			double a = x0, b = (v0 + zeta * w0 * x0) / wd;
			double cs = Math.cos(wd * dt), sn = Math.sin(wd * dt);
			x = env * (a * cs + b * sn);
			v = env * ((b * wd - zeta * w0 * a) * cs - (a * wd + zeta * w0 * b) * sn);
		} else if (zeta > 1.0 + 1e-6) {
			double sq = Math.sqrt(zeta * zeta - 1.0);
			double r1 = -w0 * (zeta - sq), r2 = -w0 * (zeta + sq);
			double c2 = (v0 - r1 * x0) / (r2 - r1), c1 = x0 - c2;
			double e1 = Math.exp(r1 * dt), e2 = Math.exp(r2 * dt);
			x = c1 * e1 + c2 * e2;
			v = c1 * r1 * e1 + c2 * r2 * e2;
		} else {
			double a = x0, b = v0 + w0 * x0, env = Math.exp(-w0 * dt);
			x = (a + b * dt) * env;
			v = (b - w0 * (a + b * dt)) * env;
		}
		double precision = s[o + A_PRECISION] > 0f ? s[o + A_PRECISION] : 1e-3;
		if (Math.abs(x) < precision && Math.abs(v) < precision) {
			s[o + A_VALUE] = (float) target;
			s[o + A_VELOCITY] = 0f;
			s[o + A_FLAGS] = 1f;
		} else {
			s[o + A_VALUE] = (float) (target + x);
			s[o + A_VELOCITY] = (float) v;
			s[o + A_FLAGS] = 0f;
		}
	}

	// ------------------------------------------------------------------ colour

	private static double srgbToLinear(double c) {
		return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
	}

	private static double linearToSrgb(double c) {
		c = c < 0.0 ? 0.0 : (c > 1.0 ? 1.0 : c);
		return c <= 0.0031308 ? c * 12.92 : 1.055 * Math.pow(c, 1.0 / 2.4) - 0.055;
	}

	private static int clampByte(double v) {
		long r = Math.round(v * 255.0);
		return (int) (r < 0 ? 0 : (r > 255 ? 255 : r));
	}

	private static int pack(double a, double x, double y, double z) {
		return (clampByte(a) << 24) | (clampByte(x) << 16) | (clampByte(y) << 8) | clampByte(z);
	}

	/** Returns [a, x, y, z] in the requested space. */
	private static double[] toSpace(int argb, int space) {
		double a = ((argb >>> 24) & 0xFF) / 255.0, r = ((argb >> 16) & 0xFF) / 255.0,
				g = ((argb >> 8) & 0xFF) / 255.0, b = (argb & 0xFF) / 255.0;
		if (space == 0) return new double[]{a, r, g, b};
		r = srgbToLinear(r); g = srgbToLinear(g); b = srgbToLinear(b);
		if (space == 1) return new double[]{a, r, g, b};
		double l = 0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b;
		double m = 0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b;
		double s = 0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b;
		double l_ = Math.cbrt(l), m_ = Math.cbrt(m), s_ = Math.cbrt(s);
		double L = 0.2104542553 * l_ + 0.7936177850 * m_ - 0.0040720468 * s_;
		double A = 1.9779984951 * l_ - 2.4285922050 * m_ + 0.4505937099 * s_;
		double B = 0.0259040371 * l_ + 0.7827717662 * m_ - 0.8086757660 * s_;
		if (space == 2) return new double[]{a, L, A, B};
		return new double[]{a, L, Math.sqrt(A * A + B * B), Math.atan2(B, A)};
	}

	private static int fromSpace(double[] c, int space) {
		if (space == 0) return pack(c[0], c[1], c[2], c[3]);
		double x = c[1], y = c[2], z = c[3];
		if (space == 3) {
			double cy = y * Math.cos(z), cz = y * Math.sin(z);
			y = cy;
			z = cz;
		}
		if (space == 2 || space == 3) {
			double l_ = x + 0.3963377774 * y + 0.2158037573 * z;
			double m_ = x - 0.1055613458 * y - 0.0638541728 * z;
			double s_ = x - 0.0894841775 * y - 1.2914855480 * z;
			double l = l_ * l_ * l_, m = m_ * m_ * m_, s = s_ * s_ * s_;
			x = 4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s;
			y = -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s;
			z = -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s;
		}
		return pack(c[0], linearToSrgb(x), linearToSrgb(y), linearToSrgb(z));
	}

	@Override
	public int lerpColor(int a, int b, float tf, int space) {
		double t = tf < 0f ? 0.0 : (tf > 1f ? 1.0 : tf);
		if (t == 0.0) return a;
		if (t == 1.0) return b;
		double[] ca = toSpace(a, space), cb = toSpace(b, space);
		double[] r = {ca[0] + (cb[0] - ca[0]) * t, ca[1] + (cb[1] - ca[1]) * t, ca[2] + (cb[2] - ca[2]) * t, 0.0};
		if (space == 3) {
			double dh = cb[3] - ca[3];
			while (dh > Math.PI) dh -= 2 * Math.PI;
			while (dh < -Math.PI) dh += 2 * Math.PI;
			r[3] = ca[3] + dh * t;
		} else {
			r[3] = ca[3] + (cb[3] - ca[3]) * t;
		}
		return fromSpace(r, space);
	}

	@Override
	public void gradient(int[] colors, float[] stops, int n, int[] out, int samples, int space) {
		if (samples <= 0) return;
		if (n <= 0) { Arrays.fill(out, 0, samples, 0); return; }
		for (int i = 0; i < samples; i++) {
			float p = samples == 1 ? 0f : (float) i / (float) (samples - 1);
			if (n == 1 || p <= stops[0]) { out[i] = colors[0]; continue; }
			if (p >= stops[n - 1]) { out[i] = colors[n - 1]; continue; }
			int k = 0;
			while (k < n - 2 && p > stops[k + 1]) k++;
			float span = stops[k + 1] - stops[k];
			float t = span <= 0f ? 1f : (p - stops[k]) / span;
			out[i] = lerpColor(colors[k], colors[k + 1], t, space);
		}
	}

	@Override
	public int adjustColor(int argb, float dLightness, float chromaScale, float alphaScale) {
		double[] c = toSpace(argb, 3);
		c[0] = c[0] * alphaScale;
		c[1] = Math.min(1.0, Math.max(0.0, c[1] + dLightness));
		c[2] = c[2] * (chromaScale < 0f ? 0.0 : chromaScale);
		return fromSpace(c, 3);
	}

	// ------------------------------------------------------------------ geometry

	private static final float COVERAGE_LEVELS = 128f;

	private static float[] clampRadii(float w, float h, float tl, float tr, float br, float bl) {
		float m = Math.max(0f, Math.min(w, h) * 0.5f);
		return new float[]{clampR(tl, m), clampR(tr, m), clampR(br, m), clampR(bl, m)};
	}

	private static float clampR(float v, float m) {
		return v < 0f ? 0f : (v > m ? m : v);
	}

	static float sdRoundedRect(float px, float py, float x, float y, float w, float h, float[] r) {
		float hw = w * 0.5f, hh = h * 0.5f;
		float qx0 = px - (x + hw), qy0 = py - (y + hh);
		float rad = qx0 > 0f ? (qy0 > 0f ? r[2] : r[1]) : (qy0 > 0f ? r[3] : r[0]);
		float qx = Math.abs(qx0) - hw + rad, qy = Math.abs(qy0) - hh + rad;
		float ox = Math.max(qx, 0f), oy = Math.max(qy, 0f);
		return Math.min(Math.max(qx, qy), 0f) + (float) Math.sqrt(ox * ox + oy * oy) - rad;
	}

	private interface Shape {
		float minX();
		float minY();
		float maxX();
		float maxY();
		float sd(float x, float y);
		/** Appends [a, b] x-intervals in which a non-horizontal boundary may lie for y in [ya, yb]. */
		void bands(float ya, float yb, FloatList out);
	}

	private static final class FloatList {
		float[] v = new float[16];
		int size;

		void add(float a, float b) {
			if (size + 2 > v.length) v = Arrays.copyOf(v, v.length * 2);
			v[size++] = a;
			v[size++] = b;
		}
	}

	private static final class RoundRect implements Shape {
		final float x, y, w, h;
		final float[] r;

		RoundRect(float x, float y, float w, float h, float tl, float tr, float br, float bl) {
			this.x = x;
			this.y = y;
			this.w = Math.max(0f, w);
			this.h = Math.max(0f, h);
			this.r = clampRadii(this.w, this.h, tl, tr, br, bl);
		}

		public float minX() { return x; }
		public float minY() { return y; }
		public float maxX() { return x + w; }
		public float maxY() { return y + h; }

		public float sd(float px, float py) {
			return sdRoundedRect(px, py, x, y, w, h, r);
		}

		private static float arcInset(float radius, float dy) {
			return radius - (float) Math.sqrt(Math.max(0f, radius * radius - dy * dy));
		}

		private float leftAt(float py) {
			if (r[0] > 0f && py < y + r[0]) return x + arcInset(r[0], y + r[0] - py);
			if (r[3] > 0f && py > y + h - r[3]) return x + arcInset(r[3], py - (y + h - r[3]));
			return x;
		}

		private float rightAt(float py) {
			if (r[1] > 0f && py < y + r[1]) return x + w - arcInset(r[1], y + r[1] - py);
			if (r[2] > 0f && py > y + h - r[2]) return x + w - arcInset(r[2], py - (y + h - r[2]));
			return x + w;
		}

		public void bands(float ya, float yb, FloatList out) {
			if (w <= 0f || h <= 0f) return;
			float top = y, bottom = y + h;
			float y0 = Math.max(ya, top), y1 = Math.min(yb, bottom);
			if (y0 > y1) return;
			float[] ys = {y0, y1, top + r[0], bottom - r[3], top + r[1], bottom - r[2]};
			float lMin = 1e30f, lMax = -1e30f, rMin = 1e30f, rMax = -1e30f;
			for (float s : ys) {
				if (s < y0 || s > y1) continue;
				float l = leftAt(s), rr = rightAt(s);
				lMin = Math.min(lMin, l); lMax = Math.max(lMax, l);
				rMin = Math.min(rMin, rr); rMax = Math.max(rMax, rr);
			}
			out.add(lMin, lMax);
			out.add(rMin, rMax);
		}
	}

	private record Difference(Shape a, Shape b) implements Shape {
		public float minX() { return a.minX(); }
		public float minY() { return a.minY(); }
		public float maxX() { return a.maxX(); }
		public float maxY() { return a.maxY(); }

		public float sd(float px, float py) {
			return Math.max(a.sd(px, py), -b.sd(px, py));
		}

		public void bands(float ya, float yb, FloatList out) {
			a.bands(ya, yb, out);
			b.bands(ya, yb, out);
		}
	}

	private static final class Arc implements Shape {
		final float cx, cy, radius, half;
		final boolean full;
		final double midSin, midCos, apSin, apCos;

		Arc(float cx, float cy, float radius, float thickness, float startDeg, float sweepDeg) {
			this.cx = cx;
			this.cy = cy;
			this.radius = radius;
			this.half = Math.max(0f, thickness) * 0.5f;
			double sweep = Math.abs((double) sweepDeg);
			full = sweep >= 360.0;
			double start = sweepDeg < 0f ? startDeg + sweepDeg : startDeg;
			double mid = Math.toRadians(start + sweep * 0.5);
			midSin = Math.sin(mid);
			midCos = Math.cos(mid);
			double ap = Math.toRadians(sweep * 0.5);
			apSin = Math.sin(ap);
			apCos = Math.cos(ap);
		}

		public float minX() { return cx - radius - half; }
		public float minY() { return cy - radius - half; }
		public float maxX() { return cx + radius + half; }
		public float maxY() { return cy + radius + half; }

		public float sd(float px, float py) {
			double dx = px - cx, dy = py - cy;
			if (full) return (float) (Math.abs(Math.sqrt(dx * dx + dy * dy) - radius) - half);
			double qy = dx * midSin - dy * midCos;
			double qx = Math.abs(dx * midCos + dy * midSin);
			if (apCos * qx > apSin * qy) {
				double ex = qx - apSin * radius, ey = qy - apCos * radius;
				return (float) (Math.sqrt(ex * ex + ey * ey) - half);
			}
			return (float) (Math.abs(Math.sqrt(qx * qx + qy * qy) - radius) - half);
		}

		public void bands(float ya, float yb, FloatList out) {
			if (yb < minY() || ya > maxY()) return;
			out.add(minX(), maxX());
		}
	}

	private static final class Polyline implements Shape {
		final float[] p;  // params; points start at index 2
		final int n;
		final float half;
		final float[] boxes;  // per segment: minX, minY, maxX, maxY
		float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;

		Polyline(float[] p, int n, float thickness) {
			this.p = p;
			this.n = n;
			this.half = Math.max(0f, thickness) * 0.5f;
			for (int i = 0; i < n; i++) {
				minX = Math.min(minX, px(i));
				maxX = Math.max(maxX, px(i));
				minY = Math.min(minY, py(i));
				maxY = Math.max(maxY, py(i));
			}
			minX -= half;
			minY -= half;
			maxX += half;
			maxY += half;
			int segments = n > 1 ? n - 1 : 1;
			boxes = new float[4 * segments];
			for (int i = 0; i < segments; i++) {
				int j = n > 1 ? i + 1 : i;
				boxes[4 * i] = Math.min(px(i), px(j));
				boxes[4 * i + 1] = Math.min(py(i), py(j));
				boxes[4 * i + 2] = Math.max(px(i), px(j));
				boxes[4 * i + 3] = Math.max(py(i), py(j));
			}
		}

		private float px(int i) { return p[2 + 2 * i]; }
		private float py(int i) { return p[3 + 2 * i]; }

		public float minX() { return minX; }
		public float minY() { return minY; }
		public float maxX() { return maxX; }
		public float maxY() { return maxY; }

		public float sd(float x, float y) {
			float best = 1e30f;
			int segments = n > 1 ? n - 1 : 1;
			for (int i = 0; i < segments; i++) {
				// Skip segments whose bounding box is already farther away than the best match.
				float ox = Math.max(Math.max(boxes[4 * i] - x, x - boxes[4 * i + 2]), 0f);
				float oy = Math.max(Math.max(boxes[4 * i + 1] - y, y - boxes[4 * i + 3]), 0f);
				if (ox * ox + oy * oy >= best) continue;
				float ax = px(i), ay = py(i);
				float bx = n > 1 ? px(i + 1) : ax, by = n > 1 ? py(i + 1) : ay;
				float abx = bx - ax, aby = by - ay, apx = x - ax, apy = y - ay;
				float len2 = abx * abx + aby * aby;
				float t = len2 > 0f ? (apx * abx + apy * aby) / len2 : 0f;
				t = t < 0f ? 0f : (t > 1f ? 1f : t);
				float dx = apx - abx * t, dy = apy - aby * t;
				best = Math.min(best, dx * dx + dy * dy);
			}
			return (float) Math.sqrt(best) - half;
		}

		public void bands(float ya, float yb, FloatList out) {
			int segments = n > 1 ? n - 1 : 1;
			for (int i = 0; i < segments; i++) {
				int j = n > 1 ? i + 1 : i;
				float y0 = Math.min(py(i), py(j)) - half, y1 = Math.max(py(i), py(j)) + half;
				if (yb < y0 || ya > y1) continue;
				out.add(Math.min(px(i), px(j)) - half, Math.max(px(i), px(j)) + half);
			}
		}
	}

	private static final class Sink {
		final float[] out;
		final int capacity;
		int count;

		Sink(float[] out) {
			this.out = out;
			this.capacity = out.length / QuadBuffer.STRIDE;
		}

		void push(float x0, float y0, float x1, float y1, float a) {
			if (count < capacity) {
				int o = count * QuadBuffer.STRIDE;
				out[o] = x0; out[o + 1] = y0; out[o + 2] = x1; out[o + 3] = y1; out[o + 4] = a;
			}
			count++;
		}
	}

	private static final class Rasterizer {
		final Sink sink;
		final float feather, alphaScale;
		final FloatList bands = new FloatList();
		// runs as (x0, x1, a) triples
		float[] prev = new float[48], cur = new float[48];
		int prevN, curN, prevY;

		Rasterizer(Sink sink, float feather, float alphaScale) {
			this.sink = sink;
			this.feather = feather;
			this.alphaScale = alphaScale;
		}

		void raster(Shape s) {
			if (!(s.maxX() > s.minX()) || !(s.maxY() > s.minY())) return;
			float pad = feather > 0f ? feather : 0f;
			float reach = 1f + pad;
			int yStart = (int) Math.floor(s.minY() - pad), yEnd = (int) Math.ceil(s.maxY() + pad);
			int xStart = (int) Math.floor(s.minX() - pad), xEnd = (int) Math.ceil(s.maxX() + pad);
			prevN = 0;
			prevY = yStart;
			for (int py = yStart; py < yEnd; py++) {
				curN = 0;
				bands.size = 0;
				s.bands(py - reach, py + 1 + reach, bands);
				int nb = mergeBands(xStart, xEnd, reach);
				float yc = py + 0.5f;
				int x = xStart;
				for (int i = 0; i < nb; i++) {
					int ba = (int) bands.v[i * 2], bb = (int) bands.v[i * 2 + 1];
					if (ba > x) emit(x, ba, coverage(s, x + (ba - x) / 2 + 0.5f, yc));
					for (int px = Math.max(x, ba); px < bb; px++) emit(px, px + 1, coverage(s, px + 0.5f, yc));
					x = Math.max(x, bb);
				}
				if (xEnd > x) emit(x, xEnd, coverage(s, x + (xEnd - x) / 2 + 0.5f, yc));
				if (!sameRuns()) {
					flush(py);
					float[] t = prev; prev = cur; cur = t;
					prevN = curN;
					prevY = py;
				}
			}
			flush(yEnd);
		}

		float coverage(Shape s, float px, float py) {
			float d = s.sd(px, py);
			if (feather <= 0f) return d <= 0f ? 1f : 0f;
			float c = 0.5f - d / feather;
			c = c < 0f ? 0f : (c > 1f ? 1f : c);
			return Math.round(c * COVERAGE_LEVELS) / COVERAGE_LEVELS;
		}

		void emit(int x0, int x1, float a) {
			if (a <= 0f || x1 <= x0) return;
			if (curN > 0 && cur[(curN - 1) * 3 + 1] == x0 && cur[(curN - 1) * 3 + 2] == a) {
				cur[(curN - 1) * 3 + 1] = x1;
				return;
			}
			if ((curN + 1) * 3 > cur.length) cur = Arrays.copyOf(cur, cur.length * 2);
			cur[curN * 3] = x0;
			cur[curN * 3 + 1] = x1;
			cur[curN * 3 + 2] = a;
			curN++;
		}

		int mergeBands(int xStart, int xEnd, float reach) {
			int n = bands.size / 2;
			float[] v = bands.v;
			for (int i = 0; i < n; i++) {
				v[i * 2] = Math.max(xStart, (float) Math.floor(v[i * 2] - reach));
				v[i * 2 + 1] = Math.min(xEnd, (float) Math.ceil(v[i * 2 + 1] + reach));
			}
			// insertion sort by start (n is tiny)
			for (int i = 1; i < n; i++) {
				float a = v[i * 2], b = v[i * 2 + 1];
				int j = i - 1;
				while (j >= 0 && v[j * 2] > a) {
					v[(j + 1) * 2] = v[j * 2];
					v[(j + 1) * 2 + 1] = v[j * 2 + 1];
					j--;
				}
				v[(j + 1) * 2] = a;
				v[(j + 1) * 2 + 1] = b;
			}
			int m = 0;
			for (int i = 0; i < n; i++) {
				float a = v[i * 2], b = v[i * 2 + 1];
				if (b <= a) continue;
				if (m > 0 && a <= v[(m - 1) * 2 + 1]) {
					v[(m - 1) * 2 + 1] = Math.max(v[(m - 1) * 2 + 1], b);
				} else {
					v[m * 2] = a;
					v[m * 2 + 1] = b;
					m++;
				}
			}
			return m;
		}

		boolean sameRuns() {
			if (prevN != curN) return false;
			for (int i = 0; i < curN * 3; i++) if (prev[i] != cur[i]) return false;
			return true;
		}

		void flush(int yEnd) {
			for (int i = 0; i < prevN; i++) {
				sink.push(prev[i * 3], prevY, prev[i * 3 + 1], yEnd, prev[i * 3 + 2] * alphaScale);
			}
			prevN = 0;
		}
	}

	@Override
	public float signedDistance(float px, float py, float[] p) {
		return sdRoundedRect(px, py, p[0], p[1], p[2], p[3], clampRadii(p[2], p[3], p[4], p[5], p[6], p[7]));
	}

	@Override
	public int roundedRect(float[] p, float[] out) {
		Sink sink = new Sink(out);
		new Rasterizer(sink, p[8], 1f).raster(new RoundRect(p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7]));
		return sink.count;
	}

	@Override
	public int roundedRing(float[] p, float[] out) {
		Sink sink = new Sink(out);
		RoundRect outer = new RoundRect(p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7]);
		float t = Math.max(0f, p[8]);
		RoundRect inner = new RoundRect(p[0] + t, p[1] + t, p[2] - 2 * t, p[3] - 2 * t,
				Math.max(0f, outer.r[0] - t), Math.max(0f, outer.r[1] - t), Math.max(0f, outer.r[2] - t), Math.max(0f, outer.r[3] - t));
		Shape shape = (inner.w <= 0f || inner.h <= 0f) ? outer : new Difference(outer, inner);
		new Rasterizer(sink, p[9], 1f).raster(shape);
		return sink.count;
	}

	@Override
	public int arc(float[] p, float[] out) {
		Sink sink = new Sink(out);
		if (p[5] == 0f || p[3] <= 0f) return 0;
		new Rasterizer(sink, p[6], 1f).raster(new Arc(p[0], p[1], p[2], p[3], p[4], p[5]));
		return sink.count;
	}

	@Override
	public int polyline(float[] p, float[] out) {
		if (p.length < 4) throw new IllegalArgumentException("array too short");
		Sink sink = new Sink(out);
		int n = Math.min((p.length - 2) / 2, NativeMath.MAX_POLYLINE_POINTS);
		if (!(p[0] > 0f)) return 0;
		for (int i = 2; i < 2 + 2 * n; i++) {
			if (!Float.isFinite(p[i])) return 0;
		}
		new Rasterizer(sink, p[1], 1f).raster(new Polyline(p, n, p[0]));
		return sink.count;
	}

	@Override
	public int shadow(float[] p, float[] out) {
		Sink sink = new Sink(out);
		float x = p[0], y = p[1], w = p[2], h = p[3], blur = p[8], spread = p[9];
		float opacity = Math.min(1f, Math.max(0f, p[10]));
		boolean cutout = p[11] >= 0.5f;
		RoundRect base = new RoundRect(x, y, w, h, p[4], p[5], p[6], p[7]);
		RoundRect hole = new RoundRect(x + 1, y + 1, w - 2, h - 2, Math.max(0f, base.r[0] - 1), Math.max(0f, base.r[1] - 1),
				Math.max(0f, base.r[2] - 1), Math.max(0f, base.r[3] - 1));
		List<float[]> layers = new ArrayList<>();
		if (blur <= 0.5f) {
			layers.add(new float[]{spread, opacity});
		} else {
			int count = Math.max(2, Math.min(16, (int) Math.round(blur / 2.0f)));
			double sigma = blur * 0.5, step = 2.0 * blur / count;
			double[] edge = new double[count], target = new double[count], alpha = new double[count];
			for (int k = 0; k < count; k++) {
				edge[k] = spread - blur + step * (k + 1);
				double mid = edge[k] - step * 0.5 - spread;
				target[k] = opacity * 0.5 * erfc(mid / (sigma * 1.4142135623730951));
			}
			alpha[count - 1] = target[count - 1];
			for (int k = count - 2; k >= 0; k--) {
				double outer = target[k + 1];
				alpha[k] = outer >= 1.0 ? 0.0 : Math.max(0.0, 1.0 - (1.0 - target[k]) / (1.0 - outer));
			}
			for (int k = 0; k < count; k++) {
				if (cutout && edge[k] <= 0.0) continue;
				layers.add(new float[]{(float) edge[k], (float) alpha[k]});
			}
		}
		for (float[] l : layers) {
			float e = l[0], a = l[1];
			if (a <= 0f) continue;
			RoundRect shape = new RoundRect(x - e, y - e, w + 2 * e, h + 2 * e, Math.max(0f, base.r[0] + e),
					Math.max(0f, base.r[1] + e), Math.max(0f, base.r[2] + e), Math.max(0f, base.r[3] + e));
			if (shape.w <= 0f || shape.h <= 0f) continue;
			Shape s = (cutout && hole.w > 0f && hole.h > 0f) ? new Difference(shape, hole) : shape;
			new Rasterizer(sink, 0f, a).raster(s);
		}
		return sink.count;
	}

	/** Complementary error function (W. J. Cody's rational approximation, |error| < 1.2e-7). */
	static double erfc(double x) {
		double z = Math.abs(x);
		double t = 1.0 / (1.0 + 0.5 * z);
		double r = t * Math.exp(-z * z - 1.26551223 + t * (1.00002368 + t * (0.37409196 + t * (0.09678418
				+ t * (-0.18628806 + t * (0.27886807 + t * (-1.13520398 + t * (1.48851587
				+ t * (-0.82215223 + t * 0.17087277)))))))));
		return x >= 0 ? r : 2.0 - r;
	}

	// ------------------------------------------------------------------ layout

	private static float clampMain(float v, float mn, float mx) {
		if (mx > 0f && v > mx) v = mx;
		if (v < mn) v = mn;
		return v < 0f ? 0f : v;
	}

	@Override
	public void flexLayout(float[] c, float[] items, int count, float[] out) {
		if (count <= 0) return;
		boolean column = c[0] >= 0.5f;
		float mainSize = c[1], crossSize = c[2], gap = c[3];
		float padMainStart = c[4], padMainEnd = c[5], padCrossStart = c[6], padCrossEnd = c[7];
		int justify = (int) c[8], align = (int) c[9];
		float innerMain = Math.max(0f, mainSize - padMainStart - padMainEnd);
		float innerCross = Math.max(0f, crossSize - padCrossStart - padCrossEnd);
		float gaps = gap * (count - 1);
		float[] size = new float[count];
		boolean[] frozen = new boolean[count];
		for (int i = 0; i < count; i++) size[i] = clampMain(items[i * 6], items[i * 6 + 4], items[i * 6 + 5]);

		for (int iteration = 0; iteration < count + 1; iteration++) {
			float used = gaps, growSum = 0f, shrinkSum = 0f;
			for (int i = 0; i < count; i++) {
				int o = i * 6;
				used += frozen[i] ? size[i] : clampMain(items[o], 0f, 0f);
				if (!frozen[i]) { growSum += items[o + 1]; shrinkSum += items[o + 2] * items[o]; }
			}
			float free = innerMain - used;
			boolean anyFrozen = false;
			for (int i = 0; i < count; i++) {
				if (frozen[i]) continue;
				int o = i * 6;
				float target = items[o];
				if (free > 0f && growSum > 0f) target += free * (items[o + 1] / growSum);
				else if (free < 0f && shrinkSum > 0f) target += free * (items[o + 2] * items[o] / shrinkSum);
				float clamped = clampMain(target, items[o + 4], items[o + 5]);
				size[i] = clamped;
				if (clamped != target && (free > 0f ? growSum > 0f : shrinkSum > 0f)) { frozen[i] = true; anyFrozen = true; }
			}
			if (!anyFrozen) break;
		}

		float total = gaps;
		for (int i = 0; i < count; i++) total += size[i];
		float remaining = innerMain - total;
		float cursor = padMainStart, spacing = gap;
		if (remaining > 0f) {
			switch (justify) {
				case 1 -> cursor += remaining * 0.5f;
				case 2 -> cursor += remaining;
				case 3 -> {
					if (count > 1) spacing += remaining / (count - 1);
					else cursor += remaining * 0.5f;
				}
				case 4 -> {
					float s = remaining / count;
					cursor += s * 0.5f;
					spacing += s;
				}
				case 5 -> {
					float s = remaining / (count + 1);
					cursor += s;
					spacing += s;
				}
				default -> {
				}
			}
		}
		for (int i = 0; i < count; i++) {
			float cs = items[i * 6 + 3];
			if (align == 3 || cs <= 0f) cs = innerCross;
			cs = Math.min(cs, innerCross);
			float crossPos = padCrossStart;
			if (align == 1) crossPos += (innerCross - cs) * 0.5f;
			else if (align == 2) crossPos += innerCross - cs;
			int o = i * 4;
			if (column) { out[o] = crossPos; out[o + 1] = cursor; out[o + 2] = cs; out[o + 3] = size[i]; }
			else { out[o] = cursor; out[o + 1] = crossPos; out[o + 2] = size[i]; out[o + 3] = cs; }
			cursor += size[i] + spacing;
		}
	}

	// ------------------------------------------------------------------ blur (port of blur.cpp)

	@Override
	public void blurImage(int[] argb, int w, int h, float sigma) {
		if (w <= 0 || h <= 0 || sigma < 0.3f) return;
		if ((long) w * h > argb.length) throw new IllegalArgumentException("image larger than array");
		int[] radii = boxesForGauss(sigma);
		int n = w * h;
		float[] pa = new float[n], pr = new float[n], pg = new float[n], pb = new float[n], tmp = new float[n];
		for (int i = 0; i < n; i++) {
			int c = argb[i];
			float a = (c >>> 24);
			float k = a / 255f;
			pa[i] = a;
			pr[i] = ((c >> 16) & 0xFF) * k;
			pg[i] = ((c >> 8) & 0xFF) * k;
			pb[i] = (c & 0xFF) * k;
		}
		blurPlane(pa, tmp, w, h, radii);
		blurPlane(pr, tmp, w, h, radii);
		blurPlane(pg, tmp, w, h, radii);
		blurPlane(pb, tmp, w, h, radii);
		for (int i = 0; i < n; i++) {
			float a = pa[i];
			float un = a > 0.5f ? 255f / a : 0f;
			argb[i] = (toByte(a) << 24) | (toByte(pr[i] * un) << 16) | (toByte(pg[i] * un) << 8) | toByte(pb[i] * un);
		}
	}

	static int[] boxesForGauss(float sigma) {
		int n = 3;
		double wIdeal = Math.sqrt(12.0 * sigma * sigma / n + 1.0);
		int wl = (int) Math.floor(wIdeal);
		if (wl % 2 == 0) wl--;
		int wu = wl + 2;
		double mIdeal = (12.0 * sigma * sigma - n * wl * wl - 4.0 * n * wl - 3.0 * n) / (-4.0 * wl - 4.0);
		long m = Math.round(mIdeal);
		int[] radii = new int[n];
		for (int i = 0; i < n; i++) radii[i] = ((i < m ? wl : wu) - 1) / 2;
		return radii;
	}

	private static void blurPlane(float[] plane, float[] tmp, int w, int h, int[] radii) {
		for (int pass = 0; pass < 3; pass++) {
			for (int y = 0; y < h; y++) boxLine(plane, tmp, y * w, w, 1, radii[pass]);
			for (int x = 0; x < w; x++) boxLine(tmp, plane, x, h, w, radii[pass]);
		}
	}

	/** One clamped box pass over n samples starting at {@code base}, {@code step} apart. */
	private static void boxLine(float[] in, float[] out, int base, int n, int step, int r) {
		if (r <= 0) {
			for (int i = 0; i < n; i++) out[base + i * step] = in[base + i * step];
			return;
		}
		float inv = 1f / (2 * r + 1);
		double acc = 0;
		for (int i = -r; i <= r; i++) acc += in[base + Math.max(0, Math.min(n - 1, i)) * step];
		for (int i = 0; i < n; i++) {
			out[base + i * step] = (float) (acc * inv);
			acc += in[base + Math.min(n - 1, i + r + 1) * step] - in[base + Math.max(0, i - r) * step];
		}
	}

	private static int toByte(float v) {
		long r = Math.round((double) v);
		return (int) (r < 0 ? 0 : Math.min(255, r));
	}
}
