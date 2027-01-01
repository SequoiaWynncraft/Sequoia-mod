import io
import json
from pathlib import Path
import sys
import unittest
from unittest.mock import patch
import urllib.error

sys.path.insert(0, str(Path(__file__).parents[1] / "scripts"))
import discord_release as DISCORD

URL = "https://example.test/notes"


def release(tag, body):
    return {"tag_name": tag, "html_url": URL, "body": body, "published_at": "2027-01-01T20:18:13Z", "draft": False}


class DiscordReleaseTest(unittest.TestCase):
    def test_a_beta_shows_its_title_once_and_says_how_to_get_it(self):
        embed = DISCORD.message(release("v1.32.0-beta.2", "## Sequoia 1.32.0\r\n\r\nSmoother.\r\n\r\n### Added\r\n\r\n- Stickers."))["embeds"][0]
        self.assertEqual("Sequoia 1.32.0 beta 2", embed["title"])
        self.assertEqual("Smoother.\n\n**Added**\n\n- Stickers.", embed["description"])
        self.assertEqual(["Get betas in game", "Download"], [field["name"] for field in embed["fields"]])

    def test_long_notes_end_on_a_whole_line_and_link_to_the_rest(self):
        text = DISCORD.message(release("v1.32.0", "\n".join(f"- Change number {i}." for i in range(400))))["embeds"][0]["description"]
        self.assertLessEqual(len(text), DISCORD.LIMIT)
        self.assertRegex(text, r"- Change number \d+\.\n\n\[Full release notes\]\(" + URL + r"\)$")

    def test_it_tries_again_when_discord_is_busy_and_never_shows_the_webhook(self):
        def answer(code):
            return urllib.error.HTTPError("https://discord.test/secret", code, "", {}, io.BytesIO())
        waits = []
        with patch("urllib.request.urlopen", side_effect=[answer(429), answer(503), OSError(), io.BytesIO()]) as sent:
            DISCORD.post("https://discord.test/secret", {"a": 1}, waits.append)
        self.assertEqual([1, 2, 4], waits)
        self.assertEqual({"a": 1}, json.loads(sent.call_args.args[0].data))
        self.assertEqual("https://discord.test/secret?wait=true", sent.call_args.args[0].full_url)
        with patch("urllib.request.urlopen", side_effect=answer(404)), self.assertRaises(ValueError) as refused:
            DISCORD.post("https://discord.test/secret", {}, waits.append)
        self.assertNotIn("secret", str(refused.exception))


if __name__ == "__main__":
    unittest.main()
