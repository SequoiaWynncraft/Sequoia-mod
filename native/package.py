"""Assemble the guest's corresponding source and the provenance that Promote reads from the JAR."""
import json, os, subprocess, sys, zipfile

import guest

ROOT = guest.ROOT
OUT = ROOT / "native/out"
SOURCE_FILES = ["LICENSE.txt", ".github/workflows/build.yml", "mise.toml", "mise.lock",
                "native/README.md", "native/build-wasm.sh", "native/guest.py", "native/sources.json",
                "native/package.py", "native/fetch.py", "native/wasm", "native/keys", "native/tests",
                "build.gradle", "gradle.properties", "settings.gradle",
                "src/main/resources/licenses", "src/test/resources/klipy-report.mp4",
                "src/test/resources/webp-lossless.webp", "src/test/resources/webp-lossy.webp",
                "src/test/resources/webp-animated.webp", "src/test/resources/webp-detail.webp",
                "src/test/resources/webp-oversized.webp"]


def source_archive(path):
    """A reproducible zip, so equal sources give equal bytes."""
    upstream = [guest.SOURCES[key][field] for key, field in
                (("ffmpeg", "url"), ("zlib", "url"), ("ffmpeg", "signature_url"))]
    members = [(f"upstream/{url.rsplit('/', 1)[1]}", guest.ARCHIVES / url.rsplit("/", 1)[1]) for url in upstream]
    for entry in SOURCE_FILES:
        base = ROOT / entry
        for file in [base] if base.is_file() else sorted(p for p in base.rglob("*") if p.is_file()):
            relative = file.relative_to(ROOT).as_posix()
            if not relative.startswith("native/out/") and "__pycache__" not in relative:
                members.append((relative, file))
    path.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(path, "w") as archive:
        for relative, file in sorted(members):
            info = zipfile.ZipInfo("sequoia-images-native-source/" + relative, (1980, 1, 1, 0, 0, 0))
            info.create_system, info.external_attr = 3, 0o100644 << 16
            info.compress_type = zipfile.ZIP_DEFLATED
            archive.writestr(info, file.read_bytes())
    return len(members)


def package():
    record = json.loads((OUT / "guest/guest.json").read_text())
    guest.require_pin(OUT / "guest/decoder.wasm", record["decoder_wasm"]["sha256"])
    for name in ("native/build-wasm.sh", "native/wasm/decoder.c"):
        guest.require_pin(ROOT / name, record["recipe"][name])
    for name in ("ffmpeg", "zlib"):
        source = guest.SOURCES[name]
        if record[name]["sha256"] != source["sha256"]:
            raise ValueError(f"{name} has changed since the guest build")
        guest.require_pin(guest.ARCHIVES / source["url"].rsplit("/", 1)[1], source["sha256"])
    archive = OUT / "dist/sequoia-images-native-source.zip"
    count = source_archive(archive)
    commit = os.environ.get("GITHUB_SHA") or subprocess.check_output(
        ["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    provenance = {
        "source_commit": commit,
        "guest": record,
        "corresponding_source": {"file": archive.name, "sha256": guest.sha256(archive)},
    }
    (OUT / "guest/provenance.json").write_text(json.dumps(provenance, indent=2) + "\n")
    print(f"{archive.name}: {count} files for {commit}")


if __name__ == "__main__":
    try:
        package()
    except ValueError as error:
        sys.exit(str(error))
