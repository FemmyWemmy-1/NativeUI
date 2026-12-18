package dev.nativeui.math;

/**
 * Reusable output buffer for the native rasteriser: {@code count} quads laid out as
 * {@code x0, y0, x1, y1, alpha} (pixel space, alpha in 0..1).
 */
public final class QuadBuffer {
	public static final int STRIDE = 5;

	public float[] data;
	public int count;

	public QuadBuffer() {
		this(256);
	}

	public QuadBuffer(int initialQuads) {
		this.data = new float[Math.max(16, initialQuads) * STRIDE];
	}

	@FunctionalInterface
	public interface Producer {
		int produce(float[] params, float[] out);
	}

	/** Runs {@code producer}, growing the buffer and retrying if the native side ran out of room. */
	public QuadBuffer fill(Producer producer, float[] params) {
		int n = producer.produce(params, data);
		if (n * STRIDE > data.length) {
			data = new float[Integer.highestOneBit(n * STRIDE) << 1];
			n = producer.produce(params, data);
		}
		count = n;
		return this;
	}

	public float x0(int i) {
		return data[i * STRIDE];
	}

	public float y0(int i) {
		return data[i * STRIDE + 1];
	}

	public float x1(int i) {
		return data[i * STRIDE + 2];
	}

	public float y1(int i) {
		return data[i * STRIDE + 3];
	}

	public float alpha(int i) {
		return data[i * STRIDE + 4];
	}

	public QuadBuffer copy() {
		QuadBuffer c = new QuadBuffer(Math.max(1, count));
		System.arraycopy(data, 0, c.data, 0, count * STRIDE);
		c.count = count;
		return c;
	}
}
