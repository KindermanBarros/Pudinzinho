# Memory catalog

Parent: [PROJECT_CONTEXT](../PROJECT_CONTEXT.md).

The 60 original musga_<id>.jpeg images remain the transcription references. Three lightweight agents inspected IDs 1–20, 21–40 and 41–60 individually. Text and visible line breaks are preserved in catalog.json; accentHex samples the original background. Spotify metadata and official artwork were resolved during preparation, not at app runtime. Art is bundled in memories/art/<id>.jpg.

Fields title and artist preserve the image text. resolvedTitle stores the full Spotify title where the image truncates it (notably ID 9). Original spelling is retained even where the image artist differs from Spotify (ID 21). trackUri, album, durationMs and imageUrl describe the resolved recording. localImagePath is an asset-relative path.

All 60 startMs values correspond to synchronized LRCLIB lines. lyricSourceId identifies the LRCLIB record; timingStatus records the match. Display wrapping may span a single LRC line. ID 45 matches Japanese text to romanized LRC; ID 48 matches the containing lyric line. These notes are stored in timingMatchNote. Timing precision is the source LRC line, not word-level forced alignment.

After the reported Passenger mismatch, the full catalog was audited against complete excerpt continuation and recording durations. Earlier timestamp/line associations and repeated-verse choices required correction. [Timing audit](timing_audit.md) records the reviewed IDs and start times. Original wording remains unchanged where LRCLIB differs from the image. ID 30 starts at the containing LRC line; it includes a short phrase before the displayed words.

Favorites retain SharedPreferences("memories") keys favorite:<id>. Deck order and index survive recreation; reshuffling avoids repeating the last card at the cycle boundary. The card and cover render offline. Starting Spotify playback requires authorization and an available device.

Tapping a card starts playback at its excerpt while remaining on Memories. Opening the lyrics/player is an explicit action through the mini-player.

Web API play includes uris and position_ms together, including device fallback. App Remote does not expose an atomic positioned play API: it confirms play and the requested track URI before seeking, superseding stale requests. Real Spotify playback still requires validation with authorized accounts/devices.
