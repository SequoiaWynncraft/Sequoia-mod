"""Usage: modrinth_release.py check
       modrinth_release.py publish TAG DIRECTORY
"""
import hashlib, json, os, pathlib, secrets, subprocess, sys, urllib.error, urllib.request, zipfile

import release_metadata

API = "https://api.modrinth.com/v2"
PROJECT = "sequoia"
USER_AGENT = "SequoiaWynncraft/sequoia-mod-release-workflow"
SOURCE_ARCHIVE = "sequoia-images-native-source.zip"


def call(method, path, token=None, body=None, content_type=None):
    """One Modrinth API request; returns the decoded JSON response."""
    headers = {"User-Agent": USER_AGENT}
    if token:
        headers["Authorization"] = token
    if content_type:
        headers["Content-Type"] = content_type
    request = urllib.request.Request(API + path, data=body, method=method, headers=headers)
    try:
        with urllib.request.urlopen(request, timeout=300) as response:
            return json.load(response)
    except urllib.error.HTTPError as error:
        detail = error.read().decode("utf-8", "replace")
        raise ValueError(f"Modrinth {method} {path}: HTTP {error.code} {detail}") from None


def multipart(fields, files):
    """A multipart/form-data body: text fields, then files as name -> path."""
    boundary = "sequoia-" + secrets.token_hex(16)
    body = bytearray()
    for name, value in fields.items():
        body += f'--{boundary}\r\nContent-Disposition: form-data; name="{name}"\r\n\r\n'.encode()
        body += value.encode() + b"\r\n"
    for name, path in files.items():
        body += (f'--{boundary}\r\nContent-Disposition: form-data; name="{name}"; filename="{path.name}"\r\n'
                 "Content-Type: application/octet-stream\r\n\r\n").encode()
        body += path.read_bytes() + b"\r\n"
    body += f"--{boundary}--\r\n".encode()
    return bytes(body), f"multipart/form-data; boundary={boundary}"


def token():
    value = os.environ.get("MODRINTH_TOKEN", "")
    if not value:
        raise ValueError("MODRINTH_TOKEN is required to publish tagged releases to Modrinth.")
    return value


def project_id():
    identifier = call("GET", f"/project/{PROJECT}").get("id")
    if not identifier:
        raise ValueError(f"Failed to resolve the Modrinth project ID for {PROJECT}.")
    return identifier


def check():
    token()
    project_id()
    print(f"Modrinth project {PROJECT} resolves and MODRINTH_TOKEN is set.")


def sha512(path):
    with open(path, "rb") as stream:
        return hashlib.file_digest(stream, "sha512").hexdigest()


def publish(tag, directory):
    secret = token()
    metadata = release_metadata.release_metadata(pathlib.Path.cwd(), tag, directory)
    project = project_id()
    versions = {v["version_number"]: v["id"] for v in call("GET", f"/project/{project}/version")}
    for build in metadata["builds"]:
        files = {"primary": directory / build.jar, "source": directory / SOURCE_ARCHIVE}
        version_id = versions.get(build.number)
        if version_id is None:
            data = {
                "name": f"Sequoia {metadata['version_number']} ({', '.join(build.games)})",
                "version_number": build.number,
                "changelog": metadata["changelog"],
                "project_id": project,
                "game_versions": build.games,
                "version_type": metadata["version_type"],
                "dependencies": [],
                "loaders": ["fabric"],
                "featured": not release_metadata.is_beta(tag),
                "status": "listed",
                "file_parts": list(files),
                "primary_file": "primary",
            }
            body, content_type = multipart({"data": json.dumps(data)}, files)
            version_id = call("POST", "/version", secret, body, content_type)["id"]
        held = call("GET", f"/version/{version_id}")
        if set(held["game_versions"]) != set(build.games):
            raise ValueError(f"Modrinth version {version_id} has different Minecraft versions.")
        for key, path in files.items():
            digest = sha512(path)
            if not any(f["hashes"]["sha512"] == digest and f["primary"] == (key == "primary") for f in held["files"]):
                raise ValueError(f"Modrinth version {version_id} does not hold {path.name} as accepted.")
        print(f"Modrinth version {version_id} holds the accepted files.")


def main(argv):
    try:
        if argv == ["check"]:
            check()
        elif len(argv) == 3 and argv[0] == "publish":
            publish(argv[1], pathlib.Path(argv[2]))
        else:
            print(__doc__, file=sys.stderr)
            return 2
    except (ValueError, KeyError, OSError, subprocess.CalledProcessError, zipfile.BadZipFile) as error:
        print(f"Modrinth release failed: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
