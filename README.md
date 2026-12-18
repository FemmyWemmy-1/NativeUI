# NativeUI

A UI library for **Fabric** mods on **Minecraft 1.21.11**. It adds glassmorphism, springs and
eased animations, and dynamic overlays to Minecraft's GUI. All the arithmetic runs in a
**C++ core**, and the Java side reaches it through **JNI**.

| | |
|---|---|
| Mod id | `nativeui` |
| Version | `1.0.0` |
| Minecraft | `1.21.11` |
| Loader | Fabric Loader `>= 0.18`, Fabric API |
| Java | 21 |

## Features

- **Glassmorphism.** Glass surfaces are translucent bodies with a gradient tint, a specular sheen
  and a gradient hairline rim. Each has a Gaussian soft shadow that is cut out under the glass.
  Inside a world, Minecraft's own menu blur sits behind them. Styles can be cross-faded at runtime.
- **Anti-aliased vector shapes.** You get rounded rectangles with per-corner radii, outlines,
  circles, arcs and rings with round caps, and drop shadows and glows. They are tessellated
  natively from signed distance fields at real framebuffer resolution.
- **Animation.** Springs use an exact damped-oscillator solution, so they stay stable at any
  frame rate. Tweens have 35 easing curves, including the cubic-bezier curves from Material and
  Fluent. Colours cross-fade in OKLab. Every animation advances in **one batched native call
  per frame**.
- **Dynamic overlays.** Toast notifications slide in, stack, re-flow on springs, time out and
  animate away. HUD cards resize themselves on springs when their content changes. You can also
  write custom `Overlay`s, drawn on the HUD and/or above any screen.
- **Components.** `GlassPanel`, `GlassButton` (with hover lift, press squash and a ripple),
  `Toggle`, `Slider`, `ProgressBar`, `ProgressRing`, `Spinner`, `Label`, `Separator` and
  `Spacer`. `NativeUIScreen` hosts them and opens and closes with a spring zoom and fade.
- **Flexbox layout.** Direction, gap, padding, grow and shrink with min/max limits, justify and
  align. The native layout solver handles all of it.
- **Java fallback.** If no native library ships for a platform, the same API runs on a pure-Java
  port of the core. Unit tests keep the two backends pixel-identical.

## How it works

```
 your mod ──► components / UIRenderer / overlays (Java, client)
                    │  float[] params, float[] state
                    ▼
              NativeMath ──► NativeBridge (JNI) ──► libnativeui (C++17)
                    │                                 ├─ easing.cpp     35 curves + cubic-bezier solver
                    │ (fallback: JavaMathBackend)     ├─ animation.cpp  batched springs / tweens
                    ▼                                 ├─ color.cpp      sRGB / linear / OKLab / OKLCH
              coverage quads                          ├─ geometry.cpp   SDF rasteriser → AA quads
                    │                                 └─ layout.cpp     flexbox solver
                    ▼
     GuiGraphics.fill / fillGradient (vanilla GUI pipeline)
```

The rasteriser walks each shape row by row. It samples the SDF per pixel only where an edge can
lie, and takes one sample for each long run between edges. It then merges equal neighbouring
pixels horizontally and equal rows vertically. A 300×200 rounded panel at GUI scale 3 comes out
as roughly 150 rectangles. The results are cached (LRU), so a static panel costs nothing to
tessellate after its first frame. Everything is submitted through the normal GUI pipeline, which
keeps NativeUI compatible with other mods, Minecraft's layering and the menu blur.

JNI calls pass whole arrays: an entire shape, an entire layout, or all live animations at once.
The arrays are accessed with `GetPrimitiveArrayCritical`, so no copies are made. Every length is
re-validated on the native side.

## Quick start

Open the showcase in game with `/nativeui`.

| Command | |
|---|---|
| `/nativeui` or `/nativeui demo` | component showcase |
| `/nativeui hud` | toggle the live glass HUD card |
| `/nativeui toast <message>` | show a notification |
| `/nativeui info` | active math backend, quads per frame, cache stats |

### A screen

```java
public class MyScreen extends NativeUIScreen {
    public MyScreen() { super(Component.literal("My screen")); }

    @Override
    protected UIContainer build() {
        GlassPanel panel = GlassPanel.of(GlassStyle.DARK.withRadius(12));
        panel.padding(14).gap(8).width(260);

        ProgressBar bar = new ProgressBar();
        panel.add(
            Label.title("Settings"),
            Toggle.of("Fancy mode", true, on -> { /* ... */ }),
            Slider.of("Volume", 0, 1, 0.5f, bar::progress),
            bar,
            UIContainer.row().gap(6).add(
                Spacer.flexible(),
                GlassButton.accent("Done", Colors.ACCENT, b -> onClose())));
        return panel;
    }
}
```

### Notifications and HUD overlays

```java
Notification.success("Saved", "Your world was backed up.").show();
Notification.builder().title("Boss incoming").message("Prepare yourself")
        .accent(0xFFFF5577).duration(8000).show();

HudPanel card = OverlayManager.get().add(new HudPanel(Anchor.TOP_RIGHT, () -> List.of(
        Component.literal("FPS " + Minecraft.getInstance().getFps()))));
card.close(); // animates out, then removes itself
```

### Drawing directly

```java
UIRenderer r = UIRenderer.of(guiGraphics);
r.glass(x, y, 160, 90, GlassStyle.FROSTED);
r.roundedRect(x, y, 80, 20, Radii.top(6), 0xFF7C9CFF, 0xFFA78BFA); // vertical OKLab gradient
r.shadow(x, y, 80, 20, Radii.all(6), Shadow.glow(0x807C9CFF, 10), true);
r.arc(cx, cy, 12, 3, 0, 270, Colors.CYAN);                          // 0° = 12 o'clock, clockwise
r.pushAlpha(0.5f); /* ... */ r.popAlpha();
```

### Animation outside components

```java
AnimatedFloat x = AnimatedFloat.spring(0, SpringConfig.WOBBLY);
x.to(100);             // keeps momentum if retargeted mid-flight
AnimatedFloat fade = AnimatedFloat.tween(0, 300, Easing.EMPHASIZED).to(1).delay(150);
AnimatedColor c = AnimatedColor.of(0xFF223344).to(0xFFFF8800);  // OKLab cross-fade
float v = NativeMath.ease(Easing.OUT_BOUNCE, t);
```

## Using NativeUI from another mod

Build the jar (see below), then depend on it and bundle it:

```groovy
dependencies {
    modImplementation files("libs/nativeui-1.0.0.jar")
    include files("libs/nativeui-1.0.0.jar")   // jar-in-jar, optional
}
```

Add `"nativeui": ">=1.0.0"` to your `fabric.mod.json` `depends`. Running
`./gradlew publishToMavenLocal` also works, followed by
`modImplementation "dev.nativeui:nativeui:1.0.0"` with `mavenLocal()`.

## Building

You need JDK 21, CMake 3.16 or newer, and a C++17 compiler (GCC, Clang or MSVC).

```bash
./gradlew build                 # compiles C++ for this machine, runs tests, builds the jar
./gradlew runClient             # dev client
./gradlew runClient -PnativeuiShowcase   # opens the showcase on start
./gradlew build -PskipNativeBuild        # no C++ toolchain: Java fallback only
```

Gradle runs `javac -h`, which generates the JNI header. CMake then builds `native/`, and the
library is packed into the jar under `/natives/<os>-<arch>/`. The C++ build includes the
generated header, so any drift between Java and C++ signatures is a compile error.

A jar from a local build only contains the library for the machine that built it. On other
platforms it falls back to Java. The GitHub Actions workflow (`.github/workflows/build.yml`)
compiles the core on Linux (x86_64 and aarch64), Windows (x86_64) and macOS (arm64 and x86_64).
It places the results in `natives-prebuilt/<platform>/` and assembles a single jar that covers
all five platforms.

At runtime the library is extracted, content-addressed, to
`<tmp>/nativeui-natives/<sha256>/`, which lets several game instances share one copy.

| System property | Effect |
|---|---|
| `-Dnativeui.forceJava=true` | do not load native code; use the Java backend |
| `-Dnativeui.library=/path/libnativeui.so` | load this library instead of the bundled one |
| `-Dnativeui.debug.showcase=true` | open the showcase on the title screen |

## Project layout

```
native/                     C++ core + CMake
  include/nativeui/core.hpp   shared API and data layouts
  src/*.cpp                   easing, animation, colour, geometry, layout, JNI bridge
src/main/java/dev/nativeui/ platform-independent library (no Minecraft classes)
  nativebridge/               JNI declarations, library loader
  math/                       NativeMath facade, native + Java backends, QuadBuffer
  anim/                       AnimationEngine, AnimatedFloat, AnimatedColor, Easing, SpringConfig
  layout/                     FlexSolver and layout enums
src/client/java/dev/nativeui/client/
  render/                     UIRenderer, GlassStyle, Shadow, Radii, Colors
  ui/                         components
  screen/                     NativeUIScreen
  overlay/                    OverlayManager, Notification, HudPanel
  demo/                       showcase screen and HUD
src/test/java/              backend parity and animation tests
```
