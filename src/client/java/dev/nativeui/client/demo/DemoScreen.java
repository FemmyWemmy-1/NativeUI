package dev.nativeui.client.demo;

import dev.nativeui.client.overlay.Notification;
import dev.nativeui.client.render.Colors;
import dev.nativeui.client.render.GlassStyle;
import dev.nativeui.client.screen.NativeUIScreen;
import dev.nativeui.client.ui.GlassButton;
import dev.nativeui.client.ui.GlassPanel;
import dev.nativeui.client.ui.Label;
import dev.nativeui.client.ui.ProgressBar;
import dev.nativeui.client.ui.ProgressRing;
import dev.nativeui.client.ui.Separator;
import dev.nativeui.client.ui.Slider;
import dev.nativeui.client.ui.Spacer;
import dev.nativeui.client.ui.Spinner;
import dev.nativeui.client.ui.Toggle;
import dev.nativeui.client.ui.UIContainer;
import dev.nativeui.layout.Align;
import dev.nativeui.math.NativeMath;
import net.minecraft.network.chat.Component;

/** {@code /nativeui demo}: a tour of the components. */
public final class DemoScreen extends NativeUIScreen {
	private static final GlassStyle BASE = GlassStyle.DARK.withRadius(12f);
	private static final GlassStyle FROSTED = GlassStyle.FROSTED.withRadius(12f)
			.withTint(0x5AB4C2DC, 0x46808CA8);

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
				UIContainer.column().gap(3).add(
						Label.title("NativeUI"),
						Label.muted("glass \u00B7 springs \u00B7 native math").scale(0.75f)),
				Spacer.flexible(),
				backend);

		UIContainer buttons = UIContainer.row().gap(5).add(
				GlassButton.accent("Success", Colors.SUCCESS,
						b -> Notification.success("Saved", "Everything went fine. This toast slides in and re-flows the stack.").show()).grow(1),
				GlassButton.of("Info", b -> Notification.info("Heads up", "Notifications stack, time out and animate out.").show()).grow(1),
				GlassButton.accent("Error", Colors.DANGER,
						b -> Notification.error("Oops", "Something failed (not really).").show()).grow(1));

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

		UIContainer left = UIContainer.column().gap(5).add(buttons, frosted, hud, radius);
		UIContainer right = UIContainer.column().gap(5).add(progress, progressRow, new EasingPreview());
		UIContainer body = UIContainer.row().gap(12).align(Align.START).add(left.grow(1), right.grow(1));
		left.width(0);
		right.width(0);

		UIContainer footer = UIContainer.row().gap(6).add(
				Label.muted("/nativeui hud \u00B7 /nativeui toast <msg>").scale(0.75f),
				Spacer.flexible(),
				GlassButton.of("Close", b -> onClose()));

		panel.add(header, new Separator(), body, new Separator(), footer);
		panel.align(Align.STRETCH);
		return panel;
	}
}
