package dev.nativeui.anim;

import dev.nativeui.math.NativeMath;

/**
 * Easing curves (see https://easings.net). Evaluated in native code; ordinals are shared with
 * {@code native/include/nativeui/core.hpp}, so only append new entries at the end.
 */
public enum Easing {
	LINEAR,
	IN_QUAD, OUT_QUAD, IN_OUT_QUAD,
	IN_CUBIC, OUT_CUBIC, IN_OUT_CUBIC,
	IN_QUART, OUT_QUART, IN_OUT_QUART,
	IN_QUINT, OUT_QUINT, IN_OUT_QUINT,
	IN_SINE, OUT_SINE, IN_OUT_SINE,
	IN_EXPO, OUT_EXPO, IN_OUT_EXPO,
	IN_CIRC, OUT_CIRC, IN_OUT_CIRC,
	IN_BACK, OUT_BACK, IN_OUT_BACK,
	IN_ELASTIC, OUT_ELASTIC, IN_OUT_ELASTIC,
	IN_BOUNCE, OUT_BOUNCE, IN_OUT_BOUNCE,
	SMOOTHSTEP, SMOOTHERSTEP,
	/** Material 3 "emphasized": cubic-bezier(0.2, 0, 0, 1). */
	EMPHASIZED,
	/** Fluent "decelerate": cubic-bezier(0.1, 0.9, 0.2, 1). */
	FLUENT;

	public int id() {
		return ordinal();
	}

	public float apply(float t) {
		return NativeMath.ease(this, t);
	}
}
