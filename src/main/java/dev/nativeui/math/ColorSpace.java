package dev.nativeui.math;

/** Colour space used for interpolation. OKLab gives perceptually even, non-muddy blends. */
public enum ColorSpace {
	SRGB,
	LINEAR,
	OKLAB,
	/** OKLab in polar form; hue travels the short way round. Vivid gradients between hues. */
	OKLCH;

	public int id() {
		return ordinal();
	}
}
