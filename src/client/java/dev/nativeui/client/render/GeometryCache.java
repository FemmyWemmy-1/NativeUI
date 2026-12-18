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

	private final int capacity;
	private final QuadBuffer scratch = new QuadBuffer(1024);
	private final LinkedHashMap<Key, QuadBuffer> map;
	private long hits;
	private long misses;

	GeometryCache(int capacity) {
		this.capacity = capacity;
		this.map = new LinkedHashMap<>(capacity * 2, 0.75f, true) {
			@Override
			protected boolean removeEldestEntry(Map.Entry<Key, QuadBuffer> eldest) {
				return size() > GeometryCache.this.capacity;
			}
		};
	}

	QuadBuffer get(NativeMath.Shape shape, float[] params) {
		Key key = Key.of(shape, params);
		QuadBuffer cached = map.get(key);
		if (cached != null) {
			hits++;
			return cached;
		}
		misses++;
		QuadBuffer result = NativeMath.raster(shape, params, scratch).copy();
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
