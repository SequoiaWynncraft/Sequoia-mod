# Sequoia's chat notices

Sequoia's own chat lines (connection, party finder, guild tools and the rest) share the
look of Discord lines: a mark on the guild column, then a bar down the block.

```
[tree, topic colour] Topic message text …
[bar, topic colour] next notice of the same topic …
```

## Topics

| Topic | Colour | What it covers |
|---|---|---|
| Connection | `#B083FF` | Signing in, the socket, the account and what it may do; `/seq connected`, `/seq status`, `/seq logout` |
| Update | `#E8A33D` | The mod is out of date |
| Party | `#FFFF55` | The party finder and every `/seq p` reply |
| Guild | `#55FFFF` | Rewards, treasury, storage, war planner, war bounds, missed wars, ally raids, requests |
| World | `#55FF55` | Bombs and world events |
| Chat | `#8198E9` | The bridge ignore list, `/seqimages preview`, guild chat sent from the queue |
| Debug | `#AAAAAA` | `/seq map`, `/seq badges`, `/seq ranks` and the map's download log |

A command's reply takes its command's topic. An error is a tone, not a topic.

## Tones

- **Normal**: grey text.
- **Error**: red text, as Wynncraft's own error lines are.

Warnings, successes and prompts are normal.

## Blocks

- The first notice of a block opens with the tree mark and the topic word, both in the
  topic colour. Hovering either shows `Sequoia · Topic`.
- The next notice of the same topic goes under the bar, with no topic word and the text
  right after the bar, so it starts at the same column as a notice's later lines and its
  wrapped rows.
- Any other line ends the block: another topic, a Discord or relayed guild line, or any
  other chat. The next notice opens a new block.
- Text with line breaks becomes one chat line per line. A prompt's buttons are the
  notice's next line. A notice's later lines start with the bar and the text right after it.
- Rows that chat wraps get the topic's bar, with the text right after it.
- Every line starts with its topic's zero-advance mark (`seq:notice`, F8E1 to F8E7), never
  with Wynncraft's guild marker. The mark keeps the rail and the block when another mod
  copies the line, and keeps Wynntils from filing a notice into its guild tab.

## Adding a notice

Pick the topic and the tone, then show it:

```java
NoticeLines.show(NoticeTopic.PARTY.error("You cannot kick the party leader."));
NoticeLines.show(NoticeTopic.WORLD.normal("Share Loot bombs with Tester?").then(buttons));
```

`NoticeLines.show` works from any thread; whether the notice opens a block or continues
one is decided on the game thread. A class that is tested without a game takes a
`Consumer<Notice>` and is given `NoticeLines::show`.

The code is `chat/NoticeTopic`, `chat/Notice` and `chat/NoticeLines`. The tests are
`NoticeLinesTest` and the notice cases in `src/test/resources/chat/chat-lines.txt`.
