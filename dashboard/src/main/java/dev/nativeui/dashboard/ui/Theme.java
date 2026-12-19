package dev.nativeui.dashboard.ui;

import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.GlassStyle;
import dev.nativeui.client.text.Fonts;
import dev.nativeui.client.text.TextStyle;
import dev.nativeui.client.ui.GlassPanel;
import dev.nativeui.client.ui.Label;
import dev.nativeui.client.ui.Spacer;
import dev.nativeui.client.ui.UIComponent;
import dev.nativeui.client.ui.UIContainer;

/** Shared look of the dashboard: text styles, card glass and a card factory. */
public final class Theme {
	public static final GlassStyle WINDOW = GlassStyle.DARK.withRadius(12f);
	/** Cards sit on the window's glass, so they are a lighter tint without their own backdrop blur. */
	public static final GlassStyle CARD = GlassStyle.CHIP.withRadius(8f);

	public static final TextStyle TITLE = TextStyle.of(Fonts.interBold(), 15f, Colors.TEXT).withGlow(0x807FA8FF, 2.5f);
	public static final TextStyle SUBTITLE = TextStyle.of(null, 8f, Colors.TEXT_MUTED);
	public static final TextStyle CARD_TITLE = TextStyle.of(Fonts.interSemiBold(), 8.5f, Colors.TEXT).withTracking(0.3f);
	public static final TextStyle KEY = TextStyle.of(null, 7.5f, Colors.TEXT_MUTED);
	public static final TextStyle VALUE = TextStyle.of(Fonts.interSemiBold(), 7.5f, Colors.TEXT);
	public static final TextStyle SMALL = TextStyle.of(null, 6.5f, Colors.TEXT_MUTED);
	public static final TextStyle BIG = TextStyle.of(Fonts.interBold(), 13f, Colors.TEXT);
	public static final TextStyle BUTTON = TextStyle.of(Fonts.interSemiBold(), 8.5f, Colors.TEXT);

	private Theme() {
	}

	/** A titled glass card; {@code extra} goes to the right of the title (e.g. a dropdown). */
	public static GlassPanel card(String title, UIComponent extra, UIComponent... content) {
		GlassPanel card = GlassPanel.of(CARD);
		card.padding(7).gap(4);
		UIContainer header = UIContainer.row().gap(4).add(Label.of(title).style(CARD_TITLE), Spacer.flexible());
		if (extra != null) header.add(extra);
		card.add(header);
		card.add(content);
		return card;
	}
}
