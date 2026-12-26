# Rendering

Keep translucent layers in submission order. A texture or clip change starts a new batch.
For stepped frames, add all rectangles to one path before filling it. Solid shapes sample the
first glyph page's white texel so they can share a batch with labels.

Queue temporary image deletion as a resource callback. Screen callbacks expire when the
screen changes, and HUD callbacks only run with no screen open.

Use the same bounds for drawing and hit testing, even when a search field shrinks.
`UiRenderMetrics.pixelRatio()` governs layout, pointer conversion and clipping.
`renderPixelRatio()` governs text rasterization.

`UiFrame` draws every corner and edge, and `UiMotion` moves them. Key motion by where the control
sits, so a control that scrolls away or closes starts fresh.

To compare frame times, run [the rig](local-bridge-rig.md) with `ui-bench` at the same
resolution and UI scale with identical fixtures. For screens that open offline,
`./gradlew runClient -Punlock_preview` saves `gallery-*.png`. Compare with `compare -metric AE`.

## Themes

Put personal `*.theme.yml` files in `config/sequoia/themes`. Bundled names are reserved.
The [template](theme-template.theme.yml) lists required and optional tokens.

Use `ThemeManager.color` and `SequoiaUiStyle`. Headings take `accent.primary_hover`, dividers
take `accent.primary_dark`, and setting titles take primary text. Preserve configured alpha.
Cluster hulls stay at 35% even when selected. War planner opacity scales the panel backgrounds
and leaves map imagery alone.

## Chat notices

Reply in the command's topic. Errors change tone within that topic. Keep the zero-advance
marks U+F8E1 through U+F8E7 in `seq:notice` so copied lines retain their topic and grouping.
Using Wynncraft's guild marker here makes Wynntils file local notices in its guild tab.
