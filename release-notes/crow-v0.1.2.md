# Crow 0.1.2

0.1.1 made signing in reach YouTube; 0.1.2 makes the answer readable.

The sync was asking for the right pages and then looking for the wrong thing in the reply. YouTube
sends these lists as `lockupViewModel` now — a shape that names a video by `contentId` and puts the
channel, upload date and duration in metadata rows — while the sync still walked for `videoRenderer`,
the older shape that carries `videoId` and a channel id. Your subscriptions arrived, several hundred
items of them, and the parser found nothing to import, so the app said the account was empty.

The sync now uses the same renderer parser that the channel and search screens already read feeds
with, so both shapes land: subscriptions fill the Subs tab, likes fill Liked videos, history fills
History, and the home feed cache is replaced with the account's own.

Fixes
- Signing in and syncing now imports subscriptions, liked videos, watch history and the home feed.
- An unreadable reply is logged with its byte size and item count, so a future version can be
  diagnosed from a device log instead of a screenshot.

Player
- Captions are a button in the player's quick row now — tap to turn subtitles on or off, and it
  lights up while they are on. It used to be an optional button in the top bar, off unless you
  found the switch.
- The quick row is yours to arrange: Settings → Playback → Player buttons → Quick buttons orders
  comments, captions, chapter, speed and quality by dragging, switches each pill off, and resets to
  the default. Fullscreen stays on the edge, since it is the way out of the row.

Still open
- Comments on a video are not read or posted.
- Local edits are not written back to the account yet; the pull is one-way.

Install over the top of 0.1.1 — same key, so it updates in place.
