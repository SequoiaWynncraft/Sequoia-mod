# Chat and image previews

Sequoia connects guild chat to the Discord bridge.
Use `/seq ignore <IGN>` and `/seq unignore <IGN>` to hide or restore bridge messages from a Minecraft username.
Clickable world names either switch worlds immediately or put `/switch` in the chat box, depending on Settings.

[Wynntils](../../README.md#install) enables item-encoding-v3 previews in Discord, including item stats, major IDs, crafted details, and mounts.

## Discord emotes

Standard emoji, including flags and skin tones, use images bundled with the mod. They need no download.

Custom Discord emotes in bridged messages show as small images in the line, animated ones included.
Hover an emote to see its name. Copying the line, the narrator and chat filters still read it as `:name:`.
Emote text inside a `code` span stays text, as in Discord. Emotes also show in Wynntils' chat tabs.

**Show Discord emotes** under **Discord chat** is on by default and works without image previews.
The images come from Discord's CDN (`cdn.discordapp.com`), which receives your IP address when an emote loads.
Turn the setting off to show every emote as `:name:` text and queue no more emote downloads. A download already running may still reach Discord in the moment before it is cancelled.
If drawing an emote ever fails, for example because another mod changed chat in a way Sequoia doesn't expect, emotes show as `:name:` until the game restarts.

An emote shows as `:name:` while it loads. Once its image arrives, the messages holding it are laid out again in place, and chat stays where you scrolled it.
It stays `:name:` if Discord no longer has it or its image can't be decoded.
Each emote downloads once per game and is decoded inside the game, by Java's own PNG and GIF readers; no other program starts.
Sequoia keeps up to 256 emote images (32 MiB); past that, one not shown for a while is freed and loads again when a line shows it.
Use `/seqimages clear` to free emote images and try failed ones again; your place in chat stays.

## Image previews

**Show image and GIF previews** is on by default under **Discord chat**. Supported links show **[View Image]** or **[View GIF]**.
Hover to preview, click to enlarge, or shift-click to insert the URL.
Enlarged, turn the mouse wheel to zoom and drag to move. Click or press Escape to close.
The media host receives your IP address when you load a preview. Receiving a link alone does not download the media.
Turn off **Show image and GIF previews** to stop preview requests. Links already in chat then open like any other link.
Updating to the version that made previews the default turns them on once, even if you had them off. Turn them off again the same way.

**Show media links** controls whether media URLs appear in chat.
Keep it on with previews disabled to see plain links. Turn it off to hide media links and media-only messages, while keeping accompanying text and ordinary links.
Hidden media makes no preview requests.

Non-animated PNG, JPEG, and WebP previews show up to 2,048 pixels per side.
GIF, MP4, and animated WebP previews show up to 512, and less for long animations.
**Show a border around previews** frames them like Sequoia's own windows, in your theme's colors. Turn it off to see just the picture.
A preview that failed loads again the next time you hover its link.
Use `/seqimages clear` to clear cached previews and cancel pending downloads.

## Supported sources

Previews accept HTTPS links from Discord, Tenor, Giphy, Imgur, and Klipy.
Klipy's MP4 renditions of GIFs are supported.
FxTwitter support is limited to direct `https://gif.fxtwitter.com/tweet_video/<id>.gif` or `.webp` URLs without query parameters.

The mod rejects other hosts, redirects outside the allowed list, private addresses, bodies above 8 MiB, and downloads over 20 seconds.

Sequoia decodes the media on a background thread in a Java WebAssembly sandbox inside Minecraft.
The decoder has no file or network access. No external program starts when a preview loads.
See [decoder builds](../../native/README.md) for the implementation.
