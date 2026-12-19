# Rendering architecture

Screens and HUDs submit `UiCanvas` callbacks through `UiRenderer`. `MinecraftUiRenderer` flushes the queue at the end of the game render pass. A screen callback belongs to the screen instance that submitted it. HUD callbacks run only when no screen is open. Resource callbacks survive screen changes. A failed drawing callback resets the canvas state before the next callback.

`MeshBackend` sends one ordered triangle stream to Minecraft’s render device. `MeshCanvas` starts a batch when the texture or clip changes. Keep translucent layers in submission order. `MeshPath` builds the geometry for fills and strokes. To paint the same stepped frame with several layers, start a path once, add all its rectangles, then apply each fill.

`UiFonts` measures and draws from the same glyph runs. It packs glyphs into texture pages on first use and uploads changed regions before the render pass. Solid shapes sample a white texel on the first page so they can share a batch with labels. `MeshImage` owns the device texture and view. Register assets through `UiRenderer` and release temporary images with `deleteImage`.

Use `UiRenderMetrics.pixelRatio()` for layout, input and clipping. `renderPixelRatio()` controls text rasterization. For a repeatable comparison, use [the rig’s `ui-bench` step](local-bridge-rig.md) with the same resolution, UI scale and fixtures on both revisions.

## Screens

Sequoia screens share a few small pieces in `com.seqwawa.seq.ui`, so what a screen draws and what it answers clicks on can't drift apart:

- `UiBounds` is the one hit-test rule: a point on the edge is inside, and an empty rectangle has nothing inside.
- `UiPointer` is the pointer in UI pixels. Convert Minecraft's mouse coordinates with `UiPointer.at`, not by hand.
- `ScrollPane` keeps a scroll offset within range and places the scrollbar's thumb by one rule, for drawing and for dragging.
- `TextField` is the Party Finder style search field. `TimedBanner` shows a message for a while, on a clock handed in.
- `SequoiaPanelScreen` is the base for screens with the Sequoia sidebar. It keeps the screen Esc goes back to, the pointer for the frame, and the sidebar's drawing and clicks.

The development preview tour (`./gradlew runClient -Punlock_preview`) screenshots every screen that opens without live data, named `gallery-*.png`, the same way on every run. Compare a refactor's shots against the ones before it with `compare -metric AE`.

## Themes

UI colors are semantic tokens defined by `UiColor`. Screens request tokens through `ThemeManager.color(...)`; they should not declare screen-level color palettes. Shared surface, text, control, status, and map tokens keep layout code independent from concrete RGBA values.

The bundled values live in grouped YAML files under `assets/seq/themes`. `ThemeReader` validates names, duplicate or unknown keys, RGBA lists, component ranges, and required colors. Optional tokens use their built-in fallback when omitted. External `*.theme.yml` files are loaded from `config/sequoia/themes`, and the complete schema is documented in `docs/theme-template.theme.yml`. The in-game editor creates complete personal themes through `ThemeWriter`, using an atomic replacement where the filesystem supports it, and registers saved themes immediately. Bundled names cannot be overwritten. `ThemeManager` also starts with a complete built-in default, so a missing or malformed bundled asset cannot leave rendering without a theme.

Use `ThemeManager.color(token)` and `SequoiaUiStyle` for new UI.
Preserve the configured alpha instead of forcing colors opaque.
Headings use `accent.primary_hover`, dividers use `accent.primary_dark`, and setting titles use primary text.
Disabled, active, and hover states use their corresponding theme tokens.

Map cluster hulls use 35% alpha, including selected clusters. Other themed controls preserve their configured alpha.
The war planner's opacity setting scales panel backgrounds but does not change map imagery.
Rendering and input must use the same control bounds, including when a search field shrinks to fit.

The [theme template](theme-template.theme.yml) lists every supported token.
