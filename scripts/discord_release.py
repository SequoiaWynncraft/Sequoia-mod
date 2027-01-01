"""Usage: discord_release.py TAG"""
import json, os, re, sys, time, urllib.error, urllib.request

from github_release import find_release
from release_metadata import is_beta

LIMIT = 4096


def notes(body, url):
    """The release notes as an embed shows them: no title of their own, bold headings, cut to fit with a link."""
    text = re.sub(r"\A#+ Sequoia \S+\n+", "", body.replace("\r\n", "\n").strip())
    text = re.sub(r"^#+ (.+)$", r"**\1**", text, flags=re.MULTILINE)
    if len(text) <= LIMIT:
        return text
    link = f"\n\n[Full release notes]({url})"
    return text[:LIMIT - len(link)].rsplit("\n", 1)[0].rstrip() + link


def message(release):
    tag, url = release["tag_name"], release["html_url"]
    fields = [{"name": "Download", "value": f"[Modrinth](https://modrinth.com/mod/sequoia) · [GitHub]({url})"}]
    if is_beta(tag):
        fields.insert(0, {"name": "Get betas in game", "value": "Open Updates → Get beta versions."})
    return {"allowed_mentions": {"parse": []}, "embeds": [{
        "title": "Sequoia " + tag[1:].replace("-beta.", " beta "), "url": url, "description": notes(release["body"], url),
        "timestamp": release["published_at"], "color": 0xE0A030 if is_beta(tag) else 0x44AA77, "fields": fields}]}


def post(webhook, body, wait=time.sleep):
    request = urllib.request.Request(webhook + "?wait=true", json.dumps(body).encode(), {
        "Content-Type": "application/json", "User-Agent": "SequoiaWynncraft/sequoia-mod-release-workflow"})
    for attempt in range(6):
        try:
            with urllib.request.urlopen(request, timeout=30):
                return
        except urllib.error.HTTPError as error:
            if error.code != 429 and error.code < 500:
                raise ValueError(f"Discord answered HTTP {error.code}") from None
            reason = f"HTTP {error.code}"
        except OSError as error:
            reason = type(error).__name__
        wait(2 ** attempt)
    raise ValueError(f"Discord did not take the post: {reason}")


def announce(tag):
    webhook = os.environ.get("DISCORD_RELEASES_WEBHOOK", "")
    if not webhook:
        raise ValueError("DISCORD_RELEASES_WEBHOOK is required to announce a release")
    release = find_release(tag)
    if release is None or release["draft"]:
        raise ValueError(f"{tag} is not published")
    post(webhook, message(release))
    print(f"{tag} is announced in Discord")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    try:
        announce(sys.argv[1])
    except ValueError as error:
        sys.exit(f"Announcing failed: {error}")
