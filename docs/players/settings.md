# Settings and themes

Press `O` and open **Settings**, or select **Settings** in the sidebar.
Click category headings to expand them.
Start typing anywhere in Settings to search. Words can come in any order, small typos are fine, and everyday words such as `photo`, `gchat` or `nametag` find the right control.
The best match comes first, with the matching words highlighted. A control that is off because of another setting shows that setting above it.
Dependent controls stay visible but disabled while their parent setting is off.

Settings cover these features.

- Automatic backend connection, startup update checks, and [beta versions](getting-started.md#get-beta-versions).
- Discord chat, image previews, world-name links, and raid announcements.
- World map node sources and tracked-event notifications.
- Sequoia rank badges on member nametags, off by default.
- Global UI size, theme selection and **Animate menus**, which makes every change instant when it is off.
- War tracking, planner display, and queue controls under **Wars**.
- Where the queue timers, TNA beam countdown, Leaf pop-ups and event counter sit, under **[HUD layout](#arrange-your-hud)**.
- Queue HUD visibility, size, maximum rows, and the only-my-queues filter.
- **Show an event counter** under **Events**, off by default. See [Event counter](#event-counter).
- Optional queue-miss blame messages, off by default.

## Event counter

Turn on **Show an event counter** under **Events** to keep a small box on screen while a guild event is live.
It shows the event's icon and your count towards your next milestone, such as `122 / 300`, the same numbers as the card after a raid.
Once you have reached every milestone it shows your count alone. Without a count of your own, it shows the guild's count towards its goal.

Each live event gets a row, three at most. The box is gone when no event is live, and while you hide the HUD with F1.
It starts at the top right. Move it, resize it or hide it in the [HUD layout](#arrange-your-hud).

## Arrange your HUD

Open **Settings** and choose **HUD layout**, or type `/seq hud`. The game stays visible behind it, and every piece looks as it will when you play.

Drag a piece to move it. It snaps to the edges, the center, the hotbar and the other pieces.
Drag a corner to resize a piece, or turn the mouse wheel over it.

### Type exact numbers

Click a piece to see its numbers. Click a number to type a new one, or turn the mouse wheel over it.

- **X** and **Y** say where the piece sits. 0 is the left or top edge, 50 the middle and 100 the right or bottom edge. They mean the same on every screen size.
- The small map beside them puts the piece in a corner, against an edge or in the middle.
- **Size** is a percentage. 100% is the usual size of every piece.
- **All sizes** in the bar gives everything the same size.

While typing, Enter confirms, Tab goes to the next number, the up and down arrows change it, and Esc cancels.

### Share your layout

Choose **Share** in the bar, then **Copy code** or **Put in guild chat**. You press Enter to send it.
In chat, the code shows up as **[HUD layout]** for everyone with Sequoia 1.29.0 or newer. Clicking it tries the layout on, and nothing changes unless you choose **Use this one**.
Got a code from Discord? Copy it, then choose **Try it**, or type `/seq hud` followed by the code.

A code holds the position, size, rows and on/off switch of each piece, and nothing else.
The event counter is only part of your code while you have it on. A code without it leaves the other player's event counter as it is.

### Keys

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
| Ctrl+C, Ctrl+V | Copy your layout, or try a copied one |

On a Mac, use Cmd for Ctrl and Option for Alt. Press **?** in the editor to see the keys. **Reset all** puts everything back.

Leaf pop-ups stack away from the nearest edge, and move out of the way of the queue timers and the event counter when they share a corner.
Quest, milestone and event cards stay at the top center.

### Where it is saved

Your settings and HUD layout are in `config/sequoia.json` in your game folder. The mod saves them for you.

## Edit a theme

Sequoia includes Default and High Contrast themes.
Open **Theme editor** to copy a theme, edit its RGBA palette, preview changes, and save without restarting.
Personal themes are `*.theme.yml` files under `config/sequoia/themes`.
The client discovers manually added files on startup.

The [theme template](../theme-template.theme.yml) lists supported keys.
The war planner's opacity slider scales panel backgrounds, while its map imagery stays at full opacity.
Use RGBA controls to change individual colors and transparency.

For UI development, see [rendering and themes](../rendering.md).
