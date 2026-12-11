# Development

[mise](https://mise.jdx.dev) installs the tools this repository uses and runs its tasks. Gradle
builds the mod and compiles its WebAssembly decoder. Python scripts check decoder inputs and
publish releases. Each `mise run` task calls one of them, so the commands below are the same on a
developer machine and in GitHub Actions.

## Set up

1. [Install mise](https://mise.jdx.dev/getting-started.html) 2026.10.23 or newer. CI uses 2026.10.23.
   The repository rejects older versions to prevent them from rewriting the reviewed lockfile metadata.
2. In the repository, run `mise trust` once, because `mise.toml` defines tasks.
3. Install the versions `mise.lock` records for this repository's tools, and only those:

   ```sh
   MISE_ENABLE_TOOLS=java,python,gh,actionlint,shellcheck,zizmor mise install --locked
   ```

   In PowerShell, set `$env:MISE_ENABLE_TOOLS` to the same list first. A plain `mise install` also
   installs the tools of your global mise configuration. `mise install java` installs both JDKs
   below, ignoring which systems each is for, so name the tools in `MISE_ENABLE_TOOLS` instead.

   | Tool | Version | Used for |
   | --- | --- | --- |
   | Java | Zulu 21.54.201 (JDK 21.0.13.1); Corretto 21.0.13.1.2 on macOS | Gradle and the mod |
   | Python | 3.15.2 | Native build and release scripts |
   | gh | 2.103.3 | Release tasks |
   | actionlint, zizmor, ShellCheck | 1.7.12, 1.31.1, 0.11.0 | `mise run lint` |

   Building the decoder guest from source also needs `gpgv` and `make` from
   the system on Linux or macOS.

## Build and test the mod

Gradle needs the FFmpeg WebAssembly guest in `native/out/guest/decoder.wasm`. Fetch it once with
an authenticated GitHub CLI, and repeat when the guest changes.

```sh
mise run native:fetch          # main's newest successful Build run
mise run native:fetch RUN_ID   # a specific build, such as a branch that changes the guest
```

The run ID follows `/actions/runs/` in the run's URL. To build the guest locally, follow
[image decoder builds](../native/README.md). Gradle's `compileDecoder` translates the guest to
JVM bytecode with Chicory. All platforms run the same code and decoder tests.

`mise run build` compiles the mod, runs the unit tests and writes `build/libs/sequoia-VERSION.jar`.
The build fails if the JAR exceeds `max_release_jar_bytes` in `gradle.properties`. Arguments after
the task name go to Gradle unchanged:

```sh
mise run build -Pbackend_environment=staging
```

`backend_environment` selects the production or staging backend. `local`, for `runClient` only, signs
in to the chat bridge rig on this machine instead; see [local chat bridge rig](local-bridge-rig.md).
[Raid profiles](raid-profiles-protocol.md) describes `raid_profiles_environment`.

`mise run dev` starts Minecraft with the mod. Outside CI, DevAuth signs in with the Microsoft
account that `.devauth/config.toml` selects.

## Test tiers

- **Tier 0, no game:** text, comments, docs, build or CI changes, and logic covered by unit tests.
  Run `./gradlew build` and rely on CI.
- **Tier 1, one rig launch:** a player-visible change in one place. Run `scripts/rig-run.sh` with
  one script that covers the change at the sizes it touches, and attach the contact sheet to the PR.
- **Tier 2, before/after:** a change to how chat or a screen looks for every player, or a fix to a
  reported visual bug. Run `scripts/rig-run.sh SCRIPT origin/main HEAD` and attach the side-by-side
  images.
- **Release check:** `mise run release:try` on the release JAR, as today.

Always use Wynncraft's resource pack for anything that shows Wynncraft glyphs. A shot without it
is not evidence. [Local chat bridge rig](local-bridge-rig.md) covers the rig and `scripts/rig-run.sh`.

## Post-quantum TLS

Every client of Sequoia's own hosts (api, staging, leaf, assets and nmsr.seqwawa.com) starts from
`SequoiaTls.httpClient()` in `network/tls`, which offers the hybrid key exchange X25519MLKEM768
first. Java 21's TLS has only classical groups, so these clients run Bouncy Castle's TLS on the JDK's
own crypto, trust anchors and certificate checks, with Bouncy Castle's ML-KEM. Clients of other hosts
keep the JDK's TLS; `SequoiaTlsTest` fails when a client outside its list builds its own.

The JAR carries only the part of Bouncy Castle that `network/tls` reaches, about 1 MB. The build
moves Bouncy Castle into `com.seqwawa.seq.bouncycastle`, shrinks it with ProGuard and has ProGuard
check that every reference in what ships resolves (`relocateBouncyCastle`, `shrinkBouncyCastle`
and `checkBouncyCastle` in `build.gradle`). To update Bouncy Castle, change `bouncyCastleVersion`
and run the build and the live tests.

The live tests connect to Sequoia's servers and Cloudflare's post-quantum test host, and say which
group each server chose:

```sh
mise run test --tests '*SequoiaTlsLiveTest' -Plive_tls
```

## Tasks

`mise tasks ls` lists every task. Arguments after a task name go to the tool it runs.

| Task | What it does |
| --- | --- |
| `build` | Compiles, runs the unit tests and builds the JAR within its size budget |
| `test` | Runs the unit tests |
| `test:platform` | Runs the updater and image preview tests, which depend on the operating system |
| `test:scripts` | Runs the Python tests for the native build inputs, the release scripts and the gathering-node script |
| `dev` | Starts Minecraft with the mod |
| `lint` | Lints the workflows with actionlint and zizmor, and `native/build-wasm.sh` with ShellCheck |
| `check` | Runs `build`, `test:scripts` and `lint` |
| `native:fetch [RUN_ID]` | Fetches the guest from the newest green Build on main or from `RUN_ID` |
| `native:guest` | Builds the decoder guest from authenticated sources. `--sources-only` only checks the sources, downloading any that are missing or invalid |
| `native:wasm OUT FFMPEG ZLIB` | Compiles a guest from local FFmpeg and zlib archives with the wasi-sdk in `WASI_SDK_PATH` |
| `native:pack` | Writes the corresponding source archive and its digest in the guest provenance |
| `map:nodes` | Regenerates the bundled gathering nodes from the Wynncraft API, keeping the Dernic and Molten kinds the API leaves unnamed |
| `release:check` | Validates the release tag, its notes and `mod_version` |
| `release:stage TAG` | Stages the built files as the draft GitHub release for `TAG` |
| `release:promote TAG SHA256` | Publishes an accepted draft to GitHub and Modrinth |

The release tasks call GitHub through `gh` for the repository in `GITHUB_REPOSITORY`, which Actions
sets. `release:promote` also needs `MODRINTH_TOKEN`.

## Continuous integration

The Build workflow runs on pull requests, on pushes to `main`, from Release, weekly and by hand:

| Job | Runs |
| --- | --- |
| `guest` | Runs `test:scripts`, authenticates upstream sources, builds or restores the guest and runs `native:pack` |
| `build` | Runs `build` on Linux x64 and uploads the mod and sources JARs |
| `java PLATFORM` | Runs `test:platform` on Windows x64, on macOS Arm for changes to the updater, previews, guest or build, and on Windows and Linux Arm for tags. Weekly and manual runs cover every platform |

The CodeQL workflow scans every language on pull requests, on pushes to `main` and weekly. Its Java
extraction runs Gradle on the JDK in `mise.toml`, so the repository uses this workflow instead of
GitHub's default setup, which cannot choose a JDK.

The guest job caches the upstream archives with the guest. It checks their pins, notices and
FFmpeg signature on every run. Pull requests can restore the tool and Gradle caches. Their own
guest caches stay within that pull request. Tag builds compile the guest from scratch. Release
and Promote install their tools without a cache. Promote verifies the source archive against
the digest in the accepted JAR before publishing.

## Release a version

1. Set `mod_version` in `gradle.properties` and merge the change.
2. Write the release notes in `docs/releases/VERSION.md`, in the shape
   [below](#write-the-release-notes), and create an annotated tag on that commit with them as its
   message. `--cleanup=verbatim` keeps Markdown headings, which a plain tag message would drop:

   ```sh
   git tag --cleanup=verbatim -a v1.12.0 -F docs/releases/1.12.0.md
   git push origin v1.12.0
   ```

   A tag message of `[no-release-notes]` publishes the release without notes.
3. The Release workflow runs `release:check`, builds and tests the tagged commit, and runs
   `release:stage`. The draft holds the JAR, the sources JAR, `sequoia-images-native-source.zip`
   and a `.sha256` file for each. The run summary shows the JAR's SHA-256.
4. Test the draft's own JAR. Download it, check it against the SHA-256 in the run summary, and
   start Minecraft with it and Fabric API alone, as players run it:

   ```sh
   gh release download v1.12.0 -p 'sequoia-*.jar' -D /tmp/draft
   sha256sum /tmp/draft/sequoia-1.12.0.jar
   mise run release:try /tmp/draft/sequoia-1.12.0.jar
   ```

   The game runs in `run-production/`. Check that the mod loads without mixin errors.
5. Run the Promote release workflow with the tag and that SHA-256. `release:promote` checks the
   Modrinth token, then checks that the draft holds the accepted JAR built from the tag. It
   publishes the draft as the latest GitHub release, uploads the same JAR and source zip to
   Modrinth and reads both releases back. A rerun after a failure only checks what is already
   published.

## Write the release notes

A release's notes reach players in four places: the GitHub release and Modrinth show all of them,
and the mod's update prompt and the Discord post show a short summary first. The notes have two
layers for that, written in this shape:

```markdown
## Sequoia 1.16.0

One line on the change players will notice most.
One line on the next one.

### New

- **Short lead.** What a player can do now, in a sentence or two.
  - A detail only some players need.

### Changed

- What works differently now.

### Fixed

- What was wrong, said as what works now.
```

- The first line is `## Sequoia VERSION`.
- The summary is the two to four lines of plain text under it: what is new for a player, not how
  it was built. Write one sentence per line, without bullets, bold or links. The update prompt
  shows it under its title, wrapped at about 54 characters, and cuts it after 6 lines or when
  the window is too short.
- The full notes are sections, each under a `###` heading. Use New, Changed and Fixed, in that
  order, and leave out a section that would be empty.
- An item is one line that starts with `- `; don't wrap it by hand. It can open with a bold lead
  and run to a second sentence. A sub-item is indented two spaces (`  - `) under its item.
- In game, **What's new** shows the summary, headings, items, sub-items and bold, and shows the
  text of `` `code` `` and of `[links](url)`. Other Markdown shows as written.
- Notes without a summary, like every release up to 1.15.0, still work: the prompt shows none, and
  What's new shows the items.

The Discord post shows the summary, then as much of the full notes as fits, with a link to the
GitHub release when they do not all fit (`docs/mod-release-announcements.md` in sequoia-backend).

## Update tools and actions

Change a version in `mise.toml`, then run `mise lock`. It refreshes the six platforms that
`mise.lock` records: Linux, macOS and Windows, each on x64 and Arm.
The workflows install mise 2026.10.23 through `jdx/mise-action`.

Workflows pin each action to a full commit SHA, with its release in a comment. Run `mise run lint`
after changing a workflow.
