package dev.nativeui.layout;

public record Insets(float top, float right, float bottom, float left) {
	public static final Insets NONE = new Insets(0, 0, 0, 0);

	public static Insets all(float v) {
		return new Insets(v, v, v, v);
	}

	public static Insets of(float vertical, float horizontal) {
		return new Insets(vertical, horizontal, vertical, horizontal);
	}

	public float horizontal() {
		return left + right;
	}

	public float vertical() {
		return top + bottom;
	}
}
