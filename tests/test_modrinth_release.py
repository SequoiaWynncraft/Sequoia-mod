import email.parser
import email.policy
import hashlib
import importlib.util
import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch


SCRIPTS = Path(__file__).parents[1] / "scripts"
sys.path.insert(0, str(SCRIPTS))
SPEC = importlib.util.spec_from_file_location("modrinth_release", SCRIPTS / "modrinth_release.py")
MODRINTH = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODRINTH)


def sha512(data):
    return hashlib.sha512(data).hexdigest()


class FakeModrinth:
    def __init__(self, versions=None):
        self.versions = dict(versions or {})
        self.calls = []
        self.created = []

    def __call__(self, method, path, token=None, body=None, content_type=None):
        self.calls.append((method, path, token))
        if (method, path) == ("GET", "/project/sequoia"):
            return {"id": "PROJECT"}
        if (method, path) == ("GET", "/project/PROJECT/version"):
            return [{"id": "id-" + number, "version_number": number} for number in self.versions]
        if (method, path) == ("POST", "/version"):
            parts = parse(body, content_type)
            data = json.loads(parts["data"])
            self.created.append(data)
            self.versions[data["version_number"]] = (data["game_versions"], sha512(parts["primary"]), sha512(parts["source"]))
            return {"id": "id-" + data["version_number"]}
        if method == "GET" and path.startswith("/version/id-"):
            games, jar, source = self.versions[path.removeprefix("/version/id-")]
            return {"game_versions": games, "files": [
                {"primary": True, "hashes": {"sha512": jar}},
                {"primary": False, "hashes": {"sha512": source}}]}
        raise AssertionError(f"unexpected call {method} {path}")


def parse(body, content_type):
    message = email.parser.BytesParser(policy=email.policy.HTTP).parsebytes(
        f"Content-Type: {content_type}\r\n\r\n".encode() + body)
    return {part.get_param("name", header="content-disposition"): part.get_payload(decode=True)
            for part in message.iter_parts()}


class ModrinthReleaseTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.directory = Path(temp.name)
        self.jar = self.directory / "sequoia-1.12.0.jar"
        self.jar.write_bytes(b"jar")
        (self.directory / "sequoia-images-native-source.zip").write_bytes(b"source")
        (self.directory / "sequoia26-1.12.0.jar").write_bytes(b"modern")
        build = MODRINTH.release_metadata.Build
        self.metadata = {"version_number": "1.12.0", "version_type": "release", "changelog": "Notes",
                         "builds": (build(self.jar.name, "1.12.0", ("1.21.11",)),
                                    build("sequoia26-1.12.0.jar", "1.12.0+mc26.4", ("26.4", "26.4.1")))}
        patch.object(MODRINTH.release_metadata, "release_metadata", return_value=self.metadata).start()
        patch.dict("os.environ", {"MODRINTH_TOKEN": "secret"}).start()
        self.addCleanup(patch.stopall)

    def publish(self, fake, tag="v1.12.0"):
        with patch.object(MODRINTH, "call", fake):
            MODRINTH.publish(tag, self.directory)

    def test_check_needs_the_token_before_anything_is_published(self):
        fake = FakeModrinth()
        with patch.dict("os.environ", {"MODRINTH_TOKEN": ""}), patch.object(MODRINTH, "call", fake):
            with self.assertRaisesRegex(ValueError, "MODRINTH_TOKEN"):
                MODRINTH.check()
        self.assertEqual([], fake.calls)
        with patch.object(MODRINTH, "call", fake):
            MODRINTH.check()

    def test_each_modrinth_version_has_the_correct_primary_jar_and_source(self):
        fake = FakeModrinth()
        self.publish(fake)
        self.assertEqual({"1.12.0": (["1.21.11"], sha512(b"jar"), sha512(b"source")),
                          "1.12.0+mc26.4": (["26.4", "26.4.1"], sha512(b"modern"), sha512(b"source"))},
                         fake.versions)
        for data in fake.created:
            self.assertEqual("PROJECT", data["project_id"])
            self.assertEqual("Notes", data["changelog"])
            self.assertEqual(["fabric"], data["loaders"])
            self.assertEqual(["primary", "source"], data["file_parts"])
            self.assertEqual("primary", data["primary_file"])
            self.assertEqual("listed", data["status"])
        self.assertEqual([("POST", "/version", "secret")] * 2, [c for c in fake.calls if c[0] == "POST"])
        self.assertTrue(all(c[2] is None for c in fake.calls if c[0] == "GET"), "reads send no token")

    def test_a_beta_goes_to_the_beta_channel_and_is_not_featured(self):
        full = FakeModrinth()
        self.publish(full)
        self.assertEqual([("release", True)] * 2, [(v["version_type"], v["featured"]) for v in full.created])
        self.metadata["version_type"] = "beta"
        beta = FakeModrinth()
        self.publish(beta, "v1.12.0-beta.1")
        self.assertEqual([("beta", False)] * 2, [(v["version_type"], v["featured"]) for v in beta.created])

    def test_a_partial_publish_resumes_and_a_complete_one_only_verifies(self):
        fake = FakeModrinth({"1.12.0": (["1.21.11"], sha512(b"jar"), sha512(b"source"))})
        self.publish(fake)
        self.publish(fake)
        self.assertEqual(["1.12.0+mc26.4"], [v["version_number"] for v in fake.created])

    def test_a_version_holding_other_files_fails(self):
        fake = FakeModrinth({"1.12.0": (["1.21.11"], sha512(b"jar"), sha512(b"other source"))})
        with self.assertRaisesRegex(ValueError, "does not hold sequoia-images-native-source.zip"):
            self.publish(fake)

    def test_a_wrong_primary_or_minecraft_line_fails(self):
        for games, jar, source in [(["26.4"], b"jar", b"source"), (["1.21.11"], b"source", b"jar")]:
            fake = FakeModrinth({"1.12.0": (games, sha512(jar), sha512(source))})
            with self.assertRaises(ValueError):
                self.publish(fake)


if __name__ == "__main__":
    unittest.main()
