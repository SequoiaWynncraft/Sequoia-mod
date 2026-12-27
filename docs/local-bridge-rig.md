# Local chat bridge rig

A dev client can sign in to the real Sequoia backend running on your machine, with Discord,
Mojang and Wynncraft faked at the backend's seams, to test the Discord chat bridge in both
directions without a Microsoft account, Wynncraft or production. The backend half is
`./gradlew bridgeRig` in sequoia-backend; its `docs/chat-bridge-local-rig.md` describes it.

## Run it

1. Start the backend rig in sequoia-backend and wait for `Sequoia bridge rig is running`:

   ```sh
   mise x -- ./gradlew --no-daemon bridgeRig
   ```

2. Start the dev client here:

   ```sh
   mise x -- ./gradlew runClient --no-daemon -Pbackend_environment=local
   ```

   The player is `SeqRig`, offline. Open or create a singleplayer world. The mod connects by itself
   when auto-connect is on; otherwise run `/seq connect`.

3. Discord to game: send messages from the backend rig. They show in chat as bridged Discord lines.

   ```sh
   curl -s -X POST http://127.0.0.1:18444/discord/sample
   ```

4. Game to Discord: hand the client a Wynncraft guild chat line, then read the webhook body the
   backend would have posted to Discord:

   ```text
   /seqrig guild Kablob gg :steamhappy:
   /seqrig guildmore Kablob a later line of the same run
   /seqrig guildnick Kablob Blobby a line from a nickname
   /seqrig guildjoin Newcomer
   ```

   ```sh
   curl -s 'http://127.0.0.1:18444/webhooks?hook=bridge'
   ```

   The speaker must be in the rig's guild roster: `SeqRig`, `Kablob` or `RigObserver`, or have joined
   with `guildjoin` in the last ten minutes. `scripts/bridge-rig-guild-join.txt` plays a join and the
   new member's first line.

## What a local build changes

`-Pbackend_environment=local` changes only the dev client, and only for `runClient`:

- `BuildConfig` points at `https://localhost:18443/api` and `wss://localhost:18443/ws`. Leaf goes
  to the same host, which answers 404, so nothing reaches leaf.seqwawa.com. Sign-in is unchanged:
  it is HTTPS, and the session proof binds to the `https://localhost:18443` origin.
- The client JVM trusts the rig's certificate through
  `~/.cache/sequoia-bridge-rig/tls/client-truststore.p12`, which the backend rig writes. It holds
  the JDK's trust anchors plus that certificate.
- authlib's `minecraft.api.*.host` properties point at the rig's fake Mojang session server, so
  the offline player can join the session proof, and DevAuth stays off.
- Guild events are read from the same host too, which answers 404, until a script's `events` step
  points the mod at its fixture through the `seq.events.url` property. Only a local build reads it.
  The mod reads events without a token while it is not signed in, so that script needs no backend rig.
- `BuildConfig.LOCAL_BACKEND` is true. Behind it, and in no other build:
  - `WynncraftServerPolicy` treats a singleplayer world as the main Wynncraft server.
  - `WynntilsGuildRankAccess` reports the player as in Sequoia.
  - `SeqClient` starts `com.seqwawa.seq.dev.LocalBridgeRig`, which adds `/seqrig`.

`/seqrig guild` builds the line in Wynncraft's shape: aqua, opening with Wynncraft's guild crest
and arrow in its `chat/prefix` font (`/seqrig guildmore` uses the bar Wynncraft draws on later
lines of a run), then a two-layer `captain` badge in its `banner/pill` font, then the speaker's
account in the name's insertion, or a nickname in italics with Wynncraft's "real name" hover. The
mod captures the arrow and the bar from these lines, as it does on Wynncraft. The line goes to the
game's own system chat packet handler, so the mod's packet hook, guild chat parsing and report to
the backend all run on it.

## See chat as players do

Without Wynncraft's resource pack, Wynncraft's marker, badge and pill glyphs, and the Sequoia pill
built from them, draw as boxes. To see them as players do:

- Copy the pack from a client that has joined Wynncraft (`.minecraft/downloads/<uuid>/<sha1>`; its
  URL is in `downloads/log.json`) to `run/resourcepacks/wynncraft.zip`, and put
  `resourcePacks:["vanilla","fabric","file/wynncraft.zip"]` in `run/options.txt`. Wynncraft's CDN
  refuses direct downloads. The pack is Wynncraft's: never commit or upload it.
- For Discord rank pills and colours, copy `scripts/bridge-rig-rank-profiles.json` to
  `run/config/sequoia/cache/rank-profiles.json` before starting the client. It gives the rig's
  people five of Sequoia's ranks, one of them a wide gradient. The rig has no rank-profile endpoint, so the mod keeps this
  cached roster.
- Rank pills in guild chat, relayed or not, also need the speaker in Sequoia's guild on Wynncraft's
  API, which the rig does not fake. `Kablob` is; `SeqRig` and `RigObserver` are not, so the lines
  `SeqRig` relays from the queue show no pill. That is the membership check working, not a bug.

## Why it cannot ship

- Every archive task (`jar`, `remapJar`, `sourcesJar` and the rest) fails in a local build:
  `backend_environment=local is for runClient only; a local build cannot be packaged.`
- In every other build, `BuildConfig.LOCAL_BACKEND` is the constant `false`. javac compiles out
  each branch behind it, and every JAR leaves out `com/seqwawa/seq/dev/`.
- `LocalBridgeRigReleaseTest` fails if any class outside `com/seqwawa/seq/dev/` refers to it in
  a build that can ship.

## Unattended runs

`-Pbridge_rig_script=FILE` plays a script of steps once the client starts. The script opens the
world `sequoia-bridge-rig`, creating it the first time. `scripts/bridge-rig-proof.txt` is the
rig's proof: it connects, waits for the Discord messages, screenshots chat, sends two guild chat
lines, screenshots again and quits.

```sh
mise x -- ./gradlew runClient --no-daemon -Pbackend_environment=local \
    -Pbridge_rig_script=scripts/bridge-rig-proof.txt --args="--width 1280 --height 720"
# in another shell, once the player is connected:
until curl -sf -o /dev/null http://127.0.0.1:18444/connected/SeqRig; do sleep 1; done
curl -s -X POST http://127.0.0.1:18444/discord/sample
```

One step per line; blank lines and `#` comments are skipped:

| Step | Does |
| --- | --- |
| `/command args` | Runs a command as if typed |
| `wait-connected SECONDS` | Waits until the mod is signed in and connected |
| `ui NAME` | Opens and captures a mod screen. Append `-large` for 1.5× UI scale. See `scripts/bridge-rig-ui.txt` for the gallery. |
| `ui-bench NAME` | Captures the same screen, warms up for 20 nonempty UI flushes, then logs median and p95 wall time, render-thread CPU time and Java heap bytes over 60 flushes. Search `latest.log` for `UI flush`. Both revisions must have the flush hooks. |
| `ui-motion NAME` | Records hover, press, unfold, toggle, scroll, page switch, dropdown and dialog as `NAME.mp4`. See `scripts/bridge-rig-ui-motion.txt`. |
| `hud-motion NAME [share\|counter]` | Plays the HUD editor with a visible cursor: open, drag, snap, resize, drop and undo, recorded as `NAME.mp4`. `share` clicks a layout in chat instead, tries it on, then types numbers. `counter` drags the event counter and sizes it with the wheel. See `scripts/bridge-rig-hud-motion.txt` and `scripts/bridge-rig-event-counter.txt`. |
| `hide-hud on\|off` | Hides or shows the game HUD, like F1. |
| `search-settings NAME TEXT` | Searches Settings for TEXT and saves `NAME.png`. See `scripts/bridge-rig-settings-search.txt`. |
| `sleep TICKS` | Waits, at 20 ticks a second |
| `shot NAME` | Opens chat and saves `run/screenshots/NAME.png` |
| `hover-text NAME TEXT` | Saves `NAME.png` while hovering a chat tooltip containing TEXT. |
| `preview NAME` | Hovers over the newest visible preview link, then clicks it. Saves `NAME-hover.png` and `NAME-open.png`. This contacts the media host. See `scripts/bridge-rig-previews.txt`. |
| `hover-link`, `click-link`, `close-screen` | Opens chat and hovers the newest visible preview link, clicks the hovered link, and closes the open screen. Nothing closes in between, so `hud` and `record` can follow each one. |
| `scroll X Y STEPS` | Turns the mouse wheel over the open screen at X, Y in GUI units, such as `scroll 200 100 5` |
| `set KEY VALUE` | Sets a Sequoia setting by its config key, such as `set chat.show_discord_ranks false`; fails on an unknown key or a value the setting refuses |
| `option NAME VALUE` | Sets `guiScale`, `chatScale`, `chatWidth`, `chatLineSpacing` or `chatOpacity` live |
| `clear-chat` | Clears the chat box; sent-message history stays |
| `guild-wrap AUTHOR TEXT` | Injects a guild packet with a Wynncraft bar after each `\n` in TEXT. |
| `bridge-frame JSON` | Replays a Discord chat frame through the client, including optional fields from a newer backend. |
| `discord AUTHOR TEXT` | The backend rig posts TEXT from Discord as AUTHOR (`POST /discord/messages`); `\n` in TEXT is a newline |
| `post PATH` | An empty POST to the backend rig's control port, such as `post /discord/sample`. `post /war/queue?territory=Detlas&seconds=300` has another player queue a territory |
| `events FILE` | Serves FILE, a path beside the script, as the site's answer to `GET /api/events/active` from a server inside the client, and waits until the mod has read it. `@now+PT23H@` and `@now-P2D@` in the file become times that far from now. A revision without guild events skips the wait. See `scripts/bridge-rig-events.txt`. |
| `raid-finish RAID` | Injects Wynncraft's guild line that the player finished RAID, such as `raid-finish Orphion's Nexus of Light` |
| `leaf-event TYPE JSON` | Shows the popup the mod would show for that Leaf event, such as `leaf-event leaf_earned {"source":"raid","leaf":330,"detail":"The Canyon Colossus"}` |
| `hud NAME` | Saves `NAME.png` of the game as it is, with chat closed, to catch a popup at a moment set by the `sleep` before it |
| `hold` | Stops the popups' clock until the next `record`, so a clip starts on a popup's first frame however long the step that raises it takes |
| `record NAME TICKS [STILL@TICK ...]` | Saves the game as it is for TICKS ticks; `rig-run.sh` stitches the frames into `NAME.mp4` (needs `ffmpeg`, else the frames are kept). It takes 60 frames a second, every drawn frame with the popups' clock stepped by 1/60 s, so the clip is smooth whatever the machine manages; a revision whose popups do not read that clock gets 20 frames a second, one a tick. Each `STILL@TICK` also saves that moment as `STILL.png`, such as `record plus-one 110 card-rest@60` |
| `pointer X Y` | Holds the pointer at X, Y in UI units for the next `ui` shot, such as `pointer 331 240` before `ui events-hover`; `pointer off` lets go |
| `look YAW PITCH` | Turns the player's view, such as `look 0 -70` to face the sky for a bright backdrop |
| `party-invite ID` | Shows the party finder's invite to listing ID, with its join and deny pills, as if the backend had sent one |
| `reload` | Reloads the resource packs, as F3+T does, and waits until the reload ends |
| `quit` | Stops the game |

A step that fails or times out logs `[Bridge rig] FAILED` and stops the game. `discord` and `post`
fail on an answer other than 2xx, or none within 10 seconds. They reach the control port through
`seq.bridgeRig.control`, which a local build sets to `http://127.0.0.1:` base port + 4.

## Whole matrix in one launch

A client launch costs about a minute, most of it starting the game. With `set`, `option`,
`clear-chat` and `discord`, one script covers every combination of settings and sizes in one
launch, with no driver beside it. `scripts/bridge-rig-matrix.txt` takes Discord rank pills on and
off, GUI scale 2 and 3, and chat width 0.4 and 1.0. For each combination it sets them, clears
chat, posts the rig's sample and long Discord lines that wrap, sends two guild chat lines, and
takes a shot named after the combination:

```text
set chat.show_discord_ranks false
option guiScale 3
option chatWidth 0.4
clear-chat
post /discord/sample
discord kablob a long Discord line that wraps across the chat box
/seqrig guild Kablob gg :steamhappy: from the game
sleep 100
shot ranks-off-gui3-width0.4
```

## scripts/rig-run.sh

```sh
scripts/rig-run.sh [--res WxH] [--out DIR] [--base-port N] [--backend DIR] [--overlay DIR] SCRIPT [REF...]
```

It plays SCRIPT once per REF and collects the shots. Two refs give a before and after:

```sh
scripts/rig-run.sh --backend ../sequoia-backend scripts/bridge-rig-matrix.txt origin/main HEAD
```

- With no REF it runs this tree. Each REF runs from a detached worktree under
  `~/.cache/sequoia-rig/wt/<sha12>`, made once and reused. It runs this tree's `RigScript.java`
  and `RigSteps.java`, so a script means the same on every ref; the rest of the ref, `/seqrig` and
  the guild chat line it builds included, is the ref's own.
- `--backend DIR` starts `./gradlew bridgeRig` in that sequoia-backend checkout on `--base-port`
  (default 18440), with its state in `~/.cache/sequoia-rig/rig-N`, and stops it at the end. It
  refuses a base port whose ports are taken. Without `--backend`, a rig must already run on that
  base port, with its state in `$BRIDGE_RIG_DIR` or `~/.cache/sequoia-bridge-rig`.
  A rig started by `--backend` gets the guilds' emoji lists from `$BRIDGE_RIG_EMOJIS`, else
  `$SEQUOIA_RIG_EMOJIS`, else `~/.cache/sequoia-rig/emojis.json`; without one, custom emotes show
  as `:name:` text. A rig you started yourself needs `BRIDGE_RIG_EMOJIS` set when you start it.
- `--overlay DIR` copies every file under DIR into each launch's run folder and puts the folder back
  afterwards: `mods/` jars such as WynnExtras, `wynntils/config/default.conf.json` for Wynntils'
  chat tabs, `config/wynnextras/wynnextras.json` for its duplicate stacking.
- One run at a time uses a checkout: a second run on the same ref waits. `--out` must be a new or
  empty directory.
- Each launch reuses the local WebAssembly guest if the build inputs match. Otherwise the checkout
  fetches its own decoder with `mise run native:fetch`.
- Each launch plays as a player sees the game: Wynncraft's pack from `$SEQUOIA_WYNN_PACK`, else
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

## Settings

| Property | Default | Use |
| --- | --- | --- |
| `bridge_rig_base_port` | 18440 | The backend rig's `BRIDGE_RIG_BASE_PORT`; the backend is on base+3, the fake Mojang on base+6 |
| `bridge_rig_dir` | `~/.cache/sequoia-bridge-rig` | Where the backend rig writes its trust store |
| `bridge_rig_player` | `SeqRig` | The offline player's name; the backend rig links `BRIDGE_RIG_PLAYER` |
| `bridge_rig_script` | none | A script to play, as above |

## Run it against another branch

Bring this change into the branch, for example
`git checkout feat/discord-emotes-in-chat && git merge origin/chore/local-bridge-rig`, then run
both halves as above, with the backend rig on the backend branch you want to test.
