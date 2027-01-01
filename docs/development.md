# Development

## Set up

[Install mise](https://mise.jdx.dev/getting-started.html) at or above the minimum in
[mise.toml](../mise.toml). Earlier versions rewrite the lock metadata.

```sh
mise trust
MISE_ENABLE_TOOLS=java,python,gh,actionlint,shellcheck,zizmor mise install --locked
gh auth status
mise run native:fetch
mise run build
mise run build -Pmc=26.4
mise run test -Pmc=26.4.1
```

In PowerShell, set `$env:MISE_ENABLE_TOOLS` before `mise install --locked`. The filter
excludes global tools. Naming `java` directly on the install command pulls in JDKs for other
platforms. After changing tool versions, run `mise lock` for all six OS and architecture pairs.

Authenticate `gh` before fetching the decoder. Fetch again when the guest changes. To use a branch
build, pass the number after `/actions/runs/` to `mise run native:fetch RUN_ID`. A
[local build](../native/README.md) needs `gpgv` and `make` on Linux or macOS.

Build with JDK 25. The default target is 1.21.11 and emits Java 21 bytecode.
`mise run dev` uses `.devauth/config.toml` on 1.21.11. Use `mise run dev -Pmc=26.4.1`
for an offline development client with Wynntils 5.

Keep features in `src/main`. [The 26.4 build](../gradle/mc26.gradle) applies
[API renames](../gradle/mc26.names) to shared Java and tests. A file under
`src/mc26/java`, `src/mc26/resources` or `src/mc26/test` replaces its counterpart
without renaming. Edit the sources, never the generated copies under `build/`.


Builds default to production. Pass `-Pbackend_environment=staging` to target staging or
[select a separate raid profile backend](raid-profiles-protocol.md#backend-selection).
The [local rig](local-bridge-rig.md) requires `runClient`.

## Diplomacy diagnostics

Filter `latest.log` for `[GuildAllianceSnapshot]`. After 500 ms of quiet, the count in
`Add Ally` (slot 0) must match the distinct guilds in slots 2–8. Empty lists never clear
alliances. Revision 0 only refreshes metadata. Reconnect after upgrading the backend.

## Test tiers

- For **Tier 0** changes to docs, CI, builds or unit-tested logic, run `./gradlew build`.
- For **Tier 1** changes in one visible area, use one [rig script](local-bridge-rig.md#scriptsrig-runsh)
  covering the affected sizes. Attach the contact sheet.
- For **Tier 2** changes to shared visuals or reported visual bugs, run
  `scripts/rig-run.sh SCRIPT origin/main HEAD` and attach the comparison.

Wynncraft glyphs need the server resource pack. Check the rig log before judging screenshots.
Pin actions by commit SHA with the release alongside it and run `mise run lint` after workflow
changes.

## Client threads and sessions

`Minecraft.execute` can re-enter its caller on the game thread or lose queued work on disconnect,
leaving a loading flag stuck. `ClientThread.execute` defers even local submissions to a client tick.
Use `ClientThread.executor()` for futures and `ClientThread.after` for delays. Enable thread
diagnostics on release builds with `-Dseq.threadChecks=true`.

Capture the originating session when starting work. A delayed `getInstance()` may return someone
else's session. Use `Session.token` or `ApiClient.forSession`. A rejection belongs to the sign-in
that supplied the token. Discard replies from replaced sockets except Treasury OUT confirmations,
which settle the original request by ID.

`Refreshable.mutate` can apply a change twice, once to the current value and again to an
in-flight response. Keep side effects outside it. The next request detects an expired deadline.
Princess stats order refreshes and raid records by request time.

Use `Clocks.monotonicMillis` for elapsed time. Zero is a valid reading. Use UTC for wire timestamps.
Run file reads and writes on `Background.disk()` so writes to one path stay in order.

## TLS

Sequoia hosts use `SequoiaTls.httpClient()`. Java 21 lacks X25519MLKEM768, so the mod bundles
a relocated subset of Bouncy Castle for that exchange and uses the JDK's trust store.
After changing `bouncyCastleVersion`, build and check negotiated groups against Sequoia and
Cloudflare with `mise run test --tests '*SequoiaTlsLiveTest' -Plive_tls`.

## Pick the version

- **Patch** (1.30.1) for fixes and small changes. It installs when players close the game, and nobody sees a prompt.
- **Minor** (1.31.0) for something players should read about first. It opens the update prompt on every title screen,
  so collect small features for the next one.

The rule compares the running version with the latest release. A player who skipped 1.31.0 still gets the prompt for 1.31.1.
**Ask before every update** shows the prompt for everything. **Get beta versions** installs everything quietly.

- **Every Friday at midnight** (Berlin time, the night from Thursday to Friday) the beta marked as ready goes out to
  everyone. The first pull request after it raises `mod_version` to the coming version and starts
  `docs/releases/VERSION.md`. Each pull request that players will notice adds its lines there.
- **Betas** (1.31.0-beta.1) go out from any commit of `main`, whenever something is ready. Only players with
  **Get beta versions** on get them.
- **A fix that cannot wait** is a patch release from a branch off the last release tag, so no unfinished beta work goes
  out with it. Raise `mod_version` on that branch, and bring the fix to `main` too.

## Cut a beta

`mod_version` and the notes stay as they are. The tag gives the build its version, so a beta needs no commit.
Check out the commit, then tag it with the notes so far:

```sh
git fetch --tags origin
next=$(sed -n 's/^mod_version=//p' gradle.properties)
version="$next-beta.$(($(git tag --list "v$next-beta.*" | wc -l) + 1))"
git tag --cleanup=verbatim -a "v$version" -F "docs/releases/$next.md"
git push origin "v$version"
```

The scripts publish it as a GitHub prerelease and on Modrinth's beta channel, never as the latest release.
The **Promote** job then posts the notes in Discord.

## Release a version

Pushing a tag releases it. The **Release** workflow builds both JARs, starts 1.21.11, 26.4 and 26.4.1 with them, then
publishes the files that started to GitHub and Modrinth. If the build or a start fails, nothing goes out, not even a draft.
Rerun the failed jobs, or delete the tag and tag the fixed commit.

**The Friday release.** Point the `ready` branch at the beta that everyone should get, with its notes complete:

```sh
git push -f origin 'v1.31.0-beta.2^{commit}:refs/heads/ready'
```

**Weekly release** tags that commit as the full version. It does nothing without a `ready` branch, or when that version
is already out. Take a beta back with `git push origin :ready`. Start the workflow by hand at midnight: GitHub runs its
timer hours late here, so that is only the fallback. Start it sooner to release early.
It uses a branch because GitHub lets a workflow tag an older commit only while a branch holds the same workflow files.

**A patch release.** Merge `mod_version` in `gradle.properties` and [release notes](#write-the-release-notes)
in `docs/releases/VERSION.md` to its branch, then tag that commit. `--cleanup=verbatim` preserves Markdown
headings. The tag message `[no-release-notes]` suppresses notes.

```sh
version=$(sed -n 's/^mod_version=//p' gradle.properties)
git tag --cleanup=verbatim -a "v$version" -F "docs/releases/$version.md"
git push origin "v$version"
```

### Start check

The check stops each client when the log lists `- seq VERSION` and says `Sound engine started`. A crash report,
early exit, 240-second timeout or unexpected ERROR fails it. Offline sign-in, Realms and missing narrator `flite`
errors are expected. GitHub has no graphics card, so it draws in software. A failed run keeps its logs as
`start-check-logs`. To run it on Linux with Sway and Xwayland:

```sh
draft=$(mktemp -d)
gh release download "v$version" -p "sequoia-$version.jar" -p "sequoia26-$version.jar" -D "$draft"
mise run release:start-check "$draft" "$version"
```

Sway uses the NVIDIA card if there is one, else `/dev/dri/renderD128`. Set `WLR_RENDER_DRM_DEVICE` to select another.
On other systems, start one client with `mise run release:try JAR [MC]`.

If publishing stops halfway, GitHub can be ahead of Modrinth. Rerun the failed job. If only the Discord post failed, the
release is out: rerun the job, or run `mise run release:announce TAG`. **Promote release** does the same by hand, with the tag and both
SHA-256 values from the Release summary. Release scripts use `GITHUB_REPOSITORY` and `gh`. Promotion also needs
`MODRINTH_TOKEN`, the Discord post `DISCORD_RELEASES_WEBHOOK`.

## Write the release notes

Follow [1.22.0](releases/1.22.0.md). Under `## Sequoia VERSION`, give two to four plain sentences,
one per line, leading with what players will notice. The update prompt wraps near 54 characters
and shows up to six lines. Discord shows the summary first and links to GitHub when the rest
won't fit. GitHub and Modrinth get the full text.

Use `### New`, `### Changed`, then `### Fixed`, skipping empty sections. Keep each `- ` item
on one line. Indent sub-items two spaces. **What's new** renders bold and shows only the text
of code and links. Other Markdown appears literally.
