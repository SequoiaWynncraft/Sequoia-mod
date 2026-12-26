# Settings and themes

Press `O` and open **Settings**, or select **Settings** in the sidebar.
Click category headings to expand them.
Start typing anywhere in Settings to search. Words can come in any order, small typos are fine, and everyday words such as `photo`, `gchat` or `nametag` find the right control.
The best match comes first, with the matching words highlighted. A control that is off because of another setting shows that setting above it.
Dependent controls stay visible but disabled while their parent setting is off.

Settings cover these features.

- Automatic backend connection and startup update checks.
- Discord chat, image previews, world-name links, and raid announcements.
- World map node sources and tracked-event notifications.
- Sequoia rank badges on member nametags, off by default.
- Global UI size, theme selection and **Animate menus**, which makes every change instant when it is off.
- War tracking, planner display, and queue controls under **Wars**.
- Where the queue timers, TNA beam countdown and Leaf pop-ups sit, under **[HUD layout](#arrange-your-hud)**.
- Queue HUD visibility, text size, maximum rows, and the only-my-queues filter.
- Optional queue-miss blame messages, off by default.

## Arrange your HUD

Open **Settings** and choose **HUD layout**. The game stays visible behind it, and every piece looks as it will when you play.

Drag a piece to move it. It snaps to the edges, the center, the hotbar and the other pieces.
Drag a corner of the queue timers or TNA beams to resize them, or turn the mouse wheel over them. Click them for their size and on/off switch, and the number of rows for the timers.

| Hold while dragging | |
| --- | --- |
| Shift | Move in a straight line |
| Ctrl | Move on a grid |
| Ctrl and Shift | Move in a straight line on the grid |
| Alt | Move without snapping. While resizing, resize from the middle |

| Key | |
| --- | --- |
| Esc | Put the piece back while dragging, otherwise close the editor |
| Arrow keys | Nudge. Add Shift for bigger steps, or Ctrl to jump to the next edge or center |
| Tab | Choose the next piece |
| Delete | Hide or show the piece |
| Shift and the mouse wheel | Change the number of queue rows |
| Ctrl+Z, Ctrl+Y | Undo and redo |

On a Mac, use Cmd for Ctrl and Option for Alt. Press **?** in the editor to see the keys. **Reset all** puts everything back.

Leaf pop-ups stack away from the nearest edge, and move out of the way of the queue timers when both share a corner.
Quest, milestone and event cards stay at the top center.

## Edit a theme

Sequoia includes Default and High Contrast themes.
Open **Theme editor** to copy a theme, edit its RGBA palette, preview changes, and save without restarting.
Personal themes are `*.theme.yml` files under `config/sequoia/themes`.
The client discovers manually added files on startup.

The [theme template](../theme-template.theme.yml) lists supported keys.
The war planner's opacity slider scales panel backgrounds, while its map imagery stays at full opacity.
Use RGBA controls to change individual colors and transparency.

For UI development, see [rendering and themes](../rendering.md).
