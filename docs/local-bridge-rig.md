# Local rig

A dev client can play a scripted run of a mod screen, event fixture or chat frame, capture
screenshots and clips, and quit, without a Microsoft account or Wynncraft. The backend half is
gone with the old server; the scripts that remain need no backend.

The local rig opens the world `sequoia-bridge-rig`, creating it the first time. Scripts and
fixtures live in `scripts/`: `bridge-rig-events.txt`, `bridge-rig-event-clips.txt`,
`bridge-rig-event-counter.txt`, `bridge-rig-hud-motion.txt`, `bridge-rig-preview-card.txt`,
`bridge-rig-settings-search.txt`, `bridge-rig-ui.txt` and `bridge-rig-ui-motion.txt`. Guild event answers come from
`scripts/events-rig/`.

## Run one

```sh
scripts/rig-run.sh scripts/bridge-rig-events.txt origin/main HEAD
```

Pass one ref to run this tree, or two to get a side-by-side comparison. Output goes to
`~/.cache/sequoia-rig/out/<time>` unless `--out DIR` names an empty directory.

For a single launch:

```sh
mise x -- ./gradlew runClient --no-daemon -Pbackend_environment=local \
    -Pbridge_rig_script=scripts/bridge-rig-events.txt --args="--width 1280 --height 720"
```

## Steps

One step per line; blank lines and `#` comments are skipped.

| Step | Does |
| --- | --- |
| `/command args` | Runs a command as if typed |
| `wait-connected SECONDS` | Waits until the mod is signed in and connected |
| `ui NAME` | Opens and captures a mod screen. Append `-large` for 1.5× UI scale. See `scripts/bridge-rig-ui.txt` for the gallery. |
| `ui-bench NAME` | Captures the same screen, warms up for 20 nonempty UI flushes, then logs median and p95 wall time, render-thread CPU time and Java heap bytes over 60 flushes. Search `latest.log` for `UI flush`. |
| `ui-motion NAME` | Records hover, press, unfold, toggle, scroll, page switch, dropdown and dialog as `NAME.mp4`. See `scripts/bridge-rig-ui-motion.txt`. |
| `hud-motion NAME [share\|counter]` | Plays the HUD editor with a visible cursor: open, drag, snap, resize, drop and undo, recorded as `NAME.mp4`. `share` clicks a layout in chat instead, tries it on, then types numbers. `counter` drags the event counter and sizes it with the wheel. See `scripts/bridge-rig-hud-motion.txt` and `scripts/bridge-rig-event-counter.txt`. |
| `hide-hud on\|off` | Hides or shows the game HUD, like F1. |
| `search-settings NAME TEXT` | Searches Settings for TEXT and saves `NAME.png`. See `scripts/bridge-rig-settings-search.txt`. |
| `sleep TICKS` | Waits, at 20 ticks a second |
| `shot NAME` | Opens chat and saves `run/screenshots/NAME.png` |
| `hover-text NAME TEXT` | Saves `NAME.png` while hovering a chat tooltip containing TEXT. |
| `preview NAME` | Hovers over the newest visible preview link, then clicks it. Saves `NAME-hover.png` and `NAME-open.png`. This contacts the media host. |
| `hover-link`, `click-link`, `close-screen` | Opens chat and hovers the newest visible preview link, clicks the hovered link, and closes the open screen. Nothing closes in between, so `hud` and `record` can follow each one. |
| `scroll X Y STEPS` | Turns the mouse wheel over the open screen at X, Y in GUI units, such as `scroll 200 100 5` |
| `set KEY VALUE` | Sets a Sequoia setting by its config key, such as `set chat.show_discord_ranks false`; fails on an unknown key or a value the setting refuses |
| `option NAME VALUE` | Sets `guiScale`, `chatScale`, `chatWidth`, `chatLineSpacing` or `chatOpacity` live |
| `clear-chat` | Clears the chat box; sent-message history stays |
| `guild-wrap AUTHOR TEXT` | Injects a guild packet with a Wynncraft bar after each `\n` in TEXT. |
| `bridge-frame JSON` | Replays a Discord chat frame through the client, including optional fields from a newer backend. |
| `events FILE` | Serves FILE, a path beside the script, as the site's answer to `GET /api/events/active` from a server inside the client, and waits until the mod has read it. `@now+PT23H@` and `@now-P2D@` in the file become times that far from now. See `scripts/bridge-rig-events.txt`. |
| `raid-finish RAID` | Injects Wynncraft's guild line that the player finished RAID, such as `raid-finish Orphion's Nexus of Light` |
| `leaf-event TYPE JSON` | Shows the popup the mod would show for that Leaf event, such as `leaf-event leaf_earned {"source":"raid","leaf":330,"detail":"The Canyon Colossus"}` |
| `hud NAME` | Saves `NAME.png` of the game as it is, with chat closed, to catch a popup at a moment set by the `sleep` before it |
| `hold` | Stops the popups' clock until the next `record`, so a clip starts on a popup's first frame however long the step that raises it takes |
| `record NAME TICKS [STILL@TICK ...]` | Saves the game as it is for TICKS ticks; `rig-run.sh` stitches the frames into `NAME.mp4` (needs `ffmpeg`, else the frames are kept). It takes 60 frames a second, every drawn frame with the popups' clock stepped by 1/60 s, so the clip is smooth whatever the machine manages; a revision whose popups do not read that clock gets 20 frames a second, one a tick. Each `STILL@TICK` also saves that moment as `STILL.png` |
| `pointer X Y` | Holds the pointer at X, Y in UI units for the next `ui` shot; `pointer off` lets go |
| `look YAW PITCH` | Turns the player's view, such as `look 0 -70` to face the sky for a bright backdrop |
| `party-invite ID` | Shows the party finder's invite to listing ID, with its join and deny pills, as if the backend had sent one |
| `reload` | Reloads the resource packs, as F3+T does, and waits until the reload ends |
| `quit` | Stops the game |

A step that fails or times out logs `[Bridge rig] FAILED` and stops the game.

## Wynncraft's resource pack

Without Wynncraft's resource pack, its marker, badge and pill glyphs draw as boxes. To see them
as players do, copy the pack from a client that has joined Wynncraft (`.minecraft/downloads/<uuid>/<sha1>`)
to `~/.cache/sequoia-bridge-rig/wynncraft.zip`, or point `SEQUOIA_WYNN_PACK` at it. The pack is
Wynncraft's: never commit or upload it.

## scripts/rig-run.sh

```sh
scripts/rig-run.sh [--res WxH] [--out DIR] [--base-port N] [--overlay DIR] SCRIPT [REF...]
```

It plays SCRIPT once per REF and collects the shots. Two refs give a before and after:

```sh
scripts/rig-run.sh scripts/bridge-rig-events.txt origin/main HEAD
```

- With no REF it runs this tree. Each REF runs from a detached worktree under
  `~/.cache/sequoia-rig/wt/<sha12>`, made once and reused. It runs this tree's `RigScript.java`,
  `RigSteps.java` and `RigEvents.java`, so a script means the same on every ref.
- `--overlay DIR` copies every file under DIR into each launch's run folder and puts the folder back
  afterwards: `mods/` jars such as WynnExtras, `wynntils/config/default.conf.json` for Wynntils'
  chat tabs, `config/wynnextras/wynnextras.json` for its duplicate stacking.
- One run at a time uses a checkout: a second run on the same ref waits. `--out` must be a new or
  empty directory.
- Each launch reuses the local WebAssembly guest if the build inputs match. Otherwise the checkout
  fetches its own decoder with `mise run native:fetch`.
- Each launch plays as a player sees the game: Wynncraft's pack from `SEQUOIA_WYNN_PACK`, else
  `~/.cache/sequoia-bridge-rig/wynncraft.zip` (without one it warns loudly that glyphs draw as
  boxes), and `scripts/bridge-rig-rank-profiles.json` as the rank roster. Afterwards it puts back
  `run/options.txt`, `run/config/sequoia.json` and the roster as they were.
- Each launch gets its own headless sway at `--res` (default 1280x720), runs under
  `systemd-run --user --scope` capped at 5 GB of memory and 2 GB of swap, and stops after 15
  minutes. Before it starts, it takes one of `$SEQUOIA_HEAVY_SLOTS` (default 2) machine-wide
  slots, `$XDG_RUNTIME_DIR/sequoia-heavy/slot-K.lock`, and waits until 6 GiB of memory
  (`$SEQUOIA_RIG_MIN_FREE_GIB`) is available.
- It stops only the processes it started, by process group, never by name.
- Shots go to `OUT/<sha12>/` (`OUT/tree/` for this tree), with each launch's `latest.log` and
  `gradle.log`; OUT defaults to `~/.cache/sequoia-rig/out/<time>`. With two or more refs,
  `OUT/side/NAME.png` puts each shot's refs side by side, left to right in REF order, and
  `OUT/contact.png` sheets them all at full size; with one, `OUT/contact.png` sheets its shots.
  It prints the total wall time, and exits non-zero when a launch failed.

## Local build boundaries

`-Pbackend_environment=local` changes only the dev client, and only for `runClient`:

- `BuildConfig.LOCAL_BACKEND` is true. Behind it, and in no other build:
  - `WynncraftServerPolicy` treats a singleplayer world as the main Wynncraft server.
  - `WynntilsGuildRankAccess` reports the player as in Sequoia.
  - `SeqClient` starts `com.seqwawa.seq.dev.LocalBridgeRig`, which adds `/seqrig` and the
    scripted runner.
- Guild events are read from the local fixture host after a script's `events` step sets the
  `seq.events.url` property. Only a local build reads it.

In every other build, `BuildConfig.LOCAL_BACKEND` is the constant `false`. javac compiles out each
branch behind it, and every JAR leaves out `com/seqwawa/seq/dev/`. `LocalBridgeRigReleaseTest`
fails if any class outside `com/seqwawa/seq/dev/` refers to it in a build that can ship. Every
archive task fails while `backend_environment=local`, so a local build cannot be packaged.
