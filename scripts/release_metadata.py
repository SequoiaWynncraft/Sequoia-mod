"""Validate a tagged release and its Minecraft builds."""
import argparse
from dataclasses import dataclass
import json
import os
from pathlib import Path
import re
import secrets
import subprocess
import sys
import zipfile


def jar_names(version):
    return f"sequoia-{version}.jar", f"sequoia26-{version}.jar"


@dataclass(frozen=True)
class Build:
    jar: str
    number: str
    games: tuple[str, ...]

    def validate(self, directory, version):
        with zipfile.ZipFile(directory / self.jar) as archive:
            mod = json.loads(archive.read("fabric.mod.json"))
        if mod.get("id") != "seq" or mod.get("version") != version:
            raise ValueError(f"{self.jar}: the packaged Sequoia version does not match the release tag.")
        minecraft = self.games[0] if len(self.games) == 1 else f">={self.games[0]} <={self.games[-1]}"
        if mod.get("depends", {}).get("minecraft") != minecraft:
            raise ValueError(f"{self.jar}: expected packaged Minecraft version {minecraft}.")


def git(repo, *args):
    return subprocess.run(
        ["git", *args], cwd=repo, check=True, capture_output=True, text=True
    ).stdout.strip()


def release_metadata(repo, tag, jar_directory=None):
    if not re.fullmatch(r"v\d+\.\d+\.\d+(?:[-+][A-Za-z0-9.-]+)?", tag):
        raise ValueError("Release tags must use vMAJOR.MINOR.PATCH, optionally with a suffix.")
    ref = "refs/tags/" + tag
    if git(repo, "cat-file", "-t", ref) != "tag":
        raise ValueError("An annotated tag with explicit release notes is required.")
    if git(repo, "rev-parse", ref + "^{commit}") != git(repo, "rev-parse", "HEAD"):
        raise ValueError("The release tag must point to the checked-out commit.")
    changelog = git(repo, "tag", "--list", tag, "--format=%(contents)")
    if not changelog or changelog == tag:
        raise ValueError("An annotated tag with explicit release notes is required.")
    properties = {}
    for line in (repo / "gradle.properties").read_text().splitlines():
        if "=" in line and not line.lstrip().startswith("#"):
            key, value = line.split("=", 1)
            properties[key.strip()] = value.strip()
    version = tag[1:]
    if properties.get("mod_version") != version:
        raise ValueError(
            f"Release tag version {version} does not match gradle.properties mod_version "
            f"{properties.get('mod_version')}."
        )
    legacy, modern = jar_names(version)
    games = tuple(properties.get("minecraft_26_versions", "").split(","))
    if not properties.get("minecraft_version") or not all(games):
        raise ValueError("Both minecraft_version and minecraft_26_versions are required in gradle.properties.")
    suffix = "." if "+" in version else "+"
    builds = (
        Build(legacy, version, (properties["minecraft_version"],)),
        Build(modern, f"{version}{suffix}mc{games[0]}", games),
    )
    if jar_directory is not None:
        directory = repo / jar_directory
        jars = {p.name for p in directory.glob("*.jar") if not p.name.endswith("-sources.jar")}
        expected = {build.jar for build in builds}
        if jars != expected:
            raise ValueError(f"Expected JARs {sorted(expected)}, found {sorted(jars)}.")
        for build in builds:
            build.validate(directory, version)
    normalized = version.lower()
    return {
        "builds": builds,
        "version_number": version,
        "version_type": "alpha" if "alpha" in normalized else "beta" if "beta" in normalized else "release",
        "changelog": "" if changelog == "[no-release-notes]" else changelog,
    }


def write_outputs(metadata, output):
    changelog = metadata["changelog"]
    delimiter = "RELEASE_" + secrets.token_hex(16)
    while delimiter in changelog.splitlines():
        delimiter = "RELEASE_" + secrets.token_hex(16)
    with Path(output).open("a", encoding="utf-8") as stream:
        stream.write(f"changelog<<{delimiter}\n{changelog}\n{delimiter}\n")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tag", default=os.environ.get("GITHUB_REF_NAME", ""))
    parser.add_argument("--jar-directory", type=Path)
    args = parser.parse_args()
    try:
        metadata = release_metadata(Path.cwd(), args.tag, args.jar_directory)
        if os.environ.get("GITHUB_OUTPUT"):
            write_outputs(metadata, os.environ["GITHUB_OUTPUT"])
        for build in metadata["builds"]:
            print(f"{build.jar} for Minecraft {', '.join(build.games)}")
    except (ValueError, OSError, KeyError, subprocess.CalledProcessError, zipfile.BadZipFile) as error:
        print(f"Release validation failed: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
