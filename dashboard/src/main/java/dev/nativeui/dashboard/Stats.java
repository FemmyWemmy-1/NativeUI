package dev.nativeui.dashboard;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.Locale;

/**
 * What the dashboard shows, read from the client: samples FPS and memory twice a second into
 * small histories for the graphs, and formats world information (clock, biome, heading...).
 */
public final class Stats {
	/** A fixed-size history, oldest sample first. */
	public static final class Series {
		private final float[] values;
		private int head, count;

		public Series(int capacity) {
			values = new float[capacity];
		}

		public void push(float v) {
			values[head] = v;
			head = (head + 1) % values.length;
			count = Math.min(count + 1, values.length);
		}

		public int size() {
			return count;
		}

		public int capacity() {
			return values.length;
		}

		/** The {@code i}-th sample, 0 being the oldest kept. */
		public float get(int i) {
			return values[Math.floorMod(head - count + i, values.length)];
		}

		public float latest() {
			return count == 0 ? 0f : get(count - 1);
		}

		public float max() {
			float m = 0f;
			for (int i = 0; i < count; i++) m = Math.max(m, get(i));
			return m;
		}

		public float min() {
			if (count == 0) return 0f;
			float m = Float.MAX_VALUE;
			for (int i = 0; i < count; i++) m = Math.min(m, get(i));
			return m;
		}

		public float average() {
			if (count == 0) return 0f;
			float s = 0f;
			for (int i = 0; i < count; i++) s += get(i);
			return s / count;
		}

		public void clear() {
			head = count = 0;
		}
	}

	/** Samples are taken every this many ticks (0.5 s), so a 60-sample graph spans 30 s. */
	private static final int SAMPLE_TICKS = 10;
	public static final Series FPS = new Series(60);
	public static final Series MEMORY = new Series(60);
	private static int ticks;

	private Stats() {
	}

	static void tick(Minecraft mc) {
		if (++ticks % SAMPLE_TICKS != 0) return;
		FPS.push(mc.getFps());
		MEMORY.push(memoryUsedMb());
	}

	public static void resetGraphs() {
		FPS.clear();
		MEMORY.clear();
	}

	// ------------------------------------------------------------------ performance

	public static float memoryUsedMb() {
		Runtime rt = Runtime.getRuntime();
		return (rt.totalMemory() - rt.freeMemory()) / 1048576f;
	}

	public static float memoryMaxMb() {
		return Runtime.getRuntime().maxMemory() / 1048576f;
	}

	/** Round-trip time to the server in ms; -1 if unknown (0 in singleplayer). */
	public static int ping() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.getConnection() == null) return -1;
		if (mc.getSingleplayerServer() != null) return 0;
		PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
		return info == null ? -1 : info.getLatency();
	}

	public static int entities() {
		ClientLevel level = Minecraft.getInstance().level;
		return level == null ? 0 : level.getEntityCount();
	}

	// ------------------------------------------------------------------ world

	public static String dimensionId() {
		ClientLevel level = Minecraft.getInstance().level;
		return level == null ? "" : level.dimension().identifier().toString();
	}

	/** "minecraft:the_nether" becomes "The Nether". */
	public static String dimensionName(String id) {
		int colon = id.indexOf(':');
		return titleCase(colon >= 0 ? id.substring(colon + 1) : id);
	}

	public static Component biome() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return Component.empty();
		return mc.level.getBiome(mc.player.blockPosition()).unwrapKey()
				.map(key -> {
					Identifier id = key.identifier();
					return (Component) Component.translatableWithFallback("biome." + id.getNamespace() + "." + id.getPath(), titleCase(id.getPath()));
				})
				.orElse(Component.literal("Unknown"));
	}

	public static int light() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return 0;
		return mc.level.getMaxLocalRawBrightness(mc.player.blockPosition());
	}

	private static long dayTime() {
		ClientLevel level = Minecraft.getInstance().level;
		return level == null ? 0L : level.getDayTime();
	}

	/** In-game day, counting from 1. */
	public static long day() {
		return dayTime() / 24000L + 1;
	}

	/** In-game clock, "08:15" (tick 0 is 06:00). */
	public static String clock() {
		long t = Math.floorMod(dayTime(), 24000L);
		long hours = (t / 1000 + 6) % 24;
		long minutes = (t % 1000) * 60 / 1000;
		return String.format(Locale.ROOT, "%02d:%02d", hours, minutes);
	}

	/** 0..1 through the day, 0 at sunrise (06:00). */
	public static float dayFraction() {
		return Math.floorMod(dayTime(), 24000L) / 24000f;
	}

	public static String phase() {
		long t = Math.floorMod(dayTime(), 24000L);
		if (t < 12000) return "Day";
		if (t < 13800) return "Sunset";
		if (t < 22200) return "Night";
		return "Sunrise";
	}

	public static String weather() {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) return "";
		if (level.isThundering()) return "Thunder";
		if (level.isRaining()) return "Rain";
		return "Clear";
	}

	// ------------------------------------------------------------------ direction

	/** Compass heading of the player: 0 = north, 90 = east. */
	public static float heading() {
		LocalPlayer p = Minecraft.getInstance().player;
		return p == null ? 0f : wrap(p.getYRot() + 180f);
	}

	/** Compass bearing from the player to a block position. */
	public static float bearingTo(double x, double z) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null) return 0f;
		double dx = x + 0.5 - p.getX(), dz = z + 0.5 - p.getZ();
		return wrap((float) Math.toDegrees(Math.atan2(dx, -dz)));
	}

	public static double distanceTo(DashboardData.Waypoint w) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null) return 0;
		double dx = w.x + 0.5 - p.getX(), dy = w.y - p.getY(), dz = w.z + 0.5 - p.getZ();
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	/** Whether a waypoint is in the player's current dimension. */
	public static boolean isHere(DashboardData.Waypoint w) {
		return w.dimension.equals(dimensionId());
	}

	public static String distanceText(double d) {
		return d < 1000 ? Math.round(d) + " m" : String.format(Locale.ROOT, "%.1f km", d / 1000.0);
	}

	/** "N", "NE", ... for a compass heading. */
	public static String compassPoint(float heading) {
		String[] points = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
		return points[Math.floorMod(Math.round(heading / 45f), 8)];
	}

	public static float wrap(float degrees) {
		float d = degrees % 360f;
		return d < 0 ? d + 360f : d;
	}

	private static String titleCase(String snake) {
		StringBuilder b = new StringBuilder();
		for (String part : snake.split("[_/]")) {
			if (part.isEmpty()) continue;
			if (!b.isEmpty()) b.append(' ');
			b.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
		}
		return b.toString();
	}
}
