from contextlib import redirect_stdout
import hashlib
import importlib.util
import io
from pathlib import Path
import sys
import tarfile
import tempfile
import unittest
from unittest.mock import patch
import zipfile


sys.path.insert(0, str(Path(__file__).parents[1]))


def load(name):
    spec = importlib.util.spec_from_file_location(name, Path(__file__).parents[1] / (name + ".py"))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def sha256(data):
    return hashlib.sha256(data).hexdigest()


class SourceVerificationTest(unittest.TestCase):
    def setUp(self):
        self.guest = load("guest")
        self.pinned = self.guest.SOURCES["ffmpeg"]["signing_key_fingerprint"]
        self.key = self.guest.ROOT / self.guest.SOURCES["ffmpeg"]["signing_key"]

    def gpgv(self, stdout, returncode=0):
        run = patch.object(self.guest.subprocess, "run").start()
        self.addCleanup(patch.stopall)
        run.return_value.stdout, run.return_value.stderr = stdout, ""
        run.return_value.returncode = returncode
        return run

    def test_rejects_modified_archive(self):
        with tempfile.TemporaryDirectory() as temp:
            archive = Path(temp) / "source.tar.xz"
            archive.write_bytes(b"modified source")
            with self.assertRaises(ValueError):
                self.guest.require_pin(archive, sha256(b"official source"))

    def test_download_recovers_from_transient_errors(self):
        with tempfile.TemporaryDirectory() as temp, \
                patch.object(self.guest.urllib.request, "urlopen", side_effect=[
                    self.guest.urllib.error.URLError(TimeoutError()),
                    ConnectionResetError(), io.BytesIO(b"complete archive")]), \
                patch.object(self.guest.time, "sleep"):
            target = Path(temp) / "archive"
            self.guest.download("https://example.com/archive", target)
            self.assertEqual(b"complete archive", target.read_bytes())

    def test_download_does_not_retry_permanent_http_errors(self):
        error = self.guest.urllib.error.HTTPError("https://example.com/archive", 404, "missing", {}, None)
        with patch.object(self.guest.urllib.request, "urlopen", side_effect=error) as request, \
                patch.object(self.guest.time, "sleep") as sleep:
            with self.assertRaises(self.guest.urllib.error.HTTPError):
                self.guest.download(error.url, Path("unused"))
            self.assertEqual(1, request.call_count)
            sleep.assert_not_called()

    def test_download_stops_after_three_failed_attempts(self):
        with patch.object(self.guest.urllib.request, "urlopen", side_effect=ConnectionResetError()) as request, \
                patch.object(self.guest.time, "sleep"):
            with self.assertRaises(ConnectionResetError):
                self.guest.download("https://example.com/archive", Path("unused"))
            self.assertEqual(3, request.call_count)

    def test_download_retry_replaces_partial_bytes(self):
        class Interrupted(io.BytesIO):
            def read(self, size=-1):
                if self.tell():
                    raise ConnectionResetError()
                return super().read(size)

        with tempfile.TemporaryDirectory() as temp, \
                patch.object(self.guest.urllib.request, "urlopen", side_effect=[
                    Interrupted(b"partial archive is longer"), io.BytesIO(b"complete")]), \
                patch.object(self.guest.time, "sleep"):
            target = Path(temp) / "archive"
            self.guest.download("https://example.com/archive", target)
            self.assertEqual(b"complete", target.read_bytes())

    def test_rejects_signature_from_another_key(self):
        self.gpgv("[GNUPG:] GOODSIG 0 x\n[GNUPG:] VALIDSIG " + "A" * 40 + " 2026-01-01 1 0 4 0 1 8 00 "
                  + "B" * 40 + "\n")
        with self.assertRaises(ValueError):
            self.guest.verify_signature(Path("archive"), Path("signature"), self.key, self.pinned)

    def test_missing_valid_signature_fails(self):
        self.gpgv("[GNUPG:] BADSIG unknown\n", returncode=1)
        with self.assertRaises(ValueError):
            self.guest.verify_signature(Path("archive"), Path("signature"), self.key, self.pinned)

    def test_accepts_pinned_primary_signing_key(self):
        run = self.gpgv("[GNUPG:] GOODSIG 0 x\n[GNUPG:] VALIDSIG " + "A" * 40
                        + " 2026-01-01 1 0 4 0 1 8 00 " + self.pinned + "\n")
        self.guest.verify_signature(Path("archive"), Path("signature"), self.key, self.pinned)
        self.assertEqual("gpgv", run.call_args.args[0][0])

    def test_rejects_changed_license_text(self):
        with tempfile.TemporaryDirectory() as temp:
            archive = Path(temp) / "lib-1.tar.gz"
            with tarfile.open(archive, "w:gz") as tar:
                info = tarfile.TarInfo("lib-1/LICENSE")
                info.size = 7
                tar.addfile(info, io.BytesIO(b"changed"))
            with self.assertRaises(ValueError):
                self.guest.require_license(archive, "lib-1/LICENSE", sha256(b"bundled"))

class SourceReuseTest(unittest.TestCase):
    """Authenticated archives are reused, never trusted: every pin, notice and signature check runs."""

    def setUp(self):
        self.guest = load("guest")
        self.directory = Path(self.enterContext(tempfile.TemporaryDirectory()))
        self.enterContext(patch.object(self.guest, "ROOT", Path(self.enterContext(tempfile.TemporaryDirectory()))))
        notices = self.guest.ROOT / "src/main/resources/licenses/texts"
        notices.mkdir(parents=True)
        self.files = {}
        # What a URL answers with instead of the file its name says.
        self.replies = {}
        sources = {}
        for name, suffix, member, mode in (("ffmpeg", "tar.xz", "COPYING.LGPLv2.1", "w:xz"),
                                           ("zlib", "tar.gz", "LICENSE", "w:gz")):
            archive = self.directory / f"{name}-1.{suffix}"
            with tarfile.open(archive, mode) as tar:
                info = tarfile.TarInfo(f"{name}-1/{member}")
                info.size = len(name)
                tar.addfile(info, io.BytesIO(name.encode()))
            (notices / f"{name}-1-{member}").write_bytes(name.encode())
            self.files[archive.name] = archive.read_bytes()
            sources[name] = {"version": "1", "url": f"https://example.invalid/{archive.name}",
                             "sha256": sha256(self.files[archive.name]),
                             "license_files": {member: sha256(name.encode())}}
        sources["ffmpeg"].update(signature_url="https://example.invalid/ffmpeg-1.tar.xz.asc",
                                 signing_key="key.asc", signing_key_fingerprint="F" * 40)
        self.files["ffmpeg-1.tar.xz.asc"] = b"signature"
        (self.directory / "ffmpeg-1.tar.xz.asc").write_bytes(b"signature")
        self.enterContext(patch.object(self.guest, "SOURCES", sources))
        self.verify = self.enterContext(patch.object(self.guest, "verify_signature"))
        self.download = self.enterContext(patch.object(self.guest, "download", side_effect=self.serve))
        self.enterContext(redirect_stdout(io.StringIO()))
        self.enterContext(patch.object(sys, "stderr", io.StringIO()))

    def serve(self, url, destination):
        destination.write_bytes(self.replies.get(url, self.files[url.rsplit("/", 1)[1]]))

    def test_authenticated_sources_are_reused_without_downloading(self):
        paths = self.guest.fetch_sources(self.directory)

        self.download.assert_not_called()
        self.assertEqual({"ffmpeg": self.directory / "ffmpeg-1.tar.xz",
                          "zlib": self.directory / "zlib-1.tar.gz"}, paths)
        self.verify.assert_called_once()
        self.assertEqual((paths["ffmpeg"], self.directory / "ffmpeg-1.tar.xz.asc"),
                         self.verify.call_args.args[:2])

    def test_only_a_source_failing_its_pin_is_downloaded_again(self):
        (self.directory / "zlib-1.tar.gz").write_bytes(b"truncated")
        (self.directory / "ffmpeg-0.tar.xz").write_bytes(b"previous pin")

        self.guest.fetch_sources(self.directory)

        self.assertEqual(["https://example.invalid/zlib-1.tar.gz"],
                         [call.args[0] for call in self.download.call_args_list])
        self.assertEqual(self.files["zlib-1.tar.gz"], (self.directory / "zlib-1.tar.gz").read_bytes())
        self.assertEqual(sorted(self.files), sorted(p.name for p in self.directory.iterdir()))

    def test_a_downloaded_source_must_still_match_its_pin(self):
        (self.directory / "zlib-1.tar.gz").unlink()
        self.files["zlib-1.tar.gz"] = b"tampered upstream"

        with self.assertRaises(ValueError):
            self.guest.fetch_sources(self.directory)

    def test_a_source_one_host_serves_wrongly_is_taken_from_its_mirror(self):
        (self.directory / "zlib-1.tar.gz").unlink()
        mirror = "https://mirror.invalid/zlib-1.tar.gz"
        self.guest.SOURCES["zlib"]["mirrors"] = [mirror]
        self.replies["https://example.invalid/zlib-1.tar.gz"] = b"<!DOCTYPE html><title>Just a moment</title>"

        self.guest.fetch_sources(self.directory)

        self.assertEqual(["https://example.invalid/zlib-1.tar.gz", mirror],
                         [call.args[0] for call in self.download.call_args_list])
        self.assertEqual(self.files["zlib-1.tar.gz"], (self.directory / "zlib-1.tar.gz").read_bytes())
        self.assertIn("an HTML page", sys.stderr.getvalue(), "the bad reply is described")

    def test_a_source_no_host_serves_as_pinned_fails_and_leaves_nothing(self):
        (self.directory / "zlib-1.tar.gz").unlink()
        mirror = "https://mirror.invalid/zlib-1.tar.gz"
        self.guest.SOURCES["zlib"]["mirrors"] = [mirror]
        self.replies["https://example.invalid/zlib-1.tar.gz"] = b"tampered upstream"
        self.replies[mirror] = b"also tampered"

        with self.assertRaises(ValueError) as raised:
            self.guest.fetch_sources(self.directory)

        self.assertIn(mirror, str(raised.exception))
        self.assertFalse((self.directory / "zlib-1.tar.gz").exists())

    def test_a_cached_archive_with_a_changed_notice_is_rejected_without_downloading(self):
        self.guest.SOURCES["zlib"]["license_files"]["LICENSE"] = sha256(b"bundled")

        with self.assertRaises(ValueError):
            self.guest.fetch_sources(self.directory)
        self.download.assert_not_called()

    def test_a_cached_signature_that_does_not_verify_is_fetched_and_verified_again(self):
        self.verify.side_effect = [ValueError("bad signature"), None]

        self.guest.fetch_sources(self.directory)

        self.assertEqual(["https://example.invalid/ffmpeg-1.tar.xz.asc"],
                         [call.args[0] for call in self.download.call_args_list])
        self.assertEqual(2, self.verify.call_count)


class PackagingTest(unittest.TestCase):
    def setUp(self):
        self.package = load("package")

    def test_source_archive_preserves_native_verification_media(self):
        root = Path(__file__).parents[2]
        fixtures = [root / "src/test/resources/klipy-report.mp4",
                    *sorted((root / "src/test/resources").glob("webp-*.webp"))]
        with tempfile.TemporaryDirectory() as temp:
            directory = Path(temp)
            sources = {"ffmpeg": {"url": "https://example.invalid/ffmpeg.tar.xz",
                                   "signature_url": "https://example.invalid/ffmpeg.tar.xz.asc"},
                       "zlib": {"url": "https://example.invalid/zlib.tar.gz"}}
            for name in ("ffmpeg.tar.xz", "ffmpeg.tar.xz.asc", "zlib.tar.gz"):
                (directory / name).write_bytes(b"archive fixture")
            with patch.object(self.package.guest, "SOURCES", sources), \
                    patch.object(self.package.guest, "ARCHIVES", directory):
                self.package.source_archive(directory / "source.zip")
            with zipfile.ZipFile(directory / "source.zip") as archive:
                for fixture in fixtures:
                    member = "sequoia-images-native-source/" + fixture.relative_to(root).as_posix()
                    self.assertEqual(archive.read(member), fixture.read_bytes())


if __name__ == "__main__":
    unittest.main()
