package dev.nativeui.dashboard;

import dev.nativeui.client.overlay.Anchor;
import dev.nativeui.client.overlay.Notification;
import dev.nativeui.client.render.Colors;
import dev.nativeui.client.screen.NativeUIScreen;
import dev.nativeui.client.ui.ContextMenu;
import dev.nativeui.client.ui.Dropdown;
import dev.nativeui.client.ui.GlassButton;
import dev.nativeui.client.ui.GlassPanel;
import dev.nativeui.client.ui.Label;
import dev.nativeui.client.ui.Spacer;
import dev.nativeui.client.ui.TextField;
import dev.nativeui.client.ui.Toggle;
import dev.nativeui.client.ui.UIContainer;
import dev.nativeui.dashboard.DashboardData.Waypoint;
import dev.nativeui.dashboard.ui.Compass;
import dev.nativeui.dashboard.ui.InfoRow;
import dev.nativeui.dashboard.ui.Meter;
import dev.nativeui.dashboard.ui.Sparkline;
import dev.nativeui.dashboard.ui.Theme;
import dev.nativeui.dashboard.ui.WaypointList;
import dev.nativeui.layout.Align;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

/**
 * The dashboard (J): vitals, world info, a live compass, performance graphs and the waypoints
 * of this world. Right-click the window for options, or a waypoint for its menu.
 */
public final class DashboardScreen extends NativeUIScreen {
	private static final List<Anchor> CORNERS = List.of(Anchor.TOP_LEFT, Anchor.TOP_RIGHT, Anchor.CENTER_LEFT,
			Anchor.CENTER_RIGHT, Anchor.BOTTOM_LEFT, Anchor.BOTTOM_RIGHT);

	private Toggle hudToggle;
	private Dropdown<Anchor> corner;
	private Compass compass;
	private WaypointList list;
	private TextField nameField;
	private GlassButton addButton;
	/** The waypoint being renamed through the name field, or null when the field adds new ones. */
	private Waypoint renaming;

	public DashboardScreen() {
		super(Component.literal("Dashboard"));
	}

	@Override
	protected UIContainer build() {
		DashboardData.Settings settings = DashboardData.settings();

		// ---------------------------------------------------------------- header
		hudToggle = Toggle.of("HUD", settings.hud, v -> {
			settings.hud = v;
			DashboardData.save();
			DashboardHud.apply();
		}).accent(Colors.CYAN);
		corner = Dropdown.of(CORNERS).labels(DashboardScreen::cornerName)
				.select(DashboardHud.anchor(settings.hudCorner))
				.onSelect(this::setCorner)
				.textStyle(Theme.KEY.withColor(Colors.TEXT))
				.width(74);
		UIContainer header = UIContainer.row().gap(6).align(Align.CENTER).add(
				UIContainer.column().gap(1).add(
						Label.of("Dashboard").style(Theme.TITLE),
						new Label(() -> Component.literal(subtitle())).style(Theme.SUBTITLE)),
				Spacer.flexible(),
				hudToggle,
				corner,
				GlassButton.of("Close", b -> onClose()).textStyle(Theme.BUTTON).height(18));

		// ---------------------------------------------------------------- vitals + world
		UIContainer vitals = Theme.card("Vitals", null,
				new Meter("Health", 0xFFF43F5E, 0xFFFB7185, DashboardScreen::health),
				new Meter("Food", 0xFFF59E0B, 0xFFFCD34D, DashboardScreen::food),
				new Meter("Armor", 0xFF64748B, 0xFFCBD5E1, DashboardScreen::armor),
				new Meter("Experience", 0xFF65A30D, 0xFF34D399, DashboardScreen::experience)).gap(3);
		UIContainer world = Theme.card("World", null,
				new InfoRow("Position", DashboardScreen::position),
				new InfoRow("Biome", () -> Stats.biome().getString()),
				new InfoRow("Time", () -> "Day " + Stats.day() + " \u00B7 " + Stats.clock()),
				new InfoRow("Weather", () -> Stats.weather() + " \u00B7 " + Stats.phase()),
				new InfoRow("Light", () -> String.valueOf(Stats.light()))).gap(2);
		UIContainer left = UIContainer.column().gap(6).add(vitals, world).width(118);

		// ---------------------------------------------------------------- compass + performance
		compass = new Compass(60);
		Label mode = new Label(() -> Component.literal(compass.isNorthUp() ? "north-up" : "heading-up")).style(Theme.SMALL);
		UIContainer compassCard = Theme.card("Compass", mode,
				UIContainer.row().add(Spacer.flexible(), compass, Spacer.flexible()));
		compassCard.contextMenu(() -> ContextMenu.create()
				.check("North-up", compass.isNorthUp(), compass::northUp));
		UIContainer perf = Theme.card("Performance", null,
				new Sparkline("FPS", Stats.FPS, Colors.CYAN, v -> String.valueOf(Math.round(v))).minScale(60f).height(34),
				new Meter("Memory", Colors.ACCENT, Colors.VIOLET, DashboardScreen::memory),
				new InfoRow("Ping", DashboardScreen::ping),
				new InfoRow("Entities", () -> String.valueOf(Stats.entities()))).gap(3);
		UIContainer middle = UIContainer.column().gap(6).add(compassCard, perf).width(112);

		// ---------------------------------------------------------------- waypoints
		list = new WaypointList(this::waypointMenu, this::delete);
		WaypointList.Sort sort = sortOf(settings.sort);
		list.sort(sort);
		Dropdown<WaypointList.Sort> sortBox = Dropdown.of(WaypointList.Sort.values()).labels(s -> s.label)
				.select(sort)
				.onSelect(s -> {
					list.sort(s);
					settings.sort = s.name();
					DashboardData.save();
				})
				.textStyle(Theme.SMALL.withColor(Colors.TEXT))
				.size(62, 14);
		nameField = TextField.of("Waypoint name\u2026").maxLength(32)
				.textStyle(Theme.KEY.withColor(Colors.TEXT))
				.onSubmit(v -> submitName());
		addButton = GlassButton.accent("Add", Colors.ACCENT, b -> submitName()).textStyle(Theme.BUTTON);
		UIContainer addRow = UIContainer.row().gap(4).align(Align.CENTER).add(nameField.grow(1).width(0), addButton);
		UIContainer waypoints = Theme.card("Waypoints", sortBox, list.grow(1), addRow).gap(4);
		waypoints.grow(1).width(0);

		UIContainer body = UIContainer.row().gap(6).align(Align.STRETCH).add(left, middle, waypoints);

		GlassPanel window = GlassPanel.of(Theme.WINDOW);
		window.padding(9).gap(6).width(440);
		window.add(header, body);
		window.align(Align.STRETCH);
		window.contextMenu(() -> ContextMenu.create()
				.header("Dashboard")
				.check("Show HUD card", hudToggle.value(), hudToggle::value)
				.submenu("HUD position", sub -> {
					for (Anchor a : CORNERS) {
						sub.check(cornerName(a), corner.selected() == a, v -> setCorner(a));
					}
				})
				.check("North-up compass", compass.isNorthUp(), compass::northUp)
				.item("Clear graphs", Stats::resetGraphs)
				.separator()
				.add(ContextMenu.Item.of("Close").shortcut(DashboardMod.OPEN.getTranslatedKeyMessage().getString()).onClick(this::onClose)));
		return window;
	}

	// ------------------------------------------------------------------ readings

	private static String subtitle() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return "";
		return mc.player.getName().getString() + " \u00B7 " + Stats.dimensionName(Stats.dimensionId())
				+ " \u00B7 Day " + Stats.day() + ", " + Stats.clock();
	}

	private static Meter.Reading health() {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null) return new Meter.Reading(0, "");
		float hp = p.getHealth(), max = Math.max(1f, p.getMaxHealth()), abs = p.getAbsorptionAmount();
		String text = fmt(hp) + " / " + fmt(max) + (abs > 0 ? "  +" + fmt(abs) : "");
		return new Meter.Reading(hp / max, text);
	}

	private static Meter.Reading food() {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null) return new Meter.Reading(0, "");
		int food = p.getFoodData().getFoodLevel();
		return new Meter.Reading(food / 20f, food + " / 20");
	}

	private static Meter.Reading armor() {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null) return new Meter.Reading(0, "");
		int armor = p.getArmorValue();
		return new Meter.Reading(armor / 20f, String.valueOf(armor));
	}

	private static Meter.Reading experience() {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null) return new Meter.Reading(0, "");
		return new Meter.Reading(p.experienceProgress, "Lv " + p.experienceLevel + " \u00B7 " + Math.round(p.experienceProgress * 100) + "%");
	}

	private static Meter.Reading memory() {
		float used = Stats.memoryUsedMb(), max = Stats.memoryMaxMb();
		return new Meter.Reading(used / max, Math.round(used) + " / " + Math.round(max) + " MB");
	}

	private static String position() {
		LocalPlayer p = Minecraft.getInstance().player;
		return p == null ? "" : p.getBlockX() + " " + p.getBlockY() + " " + p.getBlockZ();
	}

	private static String ping() {
		int ping = Stats.ping();
		if (ping < 0) return "\u2014";
		return Minecraft.getInstance().getSingleplayerServer() != null ? "local" : ping + " ms";
	}

	private static String fmt(float v) {
		return v == Math.floor(v) ? String.valueOf((int) v) : String.format(Locale.ROOT, "%.1f", v);
	}

	private static String cornerName(Anchor a) {
		String s = a.name().toLowerCase(Locale.ROOT).replace("center_", "middle_").replace('_', ' ');
		return Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	private static WaypointList.Sort sortOf(String name) {
		try {
			return WaypointList.Sort.valueOf(name);
		} catch (IllegalArgumentException | NullPointerException e) {
			return WaypointList.Sort.NEAREST;
		}
	}

	// ------------------------------------------------------------------ actions

	private void setCorner(Anchor a) {
		corner.select(a);
		DashboardData.settings().hudCorner = a.name();
		DashboardData.save();
		DashboardHud.apply();
	}

	/** Adds a waypoint here, or finishes a rename started from a waypoint's menu. */
	private void submitName() {
		String name = nameField.text().strip();
		if (renaming != null) {
			if (!name.isEmpty()) {
				renaming.name = name;
				DashboardData.save();
				list.select(renaming);
			}
			endRename();
			return;
		}
		Waypoint w = DashboardData.addHere(name.isEmpty() ? DashboardData.nextName() : name);
		if (w == null) {
			Notification.warning("Waypoint list full", "This world already has " + DashboardData.MAX_WAYPOINTS + " waypoints.").show();
			return;
		}
		nameField.text("");
		list.select(w);
		Notification.success("Waypoint added", w.name + " at " + w.coords()).show();
	}

	private void startRename(Waypoint w) {
		renaming = w;
		nameField.text(w.name).selectAll();
		nameField.requestFocus();
		addButton.text(Component.literal("Save"));
	}

	private void endRename() {
		renaming = null;
		nameField.text("");
		addButton.text(Component.literal("Add"));
	}

	private void delete(Waypoint w) {
		if (renaming == w) endRename();
		DashboardData.remove(w);
		Notification.info("Waypoint deleted", w.name).show();
	}

	private ContextMenu waypointMenu(Waypoint w) {
		Minecraft mc = Minecraft.getInstance();
		return ContextMenu.create()
				.header(w.name)
				.check("HUD target", DashboardData.target() == w, v -> DashboardData.target(v ? w : null))
				.item("Copy coordinates", () -> {
					mc.keyboardHandler.setClipboard(w.coords());
					Notification.info("Copied", w.coords()).show();
				})
				.item("Rename", () -> startRename(w))
				.item("Move here", () -> {
					LocalPlayer p = mc.player;
					if (p == null) return;
					w.x = p.getBlockX();
					w.y = p.getBlockY();
					w.z = p.getBlockZ();
					w.dimension = Stats.dimensionId();
					DashboardData.save();
					Notification.success("Waypoint moved", w.name + " is now at " + w.coords()).show();
				})
				.submenu("Colour", sub -> {
					for (int i = 0; i < DashboardData.PALETTE.length; i++) {
						int c = DashboardData.PALETTE[i];
						sub.check(DashboardData.PALETTE_NAMES[i], w.color == c, v -> {
							w.color = c;
							DashboardData.save();
						});
					}
				})
				.separator()
				.danger("Delete", () -> delete(w));
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (super.keyPressed(event)) return true;
		// J closes the dashboard again, unless you are typing a name.
		if (!(root.focusOwner() instanceof TextField) && DashboardMod.OPEN.matches(event)) {
			onClose();
			return true;
		}
		return false;
	}

	@Override
	public void onClose() {
		if (renaming != null) endRename();
		super.onClose();
	}
}
