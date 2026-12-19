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
  Styles can be cross-faded at runtime.
- **Backdrop blur.** Glass panels, HUD cards and toasts frost whatever is behind them (the world,
  or the title panorama). The blur runs on the GPU and is masked to the panel's anti-aliased
  rounded shape. There are three strengths, set per `GlassStyle`.
- **Custom fonts.** TrueType/OpenType text is rendered at real screen resolution, with kerning,
  letter spacing, drop shadows and blurred glows. Inter ships with the mod. About 2,400 more
  families download on demand from [Fontsource](https://fontsource.org) or Google Fonts and are
  cached on disk. Glyphs are rasterised natively, and font files are checked by a structural
  validator before the parser sees them.
- **Anti-aliased vector shapes.** You get rounded rectangles with per-corner radii, outlines,
  circles, arcs and rings with round caps, polyline strokes (chevrons, check marks, sparklines),
  and drop shadows and glows. They are tessellated
  natively from signed distance fields at real framebuffer resolution.
- **Animation.** Springs use an exact damped-oscillator solution, so they stay stable at any
  frame rate. Tweens have 35 easing curves, including the cubic-bezier curves from Material and
  Fluent, or any custom `cubic-bezier(x1, y1, x2, y2)`. Colours cross-fade in OKLab. Every
  animation advances in **one batched native call per frame**.
- **Animation physics.** Besides springs and tweens there is gravity (a value drops onto its
  target and bounces, solved exactly bounce by bounce) and inertia (`fling`: a flicked value
  coasts to a stop and rubber-bands at bounds, like a scroll view). `Keyframes` interpolate
  any number of values with Catmull-Rom, monotone (no overshoot), linear or step curves, with
  an optional cubic-bezier ease per segment. `MotionPath` moves things in 2D along centripetal
  Catmull-Rom splines or Bézier chains at constant speed, and reports the heading angle. The
  splines are evaluated and flattened natively.
- **Dynamic overlays.** Toast notifications slide in, stack, re-flow on springs, time out and
  animate away. HUD cards resize themselves on springs when their content changes. You can also
  write custom `Overlay`s, drawn on the HUD and/or above any screen.
- **Components.** `GlassPanel`, `GlassButton` (with hover lift, press squash and a ripple),
  `Toggle`, `Slider`, `ProgressBar`, `ProgressRing`, `Spinner`, `Label`, `Separator`,
  `Spacer`, `TextField`, `Dropdown` and `ContextMenu`. `NativeUIScreen` hosts them and opens and closes with a
  spring zoom and fade.
- **Text input.** `TextField` is a glass input with an animated focus ring, a floating label, a
  smooth caret, selection, undo/redo, the clipboard, word-wise editing, horizontal scrolling,
  input filters (a rejected key shakes the field), validation and a password mode. Focus moves
  with Tab and Shift+Tab, and Escape or a click elsewhere drops it.
- **Dropdown select.** `Dropdown<T>` opens a floating list that springs out of the field. It opens
  upwards when there is no room below. Rows fade in one after another, a highlight pill glides
  between them, the chosen option gets a check mark and the chevron morphs into an up arrow.
  Long lists scroll by wheel, scrollbar or keyboard. It supports type-ahead search, disabled
  options and the full keyboard. The list is a `Popup`: a layer above the whole component tree
  that takes clicks first, which you can also use for your own menus.
- **Context menus.** Attach a `ContextMenu` to any component and it opens on right-click, the
  Menu key or Shift+F10. Menus spring out of the cursor corner and flip to stay on screen. They
  have headers, separators, keyboard-shortcut hints, check items, disabled and destructive
  (red) items, and nested submenus. Submenus open on hover and forgive a diagonal path from the
  parent row to the submenu. Menus support the full keyboard and type-ahead.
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
                    │                                 ├─ layout.cpp     flexbox solver
                    ▼                                 ├─ font.cpp       font validation, kerning, glyphs
     one GUI element per shape / text run             └─ blur.cpp       Gaussian image / glyph blur
     (vanilla GUI pipelines; glyph atlas, GPU backdrop blur)
```

The rasteriser walks each shape row by row. It samples the SDF per pixel only where an edge can
lie, and takes one sample for each long run between edges. It then merges equal neighbouring
pixels horizontally and equal rows vertically. A 300×200 rounded panel at GUI scale 3 comes out
as roughly 150 rectangles. The results are cached (LRU), so a static panel costs nothing to
tessellate after its first frame.

Each shape is then handed to Minecraft as **one** GUI element that carries all of its
rectangles. The same goes for each text draw, which is one element per glyph-atlas page. Minecraft's GUI renderer
(1.21.6 and later) places every new element by checking it against the elements already submitted,
so that work grows with the square of the element count. Submitting every rectangle on its own
would turn a dashboard-sized screen into more than 20,000 elements, and would stall the game. As
single elements, the same screen is about 250 elements. Everything still goes through the normal
GUI pipelines, which keeps NativeUI compatible with other mods, Minecraft's layering and the menu
blur. The bundled Inter fonts are parsed on a background thread at startup, so the first screen
that uses them does not wait for them.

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
| `/nativeui font <family> [weight]` | download a font (e.g. `/nativeui font "Space Grotesk" 500`) and show a sample |
| `/nativeui fonts` | list loaded fonts |
| `/nativeui blur on\|off` | toggle backdrop blur |
| `/nativeui info` | active math backend, quads per frame, glyph atlas and cache stats |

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

### Custom fonts

```java
// Bundled (no network): Inter Regular, SemiBold and Bold.
TextStyle body = TextStyle.of(Fonts.inter(), 11, Colors.TEXT);
TextStyle heading = TextStyle.of(Fonts.interBold(), 18, Colors.TEXT)
        .withGlow(0x907FA8FF, 2.5f)          // blurred copy of the glyphs behind the text
        .withShadow(0x60000000, 0.5f)
        .withTracking(0.2f);                 // letter spacing, GUI units

// Any Fontsource family: usable at once, draws with Inter until the download finishes.
UIFont grotesk = Fonts.remote(FontRequest.of("Space Grotesk", 500));
Fonts.download(FontRequest.of("Playfair Display", 700).withItalic(true))
        .thenAccept(font -> label.style(heading.withFont(font)));     // completes on the render thread
Fonts.remote(FontRequest.of("Lobster").from(FontProvider.GOOGLE_FONTS));
UIFont mine = Fonts.load(Path.of("config/mymod/MyFont.ttf"));        // or a local file / byte[]

Label.of("Hello").style(heading);
Label.of(longText).style(body).ellipsis(true);           // "…" instead of overflowing
GlassButton.of("Play", b -> start()).textStyle(body);
Notification.builder().title("Saved").message("All good").font(grotesk).show();
r.text("Score 1200", x, y, heading);   // UIRenderer; also textWidth / textHeight / textCentered
```

`size` is the height of the ascender-to-descender box in GUI units, about 1.2× a CSS font-size.
At 11 it matches the vanilla font's cap height. Glyphs are rasterised at `size × GUI scale`
pixels and packed into 1024² atlas pages, so text stays sharp at every GUI scale. Code points a
font lacks fall back to Inter, then to the font's own missing-glyph box.

**Where fonts come from.** These are the sources compared:

| Source | Fonts | API key | Format NativeUI can read | Verdict |
|---|---|---|---|---|
| **Fontsource** (`api.fontsource.org`, files on jsDelivr) | ~2,400 (all of Google Fonts plus independent open-source families) | none | `.ttf` per weight, style and subset | **default**: keyless JSON metadata (weights, styles, licence), stable CDN |
| Google Fonts CSS API (`fonts.googleapis.com/css2`) | ~1,900 | none for CSS (the family-list API needs one) | `.ttf` on `fonts.gstatic.com` for non-browser clients | supported as `FontProvider.GOOGLE_FONTS` |
| Bunny Fonts, Adobe Fonts | | | WOFF/WOFF2 only, or kit-locked | not usable |

Fontsource downloads use the Latin subset. Glyphs outside it come from the fallback font.

**Safety.** Fonts are untrusted input. The downloader only uses HTTPS, only talks to those four
hosts (it re-checks every redirect), caps responses at 16 MB, and requires every file to pass
validation before it is cached or used. The native side validates the table directory and
every table the rasteriser indexes into: `head`, `maxp`, `hhea`, `hmtx`, `cmap` (all formats it
uses), `loca` and `glyf` (each glyph's points, flags and coordinates, and composite glyphs,
checked for cycles and depth). It recomputes untrusted cmap search fields, and it reads GPOS pair
kerning with its own bounds-checked parser instead of stb's. The validator and rasteriser were
fuzzed with AddressSanitizer and UBSan. The cache lives in
`<game dir>/nativeui/fonts/` and holds files only, never code.

Custom fonts need the native library. Under the Java fallback, `TextStyle` text is drawn with the
vanilla font, scaled to the requested size.

### Backdrop blur

```java
GlassStyle.DARK            // MEDIUM blur (DARK, LIGHT); FROSTED uses HEAVY; CHIP has none
style.withBlur(BackdropBlur.Level.LIGHT)
r.backdrop(x, y, w, h, Radii.all(8), BackdropBlur.Level.HEAVY);   // just the frosted layer
BackdropBlur.setEnabled(false);                                   // or -Dnativeui.backdropBlur=false
NativeMath.blur(argbPixels, width, height, sigma);                // CPU Gaussian blur of an image
```

The first time a blur level is used in a frame, the scene is copied out of the main framebuffer.
It is blurred with three horizontal and vertical box passes on the GPU (`assets/nativeui/post_effect/`),
which approximates a Gaussian. Panels then sample it inside their shape. Panels see the scene
behind the GUI, not other GUI elements, so glass nested inside glass should use a style without
blur. `GlassStyle.CHIP`, the default for buttons, has none.

### Text input

```java
TextField name = TextField.of("Server name\u2026")        // placeholder
    .label("Name")                                       // floats above the text once focused/filled
    .maxLength(32)                                       // in code points
    .filter(s -> s.matches("[\\w .-]*"))                // edits that fail are refused (shake)
    .validator(s -> s.length() >= 3)                     // failing text gets a red ring
    .onChange(s -> preview.text(Component.literal(s)))
    .onSubmit(s -> save(s));                             // Enter
TextField secret = TextField.of("Token").password(true).accent(Colors.CYAN);

name.text("Survival");   // set without firing onChange (clears undo history)
name.requestFocus();     // any UIComponent can take focus once it is in a screen
name.isValid();
```

| Key | Action |
|---|---|
| ←/→, Home/End (↑/↓) | move the caret; with Shift, extend the selection |
| Ctrl+←/→ (Alt on macOS) | jump by word; Ctrl+Backspace/Delete deletes a word |
| Ctrl+A / C / X / V | select all, copy, cut, paste (Cmd on macOS) |
| Ctrl+Z, Ctrl+Y or Ctrl+Shift+Z | undo, redo (typing is grouped into one step) |
| Enter | `onSubmit` |
| Escape | drop focus; the screen stays open |
| Tab / Shift+Tab | next / previous focusable component |
| double / triple click, drag | select a word / everything / a range |

Pasted text is single-line: newlines and tabs become spaces, and control characters and broken
surrogate pairs are removed. The editing model, `dev.nativeui.text.TextEditor`, has no
Minecraft dependencies, so it can be unit-tested or used under a different front end.

Custom focusable components override `isFocusable()` and react in `onFocusChanged(boolean)`.
While a component has focus, the screen sends it keys and typed characters first.

### Dropdown select

```java
enum Quality { LOW, MEDIUM, HIGH, ULTRA }

Dropdown<Quality> quality = Dropdown.of(Quality.values())
    .labels(q -> q.name().charAt(0) + q.name().substring(1).toLowerCase())
    .disabledWhen(q -> q == Quality.ULTRA && !gpuIsFast)   // greyed out, cannot be chosen
    .select(Quality.HIGH)                                  // does not fire onSelect
    .label("Quality")                                      // optional caption above the value
    .maxVisible(6)                                         // rows before the list scrolls
    .onSelect(q -> apply(q));

Dropdown<String> font = Dropdown.of(List.of("Inter", "Fira Code")).placeholder("Pick a font");
font.selected();      // null until something is chosen
font.options(more);   // replace the options; the selection is kept if still present
```

| Key | Closed | Open |
|---|---|---|
| Enter, Space, ↑, ↓ | open | ↑/↓ move; Enter/Space choose |
| Home / End, Page Up / Down | | first / last, one page |
| letters | select the matching option | jump to the matching option |
| Escape | drop focus | close (focus stays) |
| Tab | next component | close, then next component |

Typing letters in quick succession searches by prefix ("bl" finds "Blueberry"), and repeating one
letter cycles through the options that start with it. Clicking outside the open list closes it
and does not reach whatever is under the mouse. The keyboard model, `dev.nativeui.text.OptionNavigator`,
has no Minecraft dependencies.

### Context menu

```java
panel.contextMenu(() -> ContextMenu.create()           // built fresh each time it opens
    .header("Layer")
    .item("Copy", "Ctrl+C", this::copy)                // label, shortcut hint, action
    .add(ContextMenu.Item.of("Paste").shortcut("Ctrl+V").onClick(this::paste).enabled(canPaste))
    .separator()
    .check("Snap to grid", snap, on -> snap = on)
    .submenu("Arrange", m -> m
        .item("Bring to front", this::front)
        .item("Send to back", this::back))
    .separator()
    .danger("Delete", this::delete));                  // drawn in red

ContextMenu.create().item("Hi", () -> {}).show(component, mouseX, mouseY);  // open it yourself
```

A right-click goes to the innermost component under the mouse that has a menu, after that
component's own `mouseClicked` has declined it. The Menu key and Shift+F10 open the menu of
the focused component (or its nearest ancestor that has one) below the component. A menu
opened from the keyboard highlights its first item.

| Key | Effect |
|---|---|
| ↑ / ↓, Home / End, Page Up / Down | move between enabled items |
| Enter, Space | run the item, toggle a check, or open a submenu |
| → | open the submenu |
| ← / Escape | close this level (back to the parent menu) |
| Tab | close every level |
| letters | jump to the item that starts with them |

Clicking outside closes the whole menu chain. A left click outside is consumed, so it does not
press whatever is underneath. A right click elsewhere is passed through and opens that spot's menu.

### Popups

A `Popup` draws above every component of its tree, in its own GUI stratum, and gets mouse
and keyboard input before them. Show one from any component with `root().showPopup(popup)`. It stays until
`isFinished()` returns true, so it can animate out. `clickedOutside` decides whether a click
elsewhere is swallowed. While the mouse is over a popup, components under it do not show hover.

### Drawing directly

```java
UIRenderer r = UIRenderer.of(guiGraphics);
r.glass(x, y, 160, 90, GlassStyle.FROSTED);
r.roundedRect(x, y, 80, 20, Radii.top(6), 0xFF7C9CFF, 0xFFA78BFA); // vertical OKLab gradient
r.shadow(x, y, 80, 20, Radii.all(6), Shadow.glow(0x807C9CFF, 10), true);
r.arc(cx, cy, 12, 3, 0, 270, Colors.CYAN);                          // 0° = 12 o'clock, clockwise
r.stroke(new float[]{x, y, x + 4, y + 4, x + 8, y}, 1.5f, Colors.TEXT); // polyline, round joins
TextRenderer.ellipsize("A long title", 60, style);                   // "A long ti…"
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

**Cubic-bezier tweens.** Use any CSS-style curve, or one of the presets on `CubicBezier`
(`EASE`, `STANDARD`, `EMPHASIZED_DECELERATE`, `OVERSHOOT`, `ANTICIPATE` and more):

```java
AnimatedFloat pop = AnimatedFloat.tween(0, 400, CubicBezier.of(.34f, 1.56f, .64f, 1f)).to(1);
float y = CubicBezier.EASE_OUT.apply(t);
```

**Gravity.** The value falls onto its target and bounces. The presets cover a drop of about 1
unit, so use `scaled(pixels)` for pixel distances. An `impulse` away from the target throws the
value up first.

```java
AnimatedFloat drop = AnimatedFloat.gravity(-40, GravityConfig.BALL.scaled(40)).to(0);
drop.impulse(-120);                                             // toss it up, then it falls back
```

**Fling (inertia).** The value coasts from a release velocity (units per second) and slows
down exponentially. With bounds it overshoots and springs back (rubber banding). `target()`
tells you in advance where it will stop. Calling `to(...)` during a fling springs to the new
target and keeps the momentum.

```java
AnimatedFloat scroll = AnimatedFloat.decay(0);
scroll.fling(dragVelocity, DecayConfig.NORMAL.withBounds(-maxScroll, 0).forPixels());
float restsAt = scroll.target();
```

**Keyframes.** Interpolate through any number of values. Pick the curve: `smooth()` uses
Catmull-Rom, `monotone()` is smooth with no overshoot between keys, and there are also
`linear()` and `step()`. Each key can also carry a cubic-bezier ease to the next key.

```java
Keyframes pulse = Keyframes.monotone()
    .at(0, 0).at(200, 1, CubicBezier.EASE_OUT).at(600, 0.4f).at(1000, 1);
float v = pulse.sample(350);                      // evaluate at a time

Keyframes.Player p = pulse.play().delay(100).loop().yoyo(true).speed(1.5f);
float now = p.get();                              // runs on the animation clock
```

**Motion paths.** Move a point along a curve at constant speed. `through` uses a centripetal
Catmull-Rom spline (no loops or cusps), `loopThrough` closes it, `bezier` takes a chain of cubic
segments (`p0, c1, c2, p1, c1, c2, p2, …`) and `lines` gives straight segments.

```java
MotionPath path = MotionPath.through(10, 80, 60, 20, 120, 70, 180, 30);
float[] p = path.at(progress);                    // {x, y, heading in degrees}
r.stroke(path.polyline(), 1.5f, Colors.TEXT);     // draw the whole curve...
r.stroke(path.polyline(0, progress), 2f, accent); // ...or just the travelled part
```

The showcase's *Motion lab* card plots each of these live. Click it to cycle through them.

## Example mod: NativeUI Dashboard

`dashboard/` holds a small, complete client-side mod built on NativeUI. It has its own mod id
(`nativeui-dashboard`) and its own jar, and it uses only NativeUI's public API, as a third-party
mod would. Press **J** in a world, or run `/dashboard`, to open it.

- **Vitals.** Health (with absorption), food, armor and experience as gradient meters. The meters
  spring to new values and leave a fading "damage trail" when a value drops.
- **World.** Position, biome, in-game day and clock, weather and light level, all updated live.
- **Compass.** The dial turns as you look around, and your waypoints sit on its rim (hover one
  for its name and distance). Click it to switch between heading-up and north-up.
- **Performance.** A live FPS graph covering the last 30 seconds (hover it to read any sample),
  plus memory, ping and the number of loaded entities.
- **Waypoints.** Waypoints are saved per world (per save folder, or per server address). Each
  row shows the distance and an arrow that points to the waypoint as you turn. Click a row to
  make it the HUD target. Right-click it to copy its coordinates, rename it, move it to where you
  stand, change its colour or delete it. The list sorts by nearest, name or newest, and supports
  the keyboard (↑/↓, Enter, Delete, Menu key). Waypoints in other dimensions are listed
  with the dimension's name.
- **HUD card.** A glass card shows FPS, ping, position, heading, biome and the clock while you
  play, plus an arrow and the distance to the target waypoint. Pin it to any of six positions,
  or turn it off, from the dashboard header or its right-click menu. There is also an unbound
  "Toggle dashboard HUD" key in *Controls*.

Settings and waypoints are stored in `config/nativeui-dashboard.json`. Everything runs on the
client, so it works on any server.

```bash
./gradlew runDashboard          # dev client with NativeUI and the dashboard
./gradlew remapDashboardJar     # build/libs/nativeui-dashboard-1.0.0.jar
```

To play with it, put both `nativeui-1.0.0.jar` and `nativeui-dashboard-1.0.0.jar` in your
`mods` folder, along with Fabric API.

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
./gradlew build                 # compiles C++ for this machine, runs tests, builds both jars
./gradlew runClient             # dev client
./gradlew runClient -PnativeuiShowcase   # opens the showcase on start
./gradlew build -PskipNativeBuild        # no C++ toolchain: Java fallback only
./gradlew runDashboard                   # dev client with the dashboard example mod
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
| `-Dnativeui.backdropBlur=false` | turn backdrop blur off |
| `-Dnativeui.debug.showcase=true` | open the showcase on the title screen |
| `-Dnativeui.debug.perf=true` | log frame time, shapes, GUI elements, vertices, glyphs and tessellation work every 2 s |

`./gradlew test -Dnativeui.forceJava=true` runs the test suite against the Java backend (the
native-vs-Java parity tests are skipped). `./gradlew test -Dnativeui.networkTests=true` also runs the tests that download real fonts from
Fontsource and Google Fonts.

## Project layout

```
native/                     C++ core + CMake
  include/nativeui/core.hpp   shared API and data layouts
  src/*.cpp                   easing, animation physics, splines and motion paths, colour, geometry,
                              layout, fonts, blur, JNI bridge
  third_party/stb/            stb_truetype (public domain / MIT)
src/main/java/dev/nativeui/ platform-independent library (no Minecraft classes)
  nativebridge/               JNI declarations, library loader
  math/                       NativeMath facade, native + Java backends, QuadBuffer
  anim/                       AnimationEngine, AnimatedFloat, AnimatedColor, Easing, SpringConfig,
                              CubicBezier, GravityConfig, DecayConfig, Keyframes, MotionPath
  layout/                     FlexSolver and layout enums
  text/                       FontFace (native fonts), FontDownloader, FontRequest, FontProvider,
                              TextEditor (text-field editing model), OptionNavigator (list keyboard model)
src/client/java/dev/nativeui/client/
  render/                     UIRenderer, GlassStyle, BackdropBlur, Shadow, Radii, Colors
  text/                       Fonts, UIFont, TextStyle, TextRenderer, GlyphAtlas
  ui/                         components
  screen/                     NativeUIScreen
  overlay/                    OverlayManager, Notification, HudPanel
  demo/                       showcase screen and HUD
src/main/resources/assets/nativeui/fonts/   Inter 400/600/700 (SIL Open Font License, OFL.txt)
dashboard/                  example mod (nativeui-dashboard): DashboardScreen, DashboardHud,
                            waypoint storage and its widgets (Meter, Sparkline, Compass, WaypointList)
src/test/java/              backend parity, animation, physics/spline, font, downloader, text-editor and
                            option-navigator tests
```
