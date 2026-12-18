// Single-line flexbox (the subset that matters for game UIs): direction, gap, padding,
// grow / shrink with min / max clamping (iterative freeze, as in the CSS spec),
// justify-content and align-items.
#include "nativeui/core.hpp"

#include <algorithm>
#include <vector>

namespace nativeui {

namespace {
enum Justify { J_START = 0, J_CENTER, J_END, J_SPACE_BETWEEN, J_SPACE_AROUND, J_SPACE_EVENLY };
enum Align { AL_START = 0, AL_CENTER, AL_END, AL_STRETCH };

float clampMain(float v, float mn, float mx) {
    if (mx > 0.0f && v > mx) v = mx;
    if (v < mn) v = mn;
    return v < 0.0f ? 0.0f : v;
}
} // namespace

void flexLayout(const float* c, const float* items, int count, float* out) {
    if (count <= 0) return;
    const bool column = c[0] >= 0.5f;
    const float mainSize = c[1], crossSize = c[2], gap = c[3];
    const float padMainStart = c[4], padMainEnd = c[5], padCrossStart = c[6], padCrossEnd = c[7];
    const int justify = static_cast<int>(c[8]);
    const int align = static_cast<int>(c[9]);

    const float innerMain = std::max(0.0f, mainSize - padMainStart - padMainEnd);
    const float innerCross = std::max(0.0f, crossSize - padCrossStart - padCrossEnd);
    const float gaps = gap * static_cast<float>(count - 1);

    std::vector<float> size(count);
    std::vector<char> frozen(count, 0);
    for (int i = 0; i < count; ++i) {
        const float* it = items + i * FLEX_ITEM_STRIDE;
        size[i] = clampMain(it[0], it[4], it[5]);
    }

    // Resolve flexible lengths: distribute free space, freeze items that hit min / max, repeat.
    for (int iteration = 0; iteration < count + 1; ++iteration) {
        float used = gaps;
        float growSum = 0.0f, shrinkSum = 0.0f;
        for (int i = 0; i < count; ++i) {
            const float* it = items + i * FLEX_ITEM_STRIDE;
            used += frozen[i] ? size[i] : clampMain(it[0], 0.0f, 0.0f);
            if (!frozen[i]) { growSum += it[1]; shrinkSum += it[2] * it[0]; }
        }
        const float free = innerMain - used;
        bool anyFrozen = false;
        for (int i = 0; i < count; ++i) {
            if (frozen[i]) continue;
            const float* it = items + i * FLEX_ITEM_STRIDE;
            float target = it[0];
            if (free > 0.0f && growSum > 0.0f) target += free * (it[1] / growSum);
            else if (free < 0.0f && shrinkSum > 0.0f) target += free * (it[2] * it[0] / shrinkSum);
            const float clamped = clampMain(target, it[4], it[5]);
            size[i] = clamped;
            if (clamped != target && (free > 0.0f ? growSum > 0.0f : shrinkSum > 0.0f)) { frozen[i] = 1; anyFrozen = true; }
        }
        if (!anyFrozen) break;
    }

    float total = gaps;
    for (int i = 0; i < count; ++i) total += size[i];
    const float remaining = innerMain - total;

    float cursor = padMainStart, spacing = gap;
    if (remaining > 0.0f) {
        switch (justify) {
            case J_CENTER: cursor += remaining * 0.5f; break;
            case J_END: cursor += remaining; break;
            case J_SPACE_BETWEEN:
                if (count > 1) spacing += remaining / static_cast<float>(count - 1);
                else cursor += remaining * 0.5f;
                break;
            case J_SPACE_AROUND: {
                const float s = remaining / static_cast<float>(count);
                cursor += s * 0.5f; spacing += s;
                break;
            }
            case J_SPACE_EVENLY: {
                const float s = remaining / static_cast<float>(count + 1);
                cursor += s; spacing += s;
                break;
            }
            default: break;
        }
    }

    for (int i = 0; i < count; ++i) {
        const float* it = items + i * FLEX_ITEM_STRIDE;
        float cs = it[3];
        if (align == AL_STRETCH || cs <= 0.0f) cs = innerCross;
        cs = std::min(cs, innerCross);
        float crossPos = padCrossStart;
        if (align == AL_CENTER) crossPos += (innerCross - cs) * 0.5f;
        else if (align == AL_END) crossPos += innerCross - cs;

        float* o = out + i * FLEX_OUT_STRIDE;
        if (column) { o[0] = crossPos; o[1] = cursor; o[2] = cs; o[3] = size[i]; }
        else { o[0] = cursor; o[1] = crossPos; o[2] = size[i]; o[3] = cs; }
        cursor += size[i] + spacing;
    }
}

} // namespace nativeui
