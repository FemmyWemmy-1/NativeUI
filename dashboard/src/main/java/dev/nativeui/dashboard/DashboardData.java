package dev.nativeui.dashboard;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Settings and waypoints, saved to {@code config/nativeui-dashboard.json}. Waypoints are kept per
 * world: per save folder in singleplayer and per server address in multiplayer. Everything here
 * runs on the client thread.
 */
public final class DashboardData {
	/** Colours a waypoint can have; new waypoints take the next one in turn. */
	public static final int[] PALETTE = {0xFF7C9CFF, 0xFF5EEAD4, 0xFF34D399, 0xFFFBBF24, 0xFFF87171, 0xFFA78BFA, 0xFFF472B6, 0xFFE5E7EB};
	public static final String[] PALETTE_NAMES = {"Blue", "Teal", "Green", "Amber", "Red", "Violet", "Pink", "White"};
	public static final int MAX_WAYPOINTS = 64;

	public static final class Waypoint {
		public String name;
		public int x, y, z;
		public String dimension;
		public int color;
		public long created;

		public Waypoint() {
		}

		Waypoint(String name, int x, int y, int z, String dimension, int color) {
			this.name = name;
			this.x = x;
			this.y = y;
			this.z = z;
			this.dimension = dimension;
			this.color = color;
			this.created = System.currentTimeMillis();
		}

		public String coords() {
			return x + " " + y + " " + z;
		}
	}

	public static final class Settings {
		public boolean hud = true;
		public String hudCorner = "TOP_RIGHT";
		public String sort = "NEAREST";
	}

	private static final class Saved {
		Settings settings = new Settings();
		Map<String, List<Waypoint>> worlds = new LinkedHashMap<>();
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Saved saved = new Saved();
	/** The HUD target is per session, not saved: it is the waypoint you are heading to right now. */
	private static Waypoint target;

	private DashboardData() {
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("nativeui-dashboard.json");
	}

	public static void load() {
		Path f = file();
		if (!Files.isRegularFile(f)) return;
		try (Reader in = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
			Saved s = GSON.fromJson(in, Saved.class);
			if (s != null) {
				if (s.settings == null) s.settings = new Settings();
				if (s.worlds == null) s.worlds = new LinkedHashMap<>();
				s.worlds.values().removeIf(list -> list == null);
				s.worlds.values().forEach(list -> list.removeIf(w -> w == null || w.name == null || w.dimension == null));
				saved = s;
			}
		} catch (IOException | JsonParseException e) {
			DashboardMod.LOGGER.warn("Could not read {}, starting fresh", f, e);
		}
	}

	public static void save() {
		Path f = file();
		try {
			Files.createDirectories(f.getParent());
			Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
			try (Writer out = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
				GSON.toJson(saved, out);
			}
			Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			DashboardMod.LOGGER.warn("Could not save {}", f, e);
		}
	}

	public static Settings settings() {
		return saved.settings;
	}

	/** Which world the player is in, as a key for its waypoints; null when not in a world. */
	public static String worldKey() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return null;
		if (mc.getSingleplayerServer() != null) {
			Path root = mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
			return "local:" + root.getFileName();
		}
		ServerData server = mc.getCurrentServer();
		return server != null ? "server:" + server.ip.toLowerCase(java.util.Locale.ROOT) : "unknown";
	}

	/** Waypoints of the current world (an empty, unsaved list outside a world). */
	public static List<Waypoint> waypoints() {
		String key = worldKey();
		if (key == null) return new ArrayList<>();
		return saved.worlds.computeIfAbsent(key, k -> new ArrayList<>());
	}

	/** Adds a waypoint at the player's block position. Returns null if the list is full. */
	public static Waypoint addHere(String name) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null) return null;
		List<Waypoint> list = waypoints();
		if (list.size() >= MAX_WAYPOINTS) return null;
		int color = PALETTE[list.size() % PALETTE.length];
		Waypoint w = new Waypoint(name, p.getBlockX(), p.getBlockY(), p.getBlockZ(), Stats.dimensionId(), color);
		list.add(w);
		save();
		return w;
	}

	public static void remove(Waypoint w) {
		waypoints().remove(w);
		if (target == w) target = null;
		save();
	}

	/** A name not used by another waypoint of this world ("Waypoint 3"). */
	public static String nextName() {
		List<Waypoint> list = waypoints();
		for (int i = list.size() + 1; ; i++) {
			String name = "Waypoint " + i;
			if (list.stream().noneMatch(w -> w.name.equalsIgnoreCase(name))) return name;
		}
	}

	public static Waypoint target() {
		if (target != null && !waypoints().contains(target)) target = null;
		return target;
	}

	public static void target(Waypoint w) {
		target = w;
	}

	/** Forget the session state when leaving a world. */
	static void onDisconnect() {
		target = null;
	}
}
