package dev.nativeui.layout;

import dev.nativeui.math.NativeMath;

/**
 * Reusable front-end to the native flexbox solver. Add items, call {@link #solve}, read back
 * {@code x(i) / y(i) / width(i) / height(i)} relative to the container's top-left corner.
 */
public final class FlexSolver {
	private final float[] container = new float[10];
	private float[] items = new float[6 * 8];
	private float[] out = new float[4 * 8];
	private int count;

	public FlexSolver reset() {
		count = 0;
		return this;
	}

	/**
	 * @param basis     preferred main-axis size
	 * @param grow      share of positive free space
	 * @param shrink    share of negative free space (weighted by basis)
	 * @param crossSize preferred cross size ({@code <= 0}: fill)
	 * @param minMain   minimum main size
	 * @param maxMain   maximum main size ({@code <= 0}: unbounded)
	 */
	public FlexSolver add(float basis, float grow, float shrink, float crossSize, float minMain, float maxMain) {
		if ((count + 1) * 6 > items.length) {
			items = java.util.Arrays.copyOf(items, items.length * 2);
			out = java.util.Arrays.copyOf(out, out.length * 2);
		}
		int o = count * 6;
		items[o] = basis;
		items[o + 1] = grow;
		items[o + 2] = shrink;
		items[o + 3] = crossSize;
		items[o + 4] = minMain;
		items[o + 5] = maxMain;
		count++;
		return this;
	}

	public FlexSolver solve(FlexDirection direction, float width, float height, float gap, Insets padding, Justify justify, Align align) {
		boolean column = direction == FlexDirection.COLUMN;
		container[0] = column ? 1f : 0f;
		container[1] = column ? height : width;
		container[2] = column ? width : height;
		container[3] = gap;
		container[4] = column ? padding.top() : padding.left();
		container[5] = column ? padding.bottom() : padding.right();
		container[6] = column ? padding.left() : padding.top();
		container[7] = column ? padding.right() : padding.bottom();
		container[8] = justify.ordinal();
		container[9] = align.ordinal();
		if (count > 0) {
			NativeMath.flexLayout(container, items, count, out);
		}
		return this;
	}

	public int count() {
		return count;
	}

	public float x(int i) {
		return out[i * 4];
	}

	public float y(int i) {
		return out[i * 4 + 1];
	}

	public float width(int i) {
		return out[i * 4 + 2];
	}

	public float height(int i) {
		return out[i * 4 + 3];
	}
}
