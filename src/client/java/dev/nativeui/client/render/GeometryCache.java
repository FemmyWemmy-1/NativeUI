package dev.nativeui.client.render;

import dev.nativeui.math.NativeMath;
import dev.nativeui.math.QuadBuffer;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * LRU cache of native tessellation results. UI geometry is mostly static between frames, so a
 * panel is rasterised once and its quads are replayed until its size, radius or scale changes.
 * Render thread only.
 */
final class GeometryCache {
	private record Key(NativeMath.Shape shape, float[] params, int hash) {
		static Key of(NativeMath.Shape shape, float[] params) {
			return new Key(shape, params, 31 * shape.hashCode() + Arrays.hashCode(params));
		}

		@Override
		public boolean equals(Object o) {
			return o instanceof Key k && k.hash == hash && k.shape == shape && Arrays.equals(k.params, params);
		}

		@Override
		public int hashCode() {
			return hash;
		}
	}

	/**
	 * Tessellated shape: {@code count} quads in {@code data} ({@link QuadBuffer#STRIDE} floats each)
	 * and their bounding box. Immutable once cached, so GUI elements may keep a reference to it
	 * until the frame is drawn.
	 */
	record Geometry(float[] data, int count, float minX, float minY, float maxX, float maxY) {
		static final Geometry EMPTY = new Geometry(new float[0], 0, 0, 0, 0, 0);

		static Geometry of(QuadBuffer q) {
			if (q.count == 0) return EMPTY;
			float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
			float[] d = q.data;
			for (int i = 0; i < q.count; i++) {
				int o = i * QuadBuffer.STRIDE;
				minX = Math.min(minX, d[o]);
				minY = Math.min(minY, d[o + 1]);
				maxX = Math.max(maxX, d[o + 2]);
				maxY = Math.max(maxY, d[o + 3]);
			}
			return new Geometry(java.util.Arrays.copyOf(d, q.count * QuadBuffer.STRIDE), q.count, minX, minY, maxX, maxY);
		}
	}

	private final int capacity;
	private final QuadBuffer scratch = new QuadBuffer(1024);
	private final LinkedHashMap<Key, Geometry> map;
	private long hits;
	private long misses;

	GeometryCache(int capacity) {
		this.capacity = capacity;
		this.map = new LinkedHashMap<>(capacity * 2, 0.75f, true) {
			@Override
			protected boolean removeEldestEntry(Map.Entry<Key, Geometry> eldest) {
				return size() > GeometryCache.this.capacity;
			}
		};
	}

	Geometry get(NativeMath.Shape shape, float[] params) {
		Key key = Key.of(shape, params);
		Geometry cached = map.get(key);
		if (cached != null) {
			hits++;
			return cached;
		}
		misses++;
		long t0 = System.nanoTime();
		Geometry result = Geometry.of(NativeMath.raster(shape, params, scratch));
		RenderStats.tessellations++;
		RenderStats.tessellationNanos += System.nanoTime() - t0;
		map.put(key, result);
		return result;
	}

	long hits() {
		return hits;
	}

	long misses() {
		return misses;
	}

	int size() {
		return map.size();
	}

	void clear() {
		map.clear();
	}
}
