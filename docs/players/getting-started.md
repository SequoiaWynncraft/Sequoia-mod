# Getting started

## Install and connect

1. Find your Minecraft version in the [compatibility table](../../README.md#install).
2. Select the matching Java version in your launcher, then install Fabric Loader and Fabric API.
3. Download the Sequoia JAR from [Modrinth](https://modrinth.com/project/sequoia) or [GitHub releases](https://github.com/SequoiaWynncraft/Sequoia-mod/releases). Put it in `mods`.
4. Start the game and press `O` or run `/seq`.
5. Connect from the Connection screen. Automatic connection is enabled by default.
6. If your account is not linked, chat says so. **Link** opens your [account settings](https://seqwawa.com/account/settings), where you can link any number of Minecraft accounts. `/link` in Sequoia's Discord works too. With automatic connection on, the mod signs in within about a minute. Otherwise run `/seq connect`.
   **Dismiss** hides the notice for that Minecraft account until you run `/seq connect`.
7. Run `/seq status` to check the connection.

Wynntils is optional. It adds item-encoding-v3 previews in Discord and legacy completed-war and queue reporting.
The main UI, live war telemetry, and active-class detection work without it.

Sequoia members can use guild integrations. Allied members and other linked players with access to the Party Finder Discord channel can use party finder.
This includes Veteran, Honoured Veteran, and Community access. A non-guild session receives one notice when Sequoia-only integrations are disabled.

## Update in game

With **Check for updates on startup** on, the mod checks GitHub for a release when the game starts.

- **Small fixes** (1.30.0 to 1.30.1) download in the background and install when you close the game. Nothing pops up.
  If one fails to install, the next start asks you.
- **Bigger updates** (1.30.0 to 1.31.0) open a prompt on the title screen.
- Turn on **Ask before every update** to get the prompt for small fixes and betas too. Nothing installs until you click.

### Get beta versions

Turn on **Get beta versions** under **Updates** in the settings to get new things first, on any day of the week.
They can have bugs. The mod looks for one at once.

- Every update, bigger ones included, installs when you close the game. After a beta or a bigger update, a small message
  on the next start says so. You are only asked when one failed to install, or with **Ask before every update** on.
- Turn it off and you keep the version you have until a newer full release comes out. A beta that waits for the game to close is dropped.

### The update prompt

Run `/seq update` to open the prompt yourself. It has these buttons:

- **What's new** opens the release's full notes. When you are up to date, it shows the notes of the version you run.
- **Update** downloads and verifies the release, then installs it. Linux and macOS install immediately. Windows installs when Minecraft closes.
- **Update + Exit** requests the update and closes Minecraft after a successful install or staging for Windows.
- **Cancel** stops the download.
- **Retry** repeats a failed attempt. The prompt keeps the error visible.

The updater checks the file's size, SHA-256, mod version, and compatibility before installing it.
Turning off startup checks stops automatic network requests, and **Ask before every update** then has no effect. The next launch still checks the outcome of an earlier local install.

## Install an update manually

1. Download the matching JAR and its `.sha256` file from [GitHub releases](https://github.com/SequoiaWynncraft/Sequoia-mod/releases).
2. Replace `FILE` with the JAR name. On Linux, run `sha256sum -c FILE.sha256`. On macOS, run `shasum -a 256 -c FILE.sha256`. On Windows, compare `Get-FileHash FILE` with the checksum file.
3. Close Minecraft. Remove the old Sequoia JAR from `mods`, add the new JAR, and restart.

The previous JAR remains in `mods` with a `.previous` suffix until the updated version runs.
If an interrupted install leaves Sequoia missing, rename that backup to its original `.jar` name or install the new version manually.
Keep only one loadable Sequoia JAR in `mods`.

The game directory's `updates/sequoia-update.properties` records the last attempt.
On Windows, `updates/update-helper.log` contains the installer's output.

[Commands](commands.md) and [settings](settings.md) cover the rest of the mod.
