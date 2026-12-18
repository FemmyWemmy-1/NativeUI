// JNI bridge: dev.nativeui.nativebridge.NativeBridge <-> nativeui core.
//
// Arrays are accessed with Get/ReleasePrimitiveArrayCritical (no copies on HotSpot) and all
// lengths are re-validated here, so a bad call from Java can never write out of bounds.
#include <jni.h>

#include <algorithm>
#include <cstring>
#include <cstdint>
#include <string>
#include <vector>

#include "nativeui/core.hpp"

#ifdef NATIVEUI_HAVE_JNI_HEADER
#include "dev_nativeui_nativebridge_NativeBridge.h"
#endif

#ifndef NATIVEUI_VERSION
#define NATIVEUI_VERSION "dev"
#endif

using namespace nativeui;

namespace {

constexpr jint ABI_VERSION = 4;  // bump when a native signature or data layout changes

// Validates an array argument. Must run before any critical region is entered, because
// GetArrayLength / ThrowNew are not allowed while a critical region is held.
bool check(JNIEnv* env, jarray array, jint minLength, jint* length = nullptr) {
    const char* problem = nullptr;
    jint len = 0;
    if (array == nullptr) problem = "array is null";
    else if ((len = env->GetArrayLength(array)) < minLength) problem = "array too short";
    if (problem != nullptr) {
        jclass cls = env->FindClass("java/lang/IllegalArgumentException");
        if (cls != nullptr) env->ThrowNew(cls, problem);
        return false;
    }
    if (length != nullptr) *length = len;
    return true;
}

// RAII wrapper around Get/ReleasePrimitiveArrayCritical (zero-copy on HotSpot).
template <typename T>
class Critical {
public:
    Critical(JNIEnv* env, jarray array, jint mode) : env_(env), array_(array), mode_(mode) {
        data_ = static_cast<T*>(env->GetPrimitiveArrayCritical(array, nullptr));
    }
    ~Critical() {
        if (data_ != nullptr) env_->ReleasePrimitiveArrayCritical(array_, data_, mode_);
    }
    Critical(const Critical&) = delete;
    Critical& operator=(const Critical&) = delete;

    T* get() const { return data_; }
    explicit operator bool() const { return data_ != nullptr; }

private:
    JNIEnv* env_;
    jarray array_;
    jint mode_;
    T* data_ = nullptr;
};

RectRadii radii(const float* p) { return {p[4], p[5], p[6], p[7]}; }

// Geometry entry points share one shape: params in, quads out, returns the quad count
// (which may exceed out.length / 5; the caller then grows its buffer and calls again).
template <typename F>
jint raster(JNIEnv* env, jfloatArray params, jint paramCount, jfloatArray out, F&& fn) {
    jint outLength = 0;
    if (!check(env, params, paramCount) || !check(env, out, 0, &outLength)) return 0;
    Critical<jfloat> p(env, params, JNI_ABORT);
    Critical<jfloat> o(env, out, 0);
    if (!p || !o) return 0;
    QuadSink sink{o.get(), outLength / QUAD_STRIDE};
    return fn(p.get(), sink);
}

} // namespace

extern "C" {

JNIEXPORT jint JNICALL Java_dev_nativeui_nativebridge_NativeBridge_abiVersion(JNIEnv*, jclass) {
    return ABI_VERSION;
}

JNIEXPORT jstring JNICALL Java_dev_nativeui_nativebridge_NativeBridge_buildInfo(JNIEnv* env, jclass) {
    std::string info = "nativeui-native " NATIVEUI_VERSION;
#if defined(__clang__)
    info += " clang " __clang_version__;
#elif defined(__GNUC__)
    info += " gcc " __VERSION__;
#elif defined(_MSC_VER)
    info += " msvc " + std::to_string(_MSC_VER);
#endif
#if defined(__x86_64__) || defined(_M_X64)
    info += " x86_64";
#elif defined(__aarch64__) || defined(_M_ARM64)
    info += " aarch64";
#endif
    return env->NewStringUTF(info.c_str());
}

JNIEXPORT jdouble JNICALL Java_dev_nativeui_nativebridge_NativeBridge_ease(JNIEnv*, jclass, jint type, jdouble t) {
    return ease(type, t);
}

JNIEXPORT void JNICALL Java_dev_nativeui_nativebridge_NativeBridge_easeBatch(JNIEnv* env, jclass, jint type,
                                                                             jfloatArray in, jfloatArray out, jint count) {
    if (count <= 0 || !check(env, in, count) || !check(env, out, count)) return;
    Critical<jfloat> src(env, in, JNI_ABORT);
    Critical<jfloat> dst(env, out, 0);
    if (!src || !dst) return;
    for (jint i = 0; i < count; ++i) dst.get()[i] = static_cast<jfloat>(ease(type, src.get()[i]));
}

JNIEXPORT jdouble JNICALL Java_dev_nativeui_nativebridge_NativeBridge_cubicBezier(JNIEnv*, jclass, jdouble x1, jdouble y1,
                                                                                  jdouble x2, jdouble y2, jdouble t) {
    return cubicBezier(x1, y1, x2, y2, t);
}

JNIEXPORT void JNICALL Java_dev_nativeui_nativebridge_NativeBridge_tickAnimations(JNIEnv* env, jclass, jfloatArray state,
                                                                                  jint slots, jfloat dt) {
    if (slots <= 0 || !check(env, state, slots * ANIM_STRIDE)) return;
    Critical<jfloat> s(env, state, 0);
    if (s) tickAnimations(s.get(), slots, dt);
}

JNIEXPORT void JNICALL Java_dev_nativeui_nativebridge_NativeBridge_sampleKeyframes(JNIEnv* env, jclass, jint kind,
                                                                                    jfloatArray times, jfloatArray values,
                                                                                    jint n, jfloatArray ease,
                                                                                    jfloatArray queries, jfloatArray out,
                                                                                    jint count) {
    if (n < 0 || count <= 0) return;
    if (!check(env, times, n) || !check(env, values, n) || !check(env, queries, count) || !check(env, out, count)) return;
    if (ease != nullptr && !check(env, ease, 4 * std::max<jint>(0, n - 1))) return;
    Critical<jfloat> t(env, times, JNI_ABORT);
    Critical<jfloat> v(env, values, JNI_ABORT);
    Critical<jfloat> q(env, queries, JNI_ABORT);
    Critical<jfloat> o(env, out, 0);
    if (!t || !v || !q || !o) return;
    if (ease != nullptr) {
        Critical<jfloat> e(env, ease, JNI_ABORT);
        if (!e) return;
        sampleKeyframes(kind, t.get(), v.get(), n, e.get(), q.get(), o.get(), count);
    } else {
        sampleKeyframes(kind, t.get(), v.get(), n, nullptr, q.get(), o.get(), count);
    }
}

// Returns the number of samples; writes min(that, out.length / 3) of them as (x, y, length).
JNIEXPORT jint JNICALL Java_dev_nativeui_nativebridge_NativeBridge_flattenPath(JNIEnv* env, jclass, jint kind,
                                                                               jfloatArray points, jint n,
                                                                               jboolean closed, jint samplesPerSegment,
                                                                               jfloatArray out) {
    jint outLength = 0;
    if (n <= 0) return 0;
    n = std::min<jint>(n, MAX_PATH_POINTS);
    if (!check(env, points, 2 * n) || !check(env, out, 0, &outLength)) return 0;
    Critical<jfloat> p(env, points, JNI_ABORT);
    Critical<jfloat> o(env, out, 0);
    if (!p || !o) return 0;
    return flattenPath(kind, p.get(), n, closed == JNI_TRUE, samplesPerSegment, o.get(), outLength / 3);
}

JNIEXPORT jint JNICALL Java_dev_nativeui_nativebridge_NativeBridge_lerpColor(JNIEnv*, jclass, jint a, jint b, jfloat t,
                                                                             jint space) {
    return static_cast<jint>(lerpColor(static_cast<uint32_t>(a), static_cast<uint32_t>(b), t, space));
}

JNIEXPORT void JNICALL Java_dev_nativeui_nativebridge_NativeBridge_gradient(JNIEnv* env, jclass, jintArray colors,
                                                                            jfloatArray stops, jint n, jintArray out,
                                                                            jint samples, jint space) {
    if (n <= 0 || samples <= 0) return;
    if (!check(env, colors, n) || !check(env, stops, n) || !check(env, out, samples)) return;
    Critical<jint> c(env, colors, JNI_ABORT);
    Critical<jfloat> s(env, stops, JNI_ABORT);
    Critical<jint> o(env, out, 0);
    if (!c || !s || !o) return;
    gradient(reinterpret_cast<const uint32_t*>(c.get()), s.get(), n, reinterpret_cast<uint32_t*>(o.get()), samples, space);
}

JNIEXPORT jint JNICALL Java_dev_nativeui_nativebridge_NativeBridge_adjustColor(JNIEnv*, jclass, jint argb, jfloat dl,
                                                                               jfloat chroma, jfloat alpha) {
    return static_cast<jint>(adjustColor(static_cast<uint32_t>(argb), dl, chroma, alpha));
}

JNIEXPORT jfloat JNICALL Java_dev_nativeui_nativebridge_NativeBridge_signedDistance(JNIEnv* env, jclass, jfloat px,
                                                                                    jfloat py, jfloatArray rect) {
    if (!check(env, rect, 8)) return 0.0f;
    Critical<jfloat> p(env, rect, JNI_ABORT);
    if (!p) return 0.0f;
    const float* r = p.get();
    return sdRoundedRect(px, py, r[0], r[1], r[2], r[3], radii(r));
}

JNIEXPORT jint JNICALL Java_dev_nativeui_nativebridge_NativeBridge_roundedRect(JNIEnv* env, jclass, jfloatArray params,
                                                                               jfloatArray out) {
    return raster(env, params, 9, out, [](const float* a, QuadSink& sink) {
        return rasterRoundedRect(a[0], a[1], a[2], a[3], radii(a), a[8], sink);
    });
}

JNIEXPORT jint JNICALL Java_dev_nativeui_nativebridge_NativeBridge_roundedRing(JNIEnv* env, jclass, jfloatArray params,
                                                                               jfloatArray out) {
    return raster(env, params, 10, out, [](const float* a, QuadSink& sink) {
        return rasterRoundedRing(a[0], a[1], a[2], a[3], radii(a), a[8], a[9], sink);
    });
}

JNIEXPORT jint JNICALL Java_dev_nativeui_nativebridge_NativeBridge_arc(JNIEnv* env, jclass, jfloatArray params,
                                                                       jfloatArray out) {
    return raster(env, params, 7, out, [](const float* a, QuadSink& sink) {
        return rasterArc(a[0], a[1], a[2], a[3], a[4], a[5], a[6], sink);
    });
}

// params = [thickness, feather, x0, y0, x1, y1, ...]
JNIEXPORT jint JNICALL Java_dev_nativeui_nativebridge_NativeBridge_polyline(JNIEnv* env, jclass, jfloatArray params,
                                                                            jfloatArray out) {
    jint length = 0, outLength = 0;
    if (!check(env, params, 4, &length) || !check(env, out, 0, &outLength)) return 0;
    const jint points = std::min<jint>((length - 2) / 2, MAX_POLYLINE_POINTS);
    Critical<jfloat> p(env, params, JNI_ABORT);
    Critical<jfloat> o(env, out, 0);
    if (!p || !o) return 0;
    QuadSink sink{o.get(), outLength / QUAD_STRIDE};
    return rasterPolyline(p.get() + 2, points, p.get()[0], p.get()[1], sink);
}

JNIEXPORT jint JNICALL Java_dev_nativeui_nativebridge_NativeBridge_shadow(JNIEnv* env, jclass, jfloatArray params,
                                                                          jfloatArray out) {
    return raster(env, params, 12, out, [](const float* a, QuadSink& sink) {
        return rasterShadow(a[0], a[1], a[2], a[3], radii(a), a[8], a[9], a[10], a[11] >= 0.5f, sink);
    });
}

JNIEXPORT void JNICALL Java_dev_nativeui_nativebridge_NativeBridge_flexLayout(JNIEnv* env, jclass, jfloatArray container,
                                                                              jfloatArray items, jint count,
                                                                              jfloatArray out) {
    if (count <= 0) return;
    if (!check(env, container, FLEX_CONTAINER_FIELDS) || !check(env, items, count * FLEX_ITEM_STRIDE) ||
        !check(env, out, count * FLEX_OUT_STRIDE)) return;
    Critical<jfloat> c(env, container, JNI_ABORT);
    Critical<jfloat> it(env, items, JNI_ABORT);
    Critical<jfloat> o(env, out, 0);
    if (!c || !it || !o) return;
    flexLayout(c.get(), it.get(), count, o.get());
}


// ---------------------------------------------------------------- blur

JNIEXPORT void JNICALL Java_dev_nativeui_nativebridge_NativeBridge_blurImage(JNIEnv* env, jclass, jintArray argb, jint w,
                                                                             jint h, jfloat sigma) {
    if (w <= 0 || h <= 0 || static_cast<jlong>(w) * h > (1 << 26)) return;
    if (!check(env, argb, w * h)) return;
    // blurARGB allocates, so copy out instead of holding a critical region across it.
    std::vector<uint32_t> px(static_cast<std::size_t>(w) * h);
    env->GetIntArrayRegion(argb, 0, w * h, reinterpret_cast<jint*>(px.data()));
    blurARGB(px.data(), w, h, sigma);
    env->SetIntArrayRegion(argb, 0, w * h, reinterpret_cast<const jint*>(px.data()));
}

JNIEXPORT void JNICALL Java_dev_nativeui_nativebridge_NativeBridge_blurImagePointer(JNIEnv*, jclass, jlong pointer, jint w,
                                                                                    jint h, jfloat sigma) {
    if (pointer == 0 || w <= 0 || h <= 0 || static_cast<jlong>(w) * h > (1 << 26)) return;
    blurRGBA(reinterpret_cast<uint8_t*>(static_cast<std::uintptr_t>(pointer)), w, h, w * 4, sigma);
}

// ---------------------------------------------------------------- fonts

JNIEXPORT jboolean JNICALL Java_dev_nativeui_nativebridge_NativeBridge_fontValidate(JNIEnv* env, jclass, jbyteArray data) {
    jint len = 0;
    if (!check(env, data, 0, &len)) return JNI_FALSE;
    std::vector<uint8_t> bytes(static_cast<std::size_t>(len));
    env->GetByteArrayRegion(data, 0, len, reinterpret_cast<jbyte*>(bytes.data()));
    return validateFont(bytes.data(), bytes.size()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL Java_dev_nativeui_nativebridge_NativeBridge_fontLoad(JNIEnv* env, jclass, jbyteArray data) {
    jint len = 0;
    if (!check(env, data, 0, &len)) return 0;
    std::vector<uint8_t> bytes(static_cast<std::size_t>(len));
    env->GetByteArrayRegion(data, 0, len, reinterpret_cast<jbyte*>(bytes.data()));
    Font* f = fontLoad(bytes.data(), bytes.size());
    return static_cast<jlong>(reinterpret_cast<std::uintptr_t>(f));
}

JNIEXPORT void JNICALL Java_dev_nativeui_nativebridge_NativeBridge_fontFree(JNIEnv*, jclass, jlong handle) {
    fontFree(reinterpret_cast<Font*>(static_cast<std::uintptr_t>(handle)));
}

JNIEXPORT void JNICALL Java_dev_nativeui_nativebridge_NativeBridge_fontVMetrics(JNIEnv* env, jclass, jlong handle,
                                                                                jfloat px, jfloatArray out) {
    if (handle == 0 || !check(env, out, 4)) return;
    float m[4];
    fontVMetrics(reinterpret_cast<Font*>(static_cast<std::uintptr_t>(handle)), px, m);
    env->SetFloatArrayRegion(out, 0, 4, m);
}

JNIEXPORT jint JNICALL Java_dev_nativeui_nativebridge_NativeBridge_fontGlyphIndex(JNIEnv*, jclass, jlong handle, jint cp) {
    if (handle == 0) return 0;
    return fontGlyphIndex(reinterpret_cast<Font*>(static_cast<std::uintptr_t>(handle)), cp);
}

JNIEXPORT void JNICALL Java_dev_nativeui_nativebridge_NativeBridge_fontLayout(JNIEnv* env, jclass, jlong handle,
                                                                              jintArray cps, jint count, jfloat px,
                                                                              jfloat tracking, jfloatArray out) {
    if (handle == 0 || count < 0 || !check(env, cps, count) || !check(env, out, count + 1)) return;
    Critical<jint> c(env, cps, JNI_ABORT);
    Critical<jfloat> o(env, out, 0);
    if (!c || !o) return;
    fontLayout(reinterpret_cast<Font*>(static_cast<std::uintptr_t>(handle)), c.get(), count, px, tracking, o.get());
}

JNIEXPORT void JNICALL Java_dev_nativeui_nativebridge_NativeBridge_fontGlyphBox(JNIEnv* env, jclass, jlong handle, jint cp,
                                                                                jfloat px, jfloat blur, jintArray out) {
    if (handle == 0 || !check(env, out, 4)) return;
    int box[4];
    fontGlyphBox(reinterpret_cast<Font*>(static_cast<std::uintptr_t>(handle)), cp, px, blur, box);
    env->SetIntArrayRegion(out, 0, 4, box);
}

JNIEXPORT void JNICALL Java_dev_nativeui_nativebridge_NativeBridge_fontRasterize(JNIEnv*, jclass, jlong handle, jint cp,
                                                                                 jfloat px, jfloat blur, jfloat gamma,
                                                                                 jlong image, jint imageW, jint imageH,
                                                                                 jint dstX, jint dstY) {
    if (handle == 0 || image == 0 || imageW <= 0 || imageH <= 0) return;
    fontRasterize(reinterpret_cast<Font*>(static_cast<std::uintptr_t>(handle)), cp, px, blur, gamma,
                  reinterpret_cast<uint8_t*>(static_cast<std::uintptr_t>(image)), imageW, imageH, dstX, dstY);
}

} // extern "C"
