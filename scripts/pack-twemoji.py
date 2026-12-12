"""Pack the upstream PNGs unchanged for offline use. Run from the repository root."""
import hashlib
import io
import pathlib
import tarfile
import urllib.request
import zipfile

VERSION = "17.0.3"
SHA256 = "a0855654b633045ae2337537e77f1bb4361162f7fcd910e613eaab1d6d9c5fca"
URL = f"https://codeload.github.com/jdecked/twemoji/tar.gz/refs/tags/v{VERSION}"
with urllib.request.urlopen(URL, timeout=60) as response:
    data = response.read()
if hashlib.sha256(data).hexdigest() != SHA256:
    raise SystemExit("Unexpected Twemoji archive")

prefix = f"twemoji-{VERSION}/"
with tarfile.open(fileobj=io.BytesIO(data)) as archive, zipfile.ZipFile("src/main/twemoji.zip", "w") as out:
    names = []
    for path in sorted(archive.getnames()):
        if path.startswith(prefix + "assets/72x72/") and path.endswith(".png"):
            name = pathlib.PurePosixPath(path).stem
            names.append(name)
            out.writestr(zipfile.ZipInfo("twemoji/" + name + ".png"), archive.extractfile(path).read())
    out.writestr(zipfile.ZipInfo("twemoji/index.txt"), "\n".join(names) + "\n")
    out.writestr(zipfile.ZipInfo("licenses/texts/Twemoji-CC-BY-4.0.txt"),
                 archive.extractfile(prefix + "LICENSE-GRAPHICS").read())
