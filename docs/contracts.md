# Server contracts

## Game WebSocket

Update the fixture in [sequoia-backend](https://github.com/SequoiaWynncraft/sequoia-backend)
first. Copy it to `src/test/resources/contracts/game-websocket-v1.json`, run both repositories'
contract tests and compare the copies with the backend's `scripts/check-websocket-contracts.py`.
Each CI run checks only its own copy. See the backend's `docs/game-websocket-contract.md`.

- Guild chat allows 400 Java UTF-16 units after `String.trim()`.
- Everyone reporting a `guild_raid_announcement` sends the same guild roster in `usernames`
  and the same rewards. Only a participant on that roster may add `party_usernames` (including
  allies) together with `completion_title` (whether they saw the completion title). Optional
  `gambit_counts` covers any subset of that party. Observers omit all three fields.
- `guild_join` reports `NAME has joined the guild, say hello!` so the bridge can post the join and carry
  the new member's first lines before Wynncraft's roster shows them. It goes out only when `authenticated`
  says `guild_join_supported`, and it skips the shared send throttle so a line in the same tick still goes.
- `war_state` is the only source of war queues, guild war state and planner access. `LiveWarState`
  holds the last one and says whether it is current, outdated or denied. Anything that acts on a
  queue reads `current()`. Only the queue HUD shows an outdated one, in grey. Do not add a poll.
  The server says `war_state_unavailable` when it has had nothing fresh for 15 seconds, which outdates
  the state. Any other refusal, also of the connection or the sign-in, drops it.

## Leaf API

Copy `contracts/leaf-api-v1.json` from [sequoia-leaf](https://github.com/SequoiaWynncraft/sequoia-leaf)
to `src/test/resources/contracts/` and run `mise run test`. Leaf tests the fixture against its
actual routes. Recent events arrive oldest first. Reversing that order in a mock once hid a bug
that showed day-old events.

## Guild rank observations

Resolve the actor and target independently. Only unambiguous hover or insertion metadata and
an explicit “You” establish identity. Keep unresolved display names as nicknames.

1. Look for `[GuildRank] Backend supports rank tracking`. Reconnect after a rollout to pick up
   `guild_rank_tracking_supported` from the authentication response.
2. Match `Sent observation id=...` to `Backend recorded observation id=...`. On the main Wynncraft
   server, the mod retries every five seconds for the observing account. It holds the latest 100
   reports for up to ten minutes in memory. Restarting loses them. The guild API is the fallback.
3. Acknowledgement confirms a database write. Same-rank assignments stay silent. For a missing
   Discord promotion or demotion, check `DISCORD_MEMBERSHIP_CHANGE_LOG_CHANNEL_ID`, bot access and
   backend `Rank event ... delivery failed` warnings. See the backend's `docs/guild-rank-tracking.md`.

## Achievement announcements

Progress refreshes on connection, six seconds after a local raid and every five minutes.
Eligible members POST to record progress and receive authorized messages. Other clients and
POST failures with status 404 or 405 use read-only GET. The backend deduplicates awards across
clients and reconnects, and posts to Campfire after saving.

The mod sends messages through `/g` three seconds apart after checking the account, session,
connection and Sequoia membership on the main Wynncraft server. The guild bridge relays
these messages to Discord. A lost response or disconnect can leave Campfire as the only announcement.

**Announce your new badges in guild chat** is off by default. While it is off this client uses GET
and sends nothing, including messages already queued. Other clients and Campfire posts are independent. Turning it back on resumes
reporting at the next refresh.
