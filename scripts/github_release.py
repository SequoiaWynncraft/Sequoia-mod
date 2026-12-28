"""Usage: github_release.py draft TAG [DIRECTORY...]
       github_release.py stage TAG FILE...
       github_release.py verify TAG FILE...
       github_release.py fetch TAG JAR_SHA256 MC26_JAR_SHA256 DIRECTORY
       github_release.py publish TAG JAR_SHA256 MC26_JAR_SHA256 DIRECTORY
       github_release.py promote TAG JAR_SHA256 MC26_JAR_SHA256 [DIRECTORY]
"""
import hashlib, json, os, pathlib, subprocess, sys, time, zipfile

from release_metadata import is_beta, jar_names

READBACK_SECONDS = 30


def sha256(path):
    with open(path, "rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def old_updater_choices(names):
    """The assets the updater up to 1.11.1 would accept as the mod JAR; it takes the first."""
    return [n for n in names if n.startswith("sequoia-") and n.endswith(".jar") and not n.endswith("-sources.jar")]


def check_assets(tag, assets, local):
    """Raises ValueError unless the release's assets are exactly the local files, by name, size and digest.

    assets: the release's asset objects from the GitHub API; local: file name -> (size, sha256).
    """
    published = {asset["name"]: asset for asset in assets}
    if set(published) != set(local):
        missing, extra = sorted(set(local) - set(published)), sorted(set(published) - set(local))
        raise ValueError(f"{tag}: assets differ from the build; missing {missing}, unexpected {extra}")
    for name, (size, digest) in local.items():
        asset = published[name]
        if asset["size"] != size or asset.get("digest") != "sha256:" + digest:
            raise ValueError(f"{tag}: {name} on GitHub is not the file that was built")
    legacy, modern = jar_names(tag[1:])
    if old_updater_choices(sorted(published)) != [legacy]:
        raise ValueError(f"{tag}: older updaters must find exactly one mod JAR, {legacy}")
    for jar in (legacy, modern):
        for name in (jar, jar + ".sha256"):
            if name not in published:
                raise ValueError(f"{tag}: {name} is missing")


def check_candidate(tag, jar, accepted_sha256, tag_commit):
    """Raises ValueError unless JAR is the accepted candidate for TAG, built from the tagged commit."""
    if sha256(jar) != accepted_sha256.lower():
        raise ValueError(f"{jar.name} is not the accepted candidate {accepted_sha256}")
    sidecar = jar.with_name(jar.name + ".sha256")
    if sidecar.read_text(encoding="utf-8").split() != [accepted_sha256.lower(), jar.name]:
        raise ValueError(f"{sidecar.name} does not give {jar.name} its SHA-256 {accepted_sha256.lower()}")
    with zipfile.ZipFile(jar) as archive:
        mod = json.loads(archive.read("fabric.mod.json"))
        provenance = json.loads(archive.read("sandbox/provenance.json"))
    if mod.get("id") != "seq" or mod.get("version") != tag[1:]:
        raise ValueError(f"{jar.name} is not Sequoia {tag[1:]}")
    if provenance.get("source_commit") != tag_commit:
        raise ValueError(f"{jar.name} was built from {provenance.get('source_commit')}, not {tag} ({tag_commit})")

    from modrinth_release import SOURCE_ARCHIVE
    source = jar.with_name(SOURCE_ARCHIVE)
    expected = {"file": source.name, "sha256": sha256(source)}
    if provenance.get("corresponding_source") != expected:
        raise ValueError(f"{source.name} does not match the accepted JAR")


def gh(*args, binary=False):
    result = subprocess.run(["gh", *args], check=True, capture_output=True, text=not binary)
    return result.stdout


def repository():
    return os.environ["GITHUB_REPOSITORY"]


def find_release(tag):
    """The release for TAG, drafts included, or None."""
    pages = json.loads(gh("api", "--paginate", "--slurp", f"repos/{repository()}/releases?per_page=100"))
    matches = [release for page in pages for release in page if release["tag_name"] == tag]
    if len(matches) > 1:
        raise ValueError(f"{tag}: {len(matches)} releases share this tag")
    return matches[0] if matches else None


def local_files(paths):
    return {path.name: (path.stat().st_size, sha256(path)) for path in paths}


def upload(release, path):
    gh("api", "--method", "POST", "-H", "Content-Type: application/octet-stream",
       f"https://uploads.github.com/repos/{repository()}/releases/{release['id']}/assets?name={path.name}",
       "--input", str(path))


def stage(tag, paths):
    release = find_release(tag)
    if release is not None and not release["draft"]:
        print(f"{tag} is already published; leaving it unchanged")
        return
    if release is None:
        release = json.loads(gh("api", "--method", "POST", f"repos/{repository()}/releases",
                                "-f", f"tag_name={tag}", "-f", f"name=Sequoia {tag[1:]}", "-F", "draft=true",
                                "-F", f"prerelease={json.dumps(is_beta(tag))}",
                                "-f", f"body={os.environ.get('RELEASE_NOTES', '')}"))
    existing = {asset["name"]: asset for asset in release.get("assets", [])}
    for path in paths:
        if path.name in existing:
            gh("api", "--method", "DELETE", f"repos/{repository()}/releases/assets/{existing[path.name]['id']}")
        upload(release, path)
    print(f"{tag}: draft holds {len(paths)} files")


def verify(tag, paths):
    release = find_release(tag)
    if release is None:
        raise ValueError(f"{tag}: no release")
    local = local_files(paths)
    check_assets(tag, release["assets"], local)
    print(f"{tag} ({'draft' if release['draft'] else 'published'}) holds exactly the built files:")
    for name, (size, digest) in sorted(local.items()):
        print(f"  {digest}  {size}  {name}")


def draft(tag, directories):
    """Writes each file's .sha256, stages them all as the draft for TAG and verifies it."""
    paths = []
    for directory in directories:
        for path in sorted(p for p in directory.iterdir() if p.is_file() and not p.name.endswith(".sha256")):
            sidecar = path.with_name(path.name + ".sha256")
            sidecar.write_bytes(f"{sha256(path)}  {path.name}\n".encode())
            paths += [path, sidecar]
    stage(tag, paths)
    verify(tag, paths)
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        jars = "".join(f"{sha256(p)}  {p.name}\n" for p in paths if p.name in jar_names(tag[1:]))
        with open(summary, "a", encoding="utf-8") as stream:
            stream.write(f"### Release candidate {tag} (draft)\n\nAccept the draft's own files, then run "
                         f"Promote release with both SHA-256 values.\n\n```\n{jars}```\n")


def checked(tag, accepted_sha256, directory):
    """The release, after checking DIRECTORY holds its exact files and they are the accepted candidate."""
    release = find_release(tag)
    if release is None:
        raise ValueError(f"{tag}: no release")
    paths = sorted(directory.iterdir())
    check_assets(tag, release["assets"], local_files(paths))
    tag_commit = subprocess.run(["git", "rev-parse", f"refs/tags/{tag}^{{commit}}"], check=True,
                                capture_output=True, text=True).stdout.strip()
    for name, digest in zip(jar_names(tag[1:]), accepted_sha256, strict=True):
        check_candidate(tag, directory / name, digest, tag_commit)
    return release


def fetch(tag, accepted_sha256, directory):
    release = find_release(tag)
    if release is None:
        raise ValueError(f"{tag}: no release to fetch")
    directory.mkdir(parents=True, exist_ok=True)
    for asset in release["assets"]:
        (directory / asset["name"]).write_bytes(gh(
            "api", "-H", "Accept: application/octet-stream",
            f"repos/{repository()}/releases/assets/{asset['id']}", binary=True))
    checked(tag, accepted_sha256, directory)
    print(f"{tag}: fetched the accepted candidate into {directory}")


def publish(tag, accepted_sha256, directory):
    release = checked(tag, accepted_sha256, directory)
    beta = is_beta(tag)
    if release["draft"]:
        gh("api", "--method", "PATCH", f"repos/{repository()}/releases/{release['id']}",
           "-F", "draft=false", "-F", f"prerelease={json.dumps(beta)}", "-f", f"make_latest={json.dumps(not beta)}")
    deadline = time.monotonic() + READBACK_SECONDS
    while True:
        live = find_release(tag) if beta else json.loads(gh("api", f"repos/{repository()}/releases/latest"))
        if live["tag_name"] == tag and not live["draft"] and live["prerelease"] == beta:
            check_assets(tag, live["assets"], local_files(sorted(directory.iterdir())))
            print(f"{tag} is {'out as a beta' if beta else 'the latest release'}, holding the accepted files")
            return
        if time.monotonic() > deadline:
            raise ValueError(f"{tag} was published but is not a prerelease" if beta
                             else f"{tag} was published but the latest release is still {live['tag_name']}")
        time.sleep(3)


def promote(tag, accepted_sha256, directory):
    """Publishes the accepted draft on GitHub, then on Modrinth; stops before either if Modrinth cannot follow."""
    import modrinth_release, release_metadata
    modrinth_release.check()
    fetch(tag, accepted_sha256, directory)
    release_metadata.release_metadata(pathlib.Path.cwd(), tag, directory)
    publish(tag, accepted_sha256, directory)
    modrinth_release.publish(tag, directory)


def main(argv):
    if (argv[:1] == ["draft"] and len(argv) >= 2) or (len(argv) >= 3 and argv[0] in ("stage", "verify")):
        command, tag, paths = argv[0], argv[1], [pathlib.Path(p) for p in argv[2:]]
        if command == "draft" and not paths:
            paths = [pathlib.Path("build/libs"), pathlib.Path("build/corresponding-source")]
        try:
            {"draft": draft, "stage": stage, "verify": verify}[command](tag, paths)
            return 0
        except (ValueError, OSError, subprocess.CalledProcessError) as error:
            print(f"Release {command} failed: {error}", file=sys.stderr)
            return 1
    if (len(argv) == 5 and argv[0] in ("fetch", "publish")) or (argv[:1] == ["promote"] and len(argv) in (4, 5)):
        directory = pathlib.Path(argv[4] if len(argv) == 5 else "release")
        try:
            {"fetch": fetch, "publish": publish, "promote": promote}[argv[0]](argv[1], argv[2:4], directory)
            return 0
        except (ValueError, KeyError, OSError, zipfile.BadZipFile, subprocess.CalledProcessError) as error:
            print(f"Release {argv[0]} failed: {error}", file=sys.stderr)
            return 1
    print(__doc__, file=sys.stderr)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
