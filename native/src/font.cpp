// TrueType / OpenType fonts through stb_truetype, with structural validation first.
//
// stb_truetype does not range-check font data, and NativeUI can load fonts downloaded at runtime,
// so every blob passes validateFont() before stb sees it. The validator checks the table
// directory, the tables stb indexes into (head, maxp, hhea, hmtx, cmap, loca/glyf, kern), every
// glyph outline's internal sizes, and that composite glyphs reference valid glyphs without cycles.
#include "nativeui/core.hpp"

#include <algorithm>
#include <cmath>
#include <cstring>
#include <vector>

#define STBTT_STATIC
// stb's remaining asserts are consistency checks its code already tolerates (its rasteriser notes
// that "a tiny bit of an edge can be out of bounds"); release builds compile them out anyway, so
// make every build behave the same instead of aborting the game on an odd glyph.
#define STBTT_assert(x) ((void)0)
#define STB_TRUETYPE_IMPLEMENTATION
#include "stb_truetype.h"

namespace nativeui {

struct Font {
    std::vector<uint8_t> data;
    stbtt_fontinfo info{};

    // cmap may map to glyph ids >= numGlyphs in a damaged font; stb would index past hmtx.
    int glyph(int codepoint) const {
        const int g = stbtt_FindGlyphIndex(&info, codepoint);
        return (g < 0 || g >= info.numGlyphs) ? 0 : g;
    }

    // GPOS pair kerning (our own bounds-checked reader; stb's is not). Absolute offsets of the
    // PairPos subtables reachable from 'kern' features, and the GPOS table's extent.
    std::vector<std::size_t> pairPos;
    std::size_t gposOff = 0, gposEnd = 0;
    void loadGpos();
    int gposKern(int g1, int g2) const;
};

namespace {

constexpr std::size_t MAX_FONT_BYTES = 32u * 1024u * 1024u;

class Reader {
public:
    Reader(const uint8_t* d, std::size_t n) : d_(d), n_(n) {}
    bool has(std::size_t off, std::size_t len) const { return off <= n_ && len <= n_ - off; }
    uint8_t u8(std::size_t o) const { return d_[o]; }
    uint16_t u16(std::size_t o) const { return static_cast<uint16_t>((d_[o] << 8) | d_[o + 1]); }
    int16_t s16(std::size_t o) const { return static_cast<int16_t>(u16(o)); }
    uint32_t u32(std::size_t o) const {
        return (static_cast<uint32_t>(d_[o]) << 24) | (static_cast<uint32_t>(d_[o + 1]) << 16) |
               (static_cast<uint32_t>(d_[o + 2]) << 8) | d_[o + 3];
    }
    std::size_t size() const { return n_; }

private:
    const uint8_t* d_;
    std::size_t n_;
};

struct Table { std::size_t off = 0, len = 0; bool present = false; };

constexpr uint32_t tag(const char* t) {
    return (static_cast<uint32_t>(static_cast<uint8_t>(t[0])) << 24) | (static_cast<uint32_t>(static_cast<uint8_t>(t[1])) << 16) |
           (static_cast<uint32_t>(static_cast<uint8_t>(t[2])) << 8) | static_cast<uint8_t>(t[3]);
}

bool validateCmap(const Reader& r, const Table& t) {
    if (t.len < 4) return false;
    const std::size_t n = r.u16(t.off + 2);
    if (4 + 8 * n > t.len) return false;
    for (std::size_t i = 0; i < n; ++i) {
        const std::size_t sub = r.u32(t.off + 4 + 8 * i + 4);
        if (sub + 4 > t.len) return false;
        const std::size_t s = t.off + sub;
        const uint16_t format = r.u16(s);
        std::size_t len;
        switch (format) {
            case 0: case 2: case 4: case 6:
                len = r.u16(s + 2);
                break;
            case 12: case 13:
                if (sub + 16 > t.len) return false;
                len = 16 + static_cast<std::size_t>(r.u32(s + 12)) * 12;
                if (r.u32(s + 12) > 0x00FFFFFFu) return false;
                break;
            default:
                continue;  // formats stb ignores
        }
        if (sub + len > t.len) return false;
        if (format == 4) {
            if (len < 14) return false;
            const std::size_t segX2 = r.u16(s + 6);
            if (segX2 % 2 != 0 || 16 + segX2 * 4 > len) return false;
            // Every idRangeOffset must point into the glyphIdArray inside this subtable.
            const std::size_t segs = segX2 / 2;
            for (std::size_t k = 0; k < segs; ++k) {
                const std::size_t endCode = r.u16(s + 14 + 2 * k);
                const std::size_t startCode = r.u16(s + 16 + segX2 + 2 * k);
                const std::size_t rangeAt = 16 + segX2 * 3 + 2 * k;  // offset of idRangeOffset[k] in subtable
                const std::size_t rangeOffset = r.u16(s + rangeAt);
                if (rangeOffset == 0 || startCode > endCode) continue;
                if (rangeAt + rangeOffset + (endCode - startCode) * 2 + 2 > len) return false;
            }
        } else if (format == 6) {
            if (len < 10 || 10 + static_cast<std::size_t>(r.u16(s + 8)) * 2 > len) return false;
        } else if (format == 0) {
            if (len < 262) return false;
        }
    }
    return true;
}

// Checks that a simple glyph's end points, instructions, flags and coordinates fit inside it.
bool validateSimpleGlyph(const Reader& r, std::size_t g, std::size_t len, int contours) {
    const std::size_t end = g + len;
    if (10 + 2 * static_cast<std::size_t>(contours) + 2 > len) return false;
    std::size_t p = g + 10;
    int lastEnd = -1;
    for (int i = 0; i < contours; ++i) {
        const int e = r.u16(p + 2 * static_cast<std::size_t>(i));
        if (e <= lastEnd) return false;
        lastEnd = e;
    }
    const std::size_t points = contours > 0 ? static_cast<std::size_t>(lastEnd) + 1 : 0;
    p += 2 * static_cast<std::size_t>(contours);
    const std::size_t ins = r.u16(p);
    p += 2 + ins;
    if (p > end) return false;
    std::size_t xBytes = 0, yBytes = 0, seen = 0;
    while (seen < points) {
        if (p >= end) return false;
        const uint8_t f = r.u8(p++);
        std::size_t repeat = 1;
        if (f & 8) {
            if (p >= end) return false;
            repeat += r.u8(p++);
        }
        if (seen + repeat > points) repeat = points - seen;  // stb also stops at the point count
        xBytes += repeat * ((f & 2) ? 1 : ((f & 16) ? 0 : 2));
        yBytes += repeat * ((f & 4) ? 1 : ((f & 32) ? 0 : 2));
        seen += repeat;
    }
    return p + xBytes + yBytes <= end;
}

bool validateGlyphs(const Reader& r, const Table& loca, const Table& glyf, std::size_t numGlyphs, int locFormat) {
    const std::size_t entry = locFormat ? 4 : 2;
    if ((numGlyphs + 1) * entry > loca.len) return false;
    auto locaAt = [&](std::size_t i) -> std::size_t {
        return locFormat ? r.u32(loca.off + i * 4) : static_cast<std::size_t>(r.u16(loca.off + i * 2)) * 2;
    };
    std::vector<std::vector<uint16_t>> children(numGlyphs);
    for (std::size_t i = 0; i < numGlyphs; ++i) {
        const std::size_t a = locaAt(i), b = locaAt(i + 1);
        if (a > b || b > glyf.len) return false;
        const std::size_t len = b - a;
        if (len == 0) continue;
        if (len < 10) return false;
        const std::size_t g = glyf.off + a;
        const int contours = r.s16(g);
        if (contours >= 0) {
            if (!validateSimpleGlyph(r, g, len, contours)) return false;
            continue;
        }
        std::size_t p = g + 10;
        const std::size_t end = g + len;
        for (int guard = 0; guard < 1024; ++guard) {
            if (p + 4 > end) return false;
            const uint16_t flags = r.u16(p);
            const uint16_t child = r.u16(p + 2);
            if (child >= numGlyphs) return false;
            // Point-matched placement (ARGS_ARE_XY_VALUES clear) is unsupported by stb and asserts.
            if (!(flags & 2)) return false;
            children[i].push_back(child);
            p += 4 + ((flags & 1) ? 4 : 2);
            if (flags & 8) p += 2;
            else if (flags & 64) p += 4;
            else if (flags & 128) p += 8;
            if (p > end) return false;
            if (!(flags & 32)) break;
            if (guard == 1023) return false;
        }
    }
    // Composite glyphs must form a shallow DAG (stb recurses into components).
    std::vector<uint8_t> state(numGlyphs, 0);  // 0 = unvisited, 1 = on stack, 2 = done
    std::vector<std::pair<std::size_t, std::size_t>> stack;
    for (std::size_t root = 0; root < numGlyphs; ++root) {
        if (state[root] || children[root].empty()) continue;
        stack.push_back({root, 0});
        state[root] = 1;
        while (!stack.empty()) {
            auto& [node, next] = stack.back();
            if (stack.size() > 32) return false;
            if (next < children[node].size()) {
                const std::size_t c = children[node][next++];
                if (state[c] == 1) return false;
                if (state[c] == 0) { state[c] = 1; stack.push_back({c, 0}); }
            } else {
                state[node] = 2;
                stack.pop_back();
            }
        }
    }
    return true;
}

} // namespace

bool validateFont(const uint8_t* data, std::size_t size) {
    if (data == nullptr || size < 12 || size > MAX_FONT_BYTES) return false;
    const Reader r(data, size);
    const uint32_t version = r.u32(0);
    if (version != 0x00010000u && version != tag("true") && version != tag("OTTO")) return false;
    const std::size_t numTables = r.u16(4);
    if (numTables == 0 || numTables > 256 || !r.has(12, numTables * 16)) return false;

    Table head, maxp, hhea, hmtx, cmap, loca, glyf, cff, kern;
    for (std::size_t i = 0; i < numTables; ++i) {
        const std::size_t rec = 12 + 16 * i;
        const uint32_t t = r.u32(rec);
        const std::size_t off = r.u32(rec + 8), len = r.u32(rec + 12);
        if (!r.has(off, len)) return false;
        Table* dst = nullptr;
        if (t == tag("head")) dst = &head;
        else if (t == tag("maxp")) dst = &maxp;
        else if (t == tag("hhea")) dst = &hhea;
        else if (t == tag("hmtx")) dst = &hmtx;
        else if (t == tag("cmap")) dst = &cmap;
        else if (t == tag("loca")) dst = &loca;
        else if (t == tag("glyf")) dst = &glyf;
        else if (t == tag("CFF ")) dst = &cff;
        else if (t == tag("kern")) dst = &kern;
        if (dst != nullptr) *dst = {off, len, true};
    }
    if (!head.present || !maxp.present || !hhea.present || !hmtx.present || !cmap.present) return false;
    if (head.len < 54 || maxp.len < 6 || hhea.len < 36) return false;
    const int unitsPerEm = r.u16(head.off + 18);
    if (unitsPerEm < 16 || unitsPerEm > 16384) return false;
    const int locFormat = r.s16(head.off + 50);
    if (locFormat != 0 && locFormat != 1) return false;
    const std::size_t numGlyphs = r.u16(maxp.off + 4);
    if (numGlyphs == 0) return false;
    // Glyph scale is pixelHeight / (ascender - descender); a flat or inverted box would divide by zero.
    if (static_cast<int>(r.s16(hhea.off + 4)) - static_cast<int>(r.s16(hhea.off + 6)) <= 0) return false;
    const std::size_t longMetrics = r.u16(hhea.off + 34);
    if (longMetrics == 0 || longMetrics > numGlyphs) return false;
    // stb reads trailing left-side bearings for glyphs beyond the long metrics.
    if (longMetrics * 4 + (numGlyphs - longMetrics) * 2 > hmtx.len) return false;
    if (!validateCmap(r, cmap)) return false;
    if (kern.present && kern.len < 4) return false;

    if (glyf.present && loca.present) return validateGlyphs(r, loca, glyf, numGlyphs, locFormat);
    return cff.present;  // CFF outlines: stb parses them through its own range-checked buffer reader
}

namespace {

// Reads inside [lo, hi) of a byte array; every access is checked and out-of-range reads fail
// soft (ok = false), so a damaged GPOS table can only lose kerning, never read out of bounds.
struct Span {
    const uint8_t* d;
    std::size_t lo, hi;
    mutable bool ok = true;
    uint16_t u16(std::size_t o) const {
        if (o < lo || o + 2 > hi || o + 2 < o) { ok = false; return 0; }
        return static_cast<uint16_t>((d[o] << 8) | d[o + 1]);
    }
    int16_t s16(std::size_t o) const { return static_cast<int16_t>(u16(o)); }
    uint32_t u32(std::size_t o) const { return (static_cast<uint32_t>(u16(o)) << 16) | u16(o + 2); }
};

// Coverage index of a glyph, or -1.
int coverageIndex(const Span& s, std::size_t cov, int glyph) {
    const uint16_t format = s.u16(cov);
    if (format == 1) {
        int lo = 0, hi = static_cast<int>(s.u16(cov + 2)) - 1;
        while (lo <= hi && s.ok) {
            const int mid = (lo + hi) / 2;
            const int g = s.u16(cov + 4 + 2 * static_cast<std::size_t>(mid));
            if (g == glyph) return mid;
            if (g < glyph) lo = mid + 1; else hi = mid - 1;
        }
    } else if (format == 2) {
        int lo = 0, hi = static_cast<int>(s.u16(cov + 2)) - 1;
        while (lo <= hi && s.ok) {
            const int mid = (lo + hi) / 2;
            const std::size_t rec = cov + 4 + 6 * static_cast<std::size_t>(mid);
            const int start = s.u16(rec), end = s.u16(rec + 2);
            if (glyph < start) hi = mid - 1;
            else if (glyph > end) lo = mid + 1;
            else return s.u16(rec + 4) + (glyph - start);
        }
    }
    return -1;
}

int classOf(const Span& s, std::size_t def, int glyph) {
    const uint16_t format = s.u16(def);
    if (format == 1) {
        const int start = s.u16(def + 2), count = s.u16(def + 4);
        if (glyph >= start && glyph < start + count) return s.u16(def + 6 + 2 * static_cast<std::size_t>(glyph - start));
    } else if (format == 2) {
        int lo = 0, hi = static_cast<int>(s.u16(def + 2)) - 1;
        while (lo <= hi && s.ok) {
            const int mid = (lo + hi) / 2;
            const std::size_t rec = def + 4 + 6 * static_cast<std::size_t>(mid);
            const int start = s.u16(rec), end = s.u16(rec + 2);
            if (glyph < start) hi = mid - 1;
            else if (glyph > end) lo = mid + 1;
            else return s.u16(rec + 4);
        }
    }
    return 0;
}

std::size_t valueRecordSize(uint16_t format) {
    std::size_t n = 0;
    for (int b = 0; b < 8; ++b) n += (format >> b) & 1u;
    return n * 2;
}

// XAdvance of the first glyph's value record, if the record has one.
int xAdvance(const Span& s, std::size_t record, uint16_t format) {
    if (!(format & 0x0004)) return 0;
    std::size_t skip = 0;
    if (format & 0x0001) skip += 2;
    if (format & 0x0002) skip += 2;
    return s.s16(record + skip);
}

int pairAdjust(const Span& s, std::size_t sub, int g1, int g2) {
    const uint16_t format = s.u16(sub);
    const std::size_t cov = sub + s.u16(sub + 2);
    const uint16_t vf1 = s.u16(sub + 4), vf2 = s.u16(sub + 6);
    if (!s.ok) return 0;
    const int ci = coverageIndex(s, cov, g1);
    if (ci < 0 || !s.ok) return 0;
    const std::size_t size1 = valueRecordSize(vf1), size2 = valueRecordSize(vf2);
    if (format == 1) {
        if (ci >= s.u16(sub + 8)) return 0;
        const std::size_t set = sub + s.u16(sub + 10 + 2 * static_cast<std::size_t>(ci));
        const std::size_t stride = 2 + size1 + size2;
        int lo = 0, hi = static_cast<int>(s.u16(set)) - 1;
        while (lo <= hi && s.ok) {
            const int mid = (lo + hi) / 2;
            const std::size_t rec = set + 2 + stride * static_cast<std::size_t>(mid);
            const int second = s.u16(rec);
            if (second == g2) return xAdvance(s, rec + 2, vf1);
            if (second < g2) lo = mid + 1; else hi = mid - 1;
        }
    } else if (format == 2) {
        const std::size_t def1 = sub + s.u16(sub + 8), def2 = sub + s.u16(sub + 10);
        const std::size_t class1Count = s.u16(sub + 12), class2Count = s.u16(sub + 14);
        const std::size_t c1 = static_cast<std::size_t>(classOf(s, def1, g1));
        const std::size_t c2 = static_cast<std::size_t>(classOf(s, def2, g2));
        if (!s.ok || c1 >= class1Count || c2 >= class2Count) return 0;
        const std::size_t rec = sub + 16 + (c1 * class2Count + c2) * (size1 + size2);
        return xAdvance(s, rec, vf1);
    }
    return 0;
}

} // namespace

void Font::loadGpos() {
    const Reader r(data.data(), data.size());
    const std::size_t numTables = r.u16(4);
    for (std::size_t i = 0; i < numTables; ++i) {
        const std::size_t rec = 12 + 16 * i;
        if (r.u32(rec) == tag("GPOS")) {
            gposOff = r.u32(rec + 8);
            gposEnd = gposOff + r.u32(rec + 12);  // validateFont checked it lies inside the file
        }
    }
    if (gposEnd <= gposOff) return;
    const Span s{data.data(), gposOff, gposEnd};
    const std::size_t base = gposOff;
    if (s.u16(base) != 1) return;  // major version
    const std::size_t features = base + s.u16(base + 6), lookups = base + s.u16(base + 8);
    const std::size_t featureCount = s.u16(features), lookupCount = s.u16(lookups);
    std::vector<uint8_t> seen(lookupCount, 0);
    for (std::size_t f = 0; f < featureCount && s.ok; ++f) {
        const std::size_t rec = features + 2 + 6 * f;
        if (s.u32(rec) != tag("kern")) continue;
        const std::size_t feature = features + s.u16(rec + 4);
        const std::size_t indexCount = s.u16(feature + 2);
        for (std::size_t k = 0; k < indexCount && s.ok; ++k) {
            const std::size_t li = s.u16(feature + 4 + 2 * k);
            if (li >= lookupCount || seen[li]) continue;
            seen[li] = 1;
            const std::size_t lookup = lookups + s.u16(lookups + 2 + 2 * li);
            const uint16_t type = s.u16(lookup);
            const std::size_t subCount = s.u16(lookup + 4);
            for (std::size_t j = 0; j < subCount && s.ok && pairPos.size() < 512; ++j) {
                std::size_t sub = lookup + s.u16(lookup + 6 + 2 * j);
                uint16_t subType = type;
                if (type == 9 && s.u16(sub) == 1) {  // extension: points at the real subtable
                    subType = s.u16(sub + 2);
                    sub += s.u32(sub + 4);
                }
                if (subType == 2 && s.ok && sub >= gposOff && sub < gposEnd) pairPos.push_back(sub);
            }
        }
    }
    if (!s.ok) pairPos.clear();  // malformed: no GPOS kerning rather than partial nonsense
}

int Font::gposKern(int g1, int g2) const {
    if (pairPos.empty()) return 0;
    const Span s{data.data(), gposOff, gposEnd};
    for (const std::size_t sub : pairPos) {
        const int v = pairAdjust(s, sub, g1, g2);
        if (!s.ok) return 0;
        if (v != 0) return v;
    }
    return 0;
}

Font* fontLoad(const uint8_t* data, std::size_t size) {
    if (!validateFont(data, size)) return nullptr;
    Font* f = new Font();
    f->data.assign(data, data + size);
    if (!stbtt_InitFont(&f->info, f->data.data(), 0)) {
        delete f;
        return nullptr;
    }
    // stb only understands these cmap formats; any other one trips an assertion on lookup.
    {
        const std::size_t map = static_cast<std::size_t>(f->info.index_map);
        const Reader r{f->data.data(), size};
        if (!r.has(map, 14)) { delete f; return nullptr; }
        const uint16_t format = r.u16(map);
        if (format != 0 && format != 4 && format != 6 && format != 12 && format != 13) {
            delete f;
            return nullptr;
        }
        if (format == 4) {
            // stb's binary search trusts searchRange/entrySelector/rangeShift; recompute them
            // from segCountX2 in our private copy so a lying header cannot steer it off the table.
            const unsigned segCount = r.u16(map + 6) / 2;
            if (segCount == 0) { delete f; return nullptr; }
            unsigned k = 0;
            while ((2u << k) <= segCount) ++k;
            const unsigned searchRange = 2u << k;  // 2 * 2^floor(log2(segCount))
            const unsigned rangeShift = 2 * segCount - searchRange;
            auto put = [&](std::size_t o, unsigned v) {
                f->data[o] = static_cast<uint8_t>(v >> 8);
                f->data[o + 1] = static_cast<uint8_t>(v);
            };
            put(map + 8, searchRange);
            put(map + 10, k);
            put(map + 12, rangeShift);
        }
    }
    // stb walks GPOS without any bounds checks: it never sees it; Font::gposKern reads it safely.
    f->info.gpos = 0;
    f->loadGpos();
    // The kern lookup binary-searches nPairs records past an 18-byte header; drop a table
    // that is too short for its own pair count rather than rejecting the whole font.
    if (f->info.kern) {
        const std::size_t off = static_cast<std::size_t>(f->info.kern);
        const Reader r{f->data.data(), size};
        if (!r.has(off, 18) || off + 18 + std::size_t(r.u16(off + 10)) * 6 > size) f->info.kern = 0;
    }
    return f;
}

void fontFree(Font* font) {
    delete font;
}

void fontVMetrics(const Font* font, float px, float out[4]) {
    int ascent = 0, descent = 0, gap = 0;
    stbtt_GetFontVMetrics(&font->info, &ascent, &descent, &gap);
    const float scale = stbtt_ScaleForPixelHeight(&font->info, px);
    out[0] = ascent * scale;
    out[1] = descent * scale;
    out[2] = gap * scale;
    out[3] = scale;
}

int fontGlyphIndex(const Font* font, int codepoint) {
    return font->glyph(codepoint);
}

void fontLayout(const Font* font, const int* cps, int count, float px, float tracking, float* out) {
    const float scale = stbtt_ScaleForPixelHeight(&font->info, px);
    float pen = 0.0f;
    int prevGlyph = 0;
    for (int i = 0; i < count; ++i) {
        const int glyph = font->glyph(cps[i]);
        if (i > 0) {
            int kern = font->info.kern ? stbtt_GetGlyphKernAdvance(&font->info, prevGlyph, glyph) : 0;
            if (kern == 0) kern = font->gposKern(prevGlyph, glyph);
            pen += kern * scale;
        }
        out[i] = pen;
        int advance = 0, lsb = 0;
        stbtt_GetGlyphHMetrics(&font->info, glyph, &advance, &lsb);
        pen += advance * scale + tracking;
        prevGlyph = glyph;
    }
    out[count] = count > 0 ? pen - tracking : 0.0f;
}

namespace {

int blurPad(float blur) {
    // Sigma is capped at 32 px: the glow pad (3 sigma) stays bounded for any input.
    return blur > 0.3f ? static_cast<int>(std::ceil(std::min(blur, 32.0f) * 3.0f)) + 1 : 0;
}

// A glyph outline plus a pixel box computed from every outline and control point, not from
// the glyph header (which a damaged font may understate), so rasterisation stays in bounds.
struct Outline {
    const Font* font;
    stbtt_vertex* v = nullptr;
    int n = 0;
    int x0 = 0, y0 = 0, x1 = 0, y1 = 0;
    bool ok = false;

    Outline(const Font* f, int glyph, float scale) : font(f) {
        if (!(scale > 0.0f && scale < 1.0e3f)) return;
        n = stbtt_GetGlyphShape(&f->info, glyph, &v);
        if (n <= 0 || v == nullptr) return;
        float minX = 1e30f, minY = 1e30f, maxX = -1e30f, maxY = -1e30f;
        auto take = [&](float x, float y) {
            minX = std::min(minX, x); maxX = std::max(maxX, x);
            minY = std::min(minY, y); maxY = std::max(maxY, y);
        };
        for (int i = 0; i < n; ++i) {
            take(v[i].x, v[i].y);
            if (v[i].type == STBTT_vcurve || v[i].type == STBTT_vcubic) take(v[i].cx, v[i].cy);
            if (v[i].type == STBTT_vcubic) take(v[i].cx1, v[i].cy1);
        }
        const float fx0 = std::floor(minX * scale), fx1 = std::ceil(maxX * scale);
        const float fy0 = std::floor(-maxY * scale), fy1 = std::ceil(-minY * scale);  // stb's bitmap y axis points down
        // Range-check in float first: converting an out-of-range float to int is undefined.
        constexpr float LIMIT = 1.0e6f;
        for (float f : {fx0, fx1, fy0, fy1})
            if (!(f > -LIMIT && f < LIMIT)) return;
        x0 = static_cast<int>(fx0) - 1;
        x1 = static_cast<int>(fx1) + 1;
        y0 = static_cast<int>(fy0) - 1;
        y1 = static_cast<int>(fy1) + 1;
        ok = x1 > x0 && y1 > y0 && x1 - x0 <= 2048 && y1 - y0 <= 2048;
    }
    ~Outline() {
        if (v != nullptr) stbtt_FreeShape(&font->info, v);
    }
    Outline(const Outline&) = delete;
    Outline& operator=(const Outline&) = delete;
};

} // namespace

void fontGlyphBox(const Font* font, int codepoint, float px, float blur, int out[4]) {
    const float scale = stbtt_ScaleForPixelHeight(&font->info, px);
    const Outline o(font, font->glyph(codepoint), scale);
    if (!o.ok) { out[0] = out[1] = out[2] = out[3] = 0; return; }
    const int pad = blurPad(blur);
    out[0] = o.x1 - o.x0 + 2 * pad;
    out[1] = o.y1 - o.y0 + 2 * pad;
    out[2] = o.x0 - pad;
    out[3] = o.y0 - pad;
}

void fontRasterize(const Font* font, int codepoint, float px, float blur, float gamma, uint8_t* image, int imageW,
                   int imageH, int dstX, int dstY) {
    const float scale = stbtt_ScaleForPixelHeight(&font->info, px);
    Outline o(font, font->glyph(codepoint), scale);
    if (!o.ok) return;
    const int pad = blurPad(blur);
    const int gw = o.x1 - o.x0, gh = o.y1 - o.y0;
    const int w = gw + 2 * pad, h = gh + 2 * pad;
    std::vector<uint8_t> cov(static_cast<std::size_t>(w) * h, 0);
    stbtt__bitmap bmp;
    bmp.w = gw;
    bmp.h = gh;
    bmp.stride = w;
    bmp.pixels = cov.data() + static_cast<std::ptrdiff_t>(pad) * w + pad;
    stbtt_Rasterize(&bmp, 0.35f, o.v, o.n, scale, scale, 0.0f, 0.0f, o.x0, o.y0, 1, font->info.userdata);
    if (pad > 0) blurAlpha(cov.data(), w, h, w, std::min(blur, 32.0f));

    uint8_t lut[256];
    const double g = gamma > 0.05f ? gamma : 1.0;
    for (int i = 0; i < 256; ++i) lut[i] = static_cast<uint8_t>(std::lround(std::pow(i / 255.0, g) * 255.0));

    for (int y = 0; y < h; ++y) {
        const int iy = dstY + y;
        if (iy < 0 || iy >= imageH) continue;
        for (int x = 0; x < w; ++x) {
            const int ix = dstX + x;
            if (ix < 0 || ix >= imageW) continue;
            uint8_t* p = image + (static_cast<std::ptrdiff_t>(iy) * imageW + ix) * 4;
            p[0] = p[1] = p[2] = 255;
            p[3] = lut[cov[static_cast<std::size_t>(y) * w + x]];
        }
    }
}

} // namespace nativeui
