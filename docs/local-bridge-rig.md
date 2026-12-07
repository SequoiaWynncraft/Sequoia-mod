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
   mise x -- ./gradlew runClient --no-daemon -Pbackend_environment=local -Pallow_partial_native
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
   /seqrig guildnick Kablob Blobby a line from a nickname
   ```

   ```sh
   curl -s 'http://127.0.0.1:18444/webhooks?hook=bridge'
   ```

   The speaker must be in the rig's guild roster: `SeqRig`, `Kablob` or `RigObserver`.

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
- `BuildConfig.LOCAL_BACKEND` is true. Behind it, and in no other build:
  - `WynncraftServerPolicy` treats a singleplayer world as the main Wynncraft server.
  - `WynntilsGuildRankAccess` reports the player as in Sequoia.
  - `SeqClient` starts `com.seqwawa.seq.dev.LocalBridgeRig`, which adds `/seqrig`.

`/seqrig guild` builds the line in Wynncraft's shape: aqua, opening with the guild badge glyphs
that Wynntils matches, with the speaker's account in the name's insertion and a nickname in
italics with Wynncraft's "real name" hover. It hands the line to the game's own system chat packet
handler, so the mod's packet hook, guild chat parsing and report to the backend all run on it.
Without Wynncraft's resource pack, the badge and Discord pill glyphs draw as boxes.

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
mise x -- ./gradlew runClient --no-daemon -Pbackend_environment=local -Pallow_partial_native \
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
| `sleep TICKS` | Waits, at 20 ticks a second |
| `shot NAME` | Opens chat and saves `run/screenshots/NAME.png` |
| `quit` | Stops the game |

A step that times out logs `[Bridge rig] FAILED` and stops the game.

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
