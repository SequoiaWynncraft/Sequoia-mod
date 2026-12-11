# Image decoder builds

Every platform runs the same FFmpeg WebAssembly guest in Minecraft's JVM. Gradle translates it
to JVM bytecode with [Chicory's build-time compiler](https://chicory.dev/docs/usage/build-time-compiler/).
Only the generated classes, module metadata and Java runtime libraries ship in the mod.
The compiler runs during the build. Players need no separate program or system codec.

## Build the mod

Follow [development](../docs/development.md) to install mise, Java 21 and Python.
Run these commands from the repository root. To use the guest from a green Build run, replace
the first two commands with `mise run native:fetch` or `mise run native:fetch RUN_ID`.

```sh
mise run native:guest
mise run native:pack
mise run build
```

Building the guest from source needs Linux or macOS with Bash, make, tar, gpgv and a C compiler
named `cc`. Set `JOBS` to choose make's parallelism. `guest.py` checks the SHA-256 pins in
`sources.json`, FFmpeg's signature against `keys/ffmpeg-release-signing-key.asc` and the bundled
license texts. It invokes `build-wasm.sh` with wasi-sdk 34 to link FFmpeg, zlib and
`wasm/decoder.c` into `native/out/guest/decoder.wasm`.

`package.py` creates `native/out/dist/sequoia-images-native-source.zip` and records its SHA-256,
the source commit and guest build inputs in `sandbox/provenance.json` in the release JAR.
Release and Promote publish this archive alongside the mod on GitHub and Modrinth.

## Runtime boundary

Only the pinned decoder becomes executable code. A media download supplies bytes to a fresh
instance with up to 3,072 pages (192 MiB). The Java host provides a checked frame callback and
inert WASI stubs. The guest cannot open files, make requests or read environment variables.
It can send only complete ARGB frames. The host checks the range, byte count, dimensions,
duration, frame count, cumulative pixels and final marker before accepting a stream.

One download worker at a time runs the decoder. A 15-second deadline or cancellation interrupts
the worker. Compiled loops and calls check interruption, and the slot stays occupied until
the call returns. The Java runtime, generated code and host validation are trusted. They share
the game's process and heap, so the boundary cannot contain a fault in the JVM itself.

## Use a modified decoder

The corresponding source archive contains the upstream archives, build recipe, signing key,
notices and sample media. From its top directory, use the same tools as above. Supply a modified
FFmpeg or zlib archive with the original directory layout. Give the output an absolute path.

```sh
WASI_SDK_PATH=/path/to/wasi-sdk-34 mise run native:wasm "$PWD/my.wasm" upstream/ffmpeg-9.0.2.tar.xz upstream/zlib-1.3.2.tar.gz
```

With a full checkout, copy `my.wasm` to `native/out/guest/decoder.wasm`, remove any old
`native/out/guest/provenance.json` and run `mise run build`. The tests expect the original pixels.
To replace just the decoder in a local copy of the release JAR, use Chicory's
[`build-time-compiler-cli-experimental` 1.7.5](https://repo.maven.apache.org/maven2/com/dylibso/chicory/build-time-compiler-cli-experimental/1.7.5/).
Keep the exports and frame callback in `wasm/decoder.c` compatible with the host.

```sh
java -jar build-time-compiler-cli-experimental-1.7.5.jar my.wasm \
  --prefix=com.seqwawa.seq.images.wasm.Decoder --interpreter-fallback=FAIL \
  --source-dir=loader --class-dir=compiled --wasm-dir=compiled
jar --update --file my-sequoia.jar -C compiled .
```

The generated loader in the mod loads the replacement machine classes and `Decoder.meta`.
The original release digest no longer describes this local build. When updating upstream
dependencies, verify the versions, digests and signing key with their publishers, update
the notices under `src/main/resources/licenses`, and run `mise run test:scripts`.
