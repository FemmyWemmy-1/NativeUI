package dev.nativeui.anim;

import dev.nativeui.math.ColorSpace;
import dev.nativeui.math.NativeMath;

/** An ARGB colour that cross-fades (in OKLab by default) whenever it is given a new target. */
public final class AnimatedColor {
	private final AnimatedFloat progress;
	private final ColorSpace space;
	private int from;
	private int to;

	private AnimatedColor(int initial, AnimatedFloat progress, ColorSpace space) {
		this.from = initial;
		this.to = initial;
		this.progress = progress.snap(1f);
		this.space = space;
	}

	public static AnimatedColor tween(int initial, long durationMs, Easing easing) {
		return new AnimatedColor(initial, AnimatedFloat.tween(1f, durationMs, easing), ColorSpace.OKLAB);
	}

	public static AnimatedColor spring(int initial, SpringConfig config) {
		return new AnimatedColor(initial, AnimatedFloat.spring(1f, config), ColorSpace.OKLAB);
	}

	public static AnimatedColor of(int initial) {
		return tween(initial, 180, Easing.OUT_CUBIC);
	}

	public AnimatedColor in(ColorSpace space) {
		return new AnimatedColor(get(), progress, space);
	}

	public AnimatedColor to(int target) {
		if (target == to) {
			return this;
		}
		from = get();
		to = target;
		progress.snap(0f).to(1f);
		return this;
	}

	public AnimatedColor snap(int color) {
		from = color;
		to = color;
		progress.snap(1f);
		return this;
	}

	public int get() {
		float t = progress.get();
		if (t >= 1f) {
			return to;
		}
		return NativeMath.lerpColor(from, to, Math.max(0f, t), space);
	}

	public int target() {
		return to;
	}
}
