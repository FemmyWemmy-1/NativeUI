package dev.nativeui.text;

import java.io.IOException;

/** A font could not be fetched, validated or parsed. */
public class FontLoadException extends IOException {
	public FontLoadException(String message) {
		super(message);
	}

	public FontLoadException(String message, Throwable cause) {
		super(message, cause);
	}
}
