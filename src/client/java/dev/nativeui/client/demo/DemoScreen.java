package dev.nativeui.client.demo;

import dev.nativeui.client.overlay.Notification;
import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.BackdropBlur;
import dev.nativeui.client.render.GlassStyle;
import dev.nativeui.client.screen.NativeUIScreen;
import dev.nativeui.client.text.Fonts;
import dev.nativeui.client.text.TextStyle;
import dev.nativeui.client.text.UIFont;
import dev.nativeui.client.ui.GlassButton;
import dev.nativeui.client.ui.GlassPanel;
import dev.nativeui.client.ui.Label;
import dev.nativeui.client.ui.ProgressBar;
import dev.nativeui.client.ui.ProgressRing;
import dev.nativeui.client.ui.Separator;
import dev.nativeui.client.ui.Slider;
import dev.nativeui.client.ui.Spacer;
import dev.nativeui.client.ui.Spinner;
import dev.nativeui.client.ui.ContextMenu;
import dev.nativeui.client.ui.Dropdown;
import dev.nativeui.client.ui.TextField;
import dev.nativeui.client.ui.Toggle;
import dev.nativeui.client.ui.UIContainer;
import dev.nativeui.layout.Align;
import dev.nativeui.math.NativeMath;
import dev.nativeui.text.FontRequest;
import net.minecraft.network.chat.Component;

import java.util.List;

/** {@code /nativeui demo}: a tour of the components. */
public final class DemoScreen extends NativeUIScreen {
	private static final GlassStyle BASE = GlassStyle.DARK.withRadius(12f);
	private static final GlassStyle FROSTED = GlassStyle.FROSTED.withRadius(12f)
			.withTint(0x5AB4C2DC, 0x46808CA8);

	private static final TextStyle TITLE = TextStyle.DEFAULT.withFont(Fonts.interBold()).withSize(17).withColor(Colors.TEXT)
			.withGlow(0x907FA8FF, 2.5f);
	private static final TextStyle SUBTITLE = TextStyle.DEFAULT.withSize(8.5f).withColor(Colors.TEXT_MUTED);
	private static final TextStyle BUTTON = TextStyle.DEFAULT.withFont(Fonts.interSemiBold()).withSize(10).withColor(Colors.TEXT)
			.withShadow(0x60000000, 0.5f);
	private static final TextStyle PREVIEW = TextStyle.DEFAULT.withSize(12).withColor(Colors.TEXT);
	private static final List<String> FONT_PRESETS = List.of("Inter", "Space Grotesk", "Playfair Display", "JetBrains Mono", "Lobster",
			"Fira Code", "Poppins", "Roboto Slab", "Caveat", "Orbitron");
	private static String fontFamily = "Inter";

	private static UIFont fontFor(String family) {
		return family.equalsIgnoreCase("Inter") ? Fonts.inter() : Fonts.remote(FontRequest.of(family));
	}

	/** The preset spelled like {@code family}, or null. */
	private static String preset(String family) {
		return FONT_PRESETS.stream().filter(f -> f.equalsIgnoreCase(family)).findFirst().orElse(null);
	}

	private static String previewText() {
		UIFont font = fontFor(fontFamily);
		if (font.failure() != null) return fontFamily + " failed to load";
		if (!font.isLoaded()) return "Downloading " + fontFamily + "\u2026";
		return fontFamily + " \u00B7 The quick brown fox";
	}

	/** Switches the preview to a family, downloading it from Fontsource if needed. */
	private static void showFont(Label preview, String family) {
		UIFont font;
		try {
			font = fontFor(family);
		} catch (IllegalArgumentException e) {
			Notification.error("Not a font name", e.getMessage()).show();
			return;
		}
		fontFamily = family;
		preview.style(PREVIEW.withFont(font));
		if (!font.isLoaded()) {
			Fonts.download(FontRequest.of(family)).whenComplete((f, err) -> {
				if (err != null) Notification.error("Font unavailable", family + ": " + err.getMessage()).show();
				else Notification.builder().type(Notification.Type.SUCCESS).title("Font loaded")
						.message(family + " from Fontsource").font(f).show();
			});
		}
	}

	public DemoScreen() {
		super(Component.literal("NativeUI"));
	}

	@Override
	protected UIContainer build() {
		GlassPanel panel = GlassPanel.of(BASE);
		panel.padding(12).gap(6).width(400);

		boolean nat = NativeMath.isNative();
		Label backend = new Label(Component.literal(nat ? "\u25CF native" : "\u25CF java"))
				.color(nat ? Colors.SUCCESS : Colors.WARNING);
		UIContainer header = UIContainer.row().gap(6).add(
				UIContainer.column().gap(2).add(
						Label.of("NativeUI").style(TITLE),
						Label.of("glass \u00B7 springs \u00B7 native math \u00B7 custom fonts").style(SUBTITLE)),
				Spacer.flexible(),
				backend);

		UIContainer buttons = UIContainer.row().gap(5).add(
				GlassButton.accent("Success", Colors.SUCCESS,
						b -> Notification.success("Saved", "Everything went fine. This toast slides in and re-flows the stack.").show())
						.textStyle(BUTTON).grow(1),
				GlassButton.of("Info", b -> Notification.info("Heads up", "Notifications stack, time out and animate out.").show())
						.textStyle(BUTTON).grow(1),
				GlassButton.accent("Error", Colors.DANGER,
						b -> Notification.error("Oops", "Something failed (not really).").show()).textStyle(BUTTON).grow(1));

		ProgressBar bar = new ProgressBar().grow(1);
		ProgressRing ring = new ProgressRing(36).color(Colors.CYAN);
		bar.progress(0.42f);
		ring.progress(0.42f);
		UIContainer progressRow = UIContainer.row().gap(10).add(bar, ring, new Spinner(16));

		Slider progress = Slider.of("Progress", 0f, 1f, 0.42f, v -> {
			bar.progress(v);
			ring.progress(v);
		}).format(v -> Math.round(v * 100) + "%");

		Slider radius = Slider.of("Corner radius", 0f, 24f, 12f, v -> panel.style(panel.style().withRadius(v)))
				.step(1f).format(v -> String.valueOf(Math.round(v))).accent(Colors.VIOLET);

		Toggle frosted = Toggle.of("Frosted glass", false,
				v -> panel.animateStyle((v ? FROSTED : BASE).withRadius(panel.style().radius()))).accent(Colors.CYAN);
		Toggle hud = Toggle.of("Live HUD overlay", DemoHud.active(), DemoHud::set);
		Toggle blur = Toggle.of("Backdrop blur", BackdropBlur.isEnabled(), BackdropBlur::setEnabled).accent(Colors.VIOLET);

		UIContainer left = UIContainer.column().gap(5).add(buttons, frosted, blur, hud, radius);
		MotionLab lab = new MotionLab();
		UIContainer right = UIContainer.column().gap(5).add(progress, progressRow, lab);
		UIContainer body = UIContainer.row().gap(12).align(Align.START).add(left.grow(1), right.grow(1));
		left.width(0);
		right.width(0);

		// Fonts: Inter ships with NativeUI; the others download from Fontsource on first use.
		Label preview = new Label(() -> Component.literal(previewText())).style(PREVIEW.withFont(fontFor(fontFamily)));
		Dropdown<String> picker = Dropdown.of(FONT_PRESETS).placeholder("Custom font")
				.onSelect(f -> showFont(preview, f));
		picker.select(preset(fontFamily));
		TextField family = TextField.of("Any Fontsource family\u2026").maxLength(48)
				.filter(s -> s.matches("[\\p{L}\\p{N} \\-]*"))
				.onSubmit(v -> {
					if (v.isBlank()) return;
					showFont(preview, v.strip());
					picker.select(preset(v.strip()));
				});
		UIContainer fonts = UIContainer.row().gap(6).add(preview.grow(1), family.width(112), picker.width(104));
		preview.width(0);
		preview.ellipsis(true);

		UIContainer footer = UIContainer.row().gap(6).add(
				Label.muted("/nativeui hud \u00B7 /nativeui toast <msg>").scale(0.75f),
				Spacer.flexible(),
				GlassButton.of("Close", b -> onClose()));

		panel.add(header, new Separator(), body, new Separator(), fonts, new Separator(), footer);

		// Right-click anywhere on the panel (or press the Menu key / Shift+F10 while something is focused).
		panel.contextMenu(() -> ContextMenu.create()
				.header("NativeUI showcase")
				.item("Show a toast", () -> Notification.info("Hello", "Opened from the context menu.").show())
				.add(ContextMenu.Item.of("Undo").shortcut("Ctrl+Z").enabled(false))
				.separator()
				.check("Frosted glass", frosted.value(), frosted::value)
				.check("Backdrop blur", blur.value(), blur::value)
				.check("Live HUD overlay", hud.value(), hud::value)
				.submenu("Font", sub -> {
					for (String f : FONT_PRESETS) {
						sub.check(f, f.equalsIgnoreCase(fontFamily), v -> {
							showFont(preview, f);
							picker.select(f);
						});
					}
				})
				.submenu("Motion lab", sub -> {
					for (int i = 0; i < MotionLab.DEMOS.size(); i++) {
						int k = i;
						sub.item(MotionLab.DEMOS.get(i).name(), () -> lab.select(k));
					}
				})
				.add(ContextMenu.Item.of("Reset corner radius").shortcut("12").onClick(() -> radius.value(12f)))
				.separator()
				.danger("Close showcase", this::onClose));
		panel.align(Align.STRETCH);
		return panel;
	}
}
