package dev.nativeui.client.overlay;

import dev.nativeui.client.render.UIRenderer;

/**
 * Something drawn on top of the game: on the HUD while playing and/or above any open screen.
 * Register with {@link OverlayManager#add(Overlay)}.
 */
public interface Overlay {
	/**
	 * @param screenWidth  GUI-scaled width
	 * @param screenHeight GUI-scaled height
	 */
	void render(UIRenderer r, float screenWidth, float screenHeight, float delta);

	/** Return true once the overlay should be removed (e.g. after its exit animation). */
	default boolean isFinished() {
		return false;
	}

	/** Drawn on the in-game HUD (hidden with F1 like the rest of the HUD). */
	default boolean showInHud() {
		return true;
	}

	/** Also drawn above open screens (menus, inventories, chat). */
	default boolean showOnScreens() {
		return false;
	}
}
