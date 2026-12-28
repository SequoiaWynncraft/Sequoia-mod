import importlib.util
import json
from pathlib import Path
import subprocess
import tempfile
import unittest
import zipfile


SPEC = importlib.util.spec_from_file_location(
    "release_metadata", Path(__file__).parents[1] / "scripts/release_metadata.py")
RELEASE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(RELEASE)


class ReleaseMetadataTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.repo = Path(self.temp.name)
        self.git("init", "--quiet")
        self.git("config", "user.name", "Release test")
        self.git("config", "user.email", "release-test@example.invalid")
        (self.repo / "gradle.properties").write_text("mod_version=1.11.1\nminecraft_version=1.21.11\nminecraft_26_versions=26.4,26.4.1\n")
        self.git("add", ".")
        self.git("commit", "--quiet", "-m", "Release fixture")

    def git(self, *args):
        return subprocess.run(["git", *args], cwd=self.repo, check=True, capture_output=True, text=True).stdout.strip()

    def tag(self, notes="Release notes\n\n- Shared HQ and trade style."):
        self.git("tag", "-a", "v1.11.1", "-m", notes)

    def jar(self, version="1.11.1", minecraft="1.21.11", name="sequoia-1.11.1.jar"):
        directory = self.repo / "build/libs"
        directory.mkdir(parents=True, exist_ok=True)
        with zipfile.ZipFile(directory / name, "w") as archive:
            archive.writestr("fabric.mod.json", json.dumps({
                "id": "seq", "version": version, "depends": {"minecraft": minecraft}}))

    def test_rejects_lightweight_tag_before_building(self):
        self.git("tag", "v1.11.1")
        with self.assertRaisesRegex(ValueError, "annotated tag"):
            RELEASE.release_metadata(self.repo, "v1.11.1")

    def test_rejects_empty_or_placeholder_release_notes(self):
        for notes in ("", "v1.11.1"):
            with self.subTest(notes=notes):
                self.git("tag", "-a", "v1.11.1", "-m", notes)
                with self.assertRaisesRegex(ValueError, "release notes"):
                    RELEASE.release_metadata(self.repo, "v1.11.1")
                self.git("tag", "-d", "v1.11.1")

    def test_rejects_tag_and_source_version_mismatch(self):
        self.tag()
        (self.repo / "gradle.properties").write_text("mod_version=1.10.17\nminecraft_version=1.21.11\n")
        with self.assertRaisesRegex(ValueError, "does not match gradle.properties"):
            RELEASE.release_metadata(self.repo, "v1.11.1")

    def test_rejects_tag_pointing_to_another_checkout(self):
        self.tag()
        self.git("commit", "--allow-empty", "--quiet", "-m", "Another commit")
        with self.assertRaisesRegex(ValueError, "checked-out commit"):
            RELEASE.release_metadata(self.repo, "v1.11.1")

    def test_accepts_annotated_release_and_preserves_multiline_notes(self):
        notes = "Release notes\n\nLiteral $(do-not-execute), % and Unicode: HQ → fastest."
        self.tag(notes)
        result = RELEASE.release_metadata(self.repo, "v1.11.1")
        self.assertEqual("1.11.1", result["version_number"])
        self.assertEqual(notes, result["changelog"])
        output = self.repo / "outputs"
        RELEASE.write_outputs(result, output)
        self.assertIn(notes, output.read_text())

    def test_a_beta_needs_no_commit_and_takes_its_version_from_the_tag(self):
        self.git("tag", "-a", "v1.11.1-beta.2", "-m", "What is ready so far")
        libs = Path("build/libs")
        for version in ("1.11.1", "1.11.1-beta.2"):
            self.jar(version, name="sequoia-1.11.1-beta.2.jar")
            self.jar(version, name="sequoia26-1.11.1-beta.2.jar", minecraft=">=26.4 <=26.4.1")
            if version == "1.11.1":
                with self.assertRaisesRegex(ValueError, "packaged Sequoia version"):
                    RELEASE.release_metadata(self.repo, "v1.11.1-beta.2", libs)
        result = RELEASE.release_metadata(self.repo, "v1.11.1-beta.2", libs)
        self.assertEqual("1.11.1-beta.2", result["version_number"])
        self.assertEqual("beta", result["version_type"])
        self.assertEqual("What is ready so far", result["changelog"])
        self.assertEqual(["1.11.1-beta.2", "1.11.1-beta.2+mc26.4"], [b.number for b in result["builds"]])
        self.tag()
        self.assertEqual("release", RELEASE.release_metadata(self.repo, "v1.11.1")["version_type"])

    def test_rejects_a_beta_of_another_version(self):
        self.git("tag", "-a", "v1.12.0-beta.1", "-m", "Notes")
        with self.assertRaisesRegex(ValueError, "1.12.0 does not match gradle.properties"):
            RELEASE.release_metadata(self.repo, "v1.12.0-beta.1")

    def test_rejects_tags_the_updater_and_the_server_do_not_know(self):
        for tag in ("v1.11.1-beta", "v1.11.1-beta.0", "v1.11.1-beta1", "v1.11.1-beta.1.2", "v1.11.1-rc.1", "v1.11.1+1",
                    "1.11.1", "v1.11"):
            with self.subTest(tag=tag):
                self.git("tag", "-a", tag, "-m", "Notes")
                with self.assertRaisesRegex(ValueError, "Release tags must be"):
                    RELEASE.release_metadata(self.repo, tag)

    def test_explicit_no_release_notes_sentinel_is_supported(self):
        self.tag("[no-release-notes]")
        self.assertEqual("", RELEASE.release_metadata(self.repo, "v1.11.1")["changelog"])

    def test_rejects_packaged_version_or_minecraft_mismatch(self):
        self.tag()
        self.jar(name="sequoia26-1.11.1.jar", minecraft=">=26.4 <=26.4.1")
        for version, minecraft in (("1.10.17", "1.21.11"), ("1.11.1", "1.21.10")):
            self.jar(version, minecraft)
            with self.assertRaisesRegex(ValueError, "packaged"):
                RELEASE.release_metadata(self.repo, "v1.11.1", Path("build/libs"))

    def test_requires_one_matching_jar_per_minecraft_line(self):
        self.tag()
        self.jar()
        libs = Path("build/libs")
        with self.assertRaisesRegex(ValueError, "sequoia26"):
            RELEASE.release_metadata(self.repo, "v1.11.1", libs)
        self.jar(name="sequoia26-1.11.1.jar", minecraft=">=26.4")
        with self.assertRaisesRegex(ValueError, "packaged Minecraft"):
            RELEASE.release_metadata(self.repo, "v1.11.1", libs)
        self.jar(name="sequoia26-1.11.1.jar", minecraft=">=26.4 <=26.4.1")
        self.jar(name="sequoia-1.11.1-sources.jar")
        self.jar(name="sequoia26-1.11.1-sources.jar")
        builds = RELEASE.release_metadata(self.repo, "v1.11.1", libs)["builds"]
        self.assertEqual([("sequoia-1.11.1.jar", "1.11.1", ("1.21.11",)),
                          ("sequoia26-1.11.1.jar", "1.11.1+mc26.4", ("26.4", "26.4.1"))],
                         [(b.jar, b.number, b.games) for b in builds])
        self.jar(name="unexpected.jar")
        with self.assertRaisesRegex(ValueError, "unexpected.jar"):
            RELEASE.release_metadata(self.repo, "v1.11.1", libs)


if __name__ == "__main__":
    unittest.main()
