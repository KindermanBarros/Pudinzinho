# Lyric sources and real word timing

Parent: [PROJECT_CONTEXT](../PROJECT_CONTEXT.md).

## Lookup order

1. `UnisonProvider`: public `GET https://unison.betterlyrics.org/lyrics?spotify=<trackId>`, no Spotify authorization headers/cookies or API key. Accept only `success: true`, `format: ttml`, `syncType: richsync`, valid word timing and linked provider/submitter metadata. Reject `linked_video` matches, which can use a different recording.
2. `LrclibProvider`: existing metadata lookup. When `hasWordSync` is true, parse `lyricsfile` YAML first. If unavailable/invalid, retain `syncedLyrics` LRC and `plainLyrics` fallback.
3. `M-Provider`: word sync only.
4. `NetEaseProvider`: word-synced YRC, then line-synced LRC.
5. Existing lyrics.ovh plain-text provider.

Select word sync first, then line sync, then plain lyrics; provider order breaks ties within each tier. Keep searching for word sync even after finding line/plain output. If every lookup misses, lyrics are unavailable. An instrumental result stops lookup when no earlier lyrics exist. Cache the selected result; refresh bypasses that cache.


Provider reads run concurrently under six-second per-provider budgets, with selection retaining the listed priority and unused work cancelled. External cancellation is preserved. Word results remain in the 32-entry memory cache for one hour and in a private 32-entry/seven-day cache across restarts. Line/plain results use one-minute memory caching; misses use five minutes. Refresh retries the network while retaining known word timing on failure.

## Formats and rendering

- `LyricWordSpan.endMs` and `LyricLine.endMs` preserve explicit source ends. TTML syllable spacing is retained, including text between adjacent spans. TTML clock times and parent-relative offset units are supported; frames/ticks and unsupported timing fail safely to the next provider.
- `TtmlParser` handles nested lead-vocal syllables. Background-vocal, translation and romanization annotations are omitted from the primary text; simultaneous independent voice animation is outside this renderer's scope. Overlapping verse ends remain intact.
- `LyricsfileParser` uses SnakeYAML SafeConstructor, exact version `1.0`, bounded codepoints/depth/aliases, duplicate-key rejection and validated numeric times/text ranges. YAML 1.2 boolean resolution preserves unquoted words such as `no` and `off` as text. Supplied words must reconstruct the line text. Metadata offsets are applied; invalid YAML falls back to legacy LRC.
- Word ends are optional in Lyricsfile: missing ends remain absent and use the next supplied timestamp or verse end for display. No invented end is saved. A payload flag alone never creates word timing without valid parsed spans.
- Only supplied word/syllable timing drives progressive fill. Line-only lyrics highlight whole lines at their timestamps and show “Por verso”; rich lyrics show “Por palavra”. The previous fixed/learned vocal-cadence interpolation has been removed.
- Explicit verse ends create blank rows for instrumental gaps/outros, and explicit word ends hold fill during intra-line pauses. Unknown vocal endings and output latency still cannot be measured from metadata alone.

Editorial credit labels, attribution bylines, LRC metadata and provider promotional debris are filtered centrally from newly fetched and cached plain/timed lyrics. Whole rows are removed without rewriting retained word offsets. Names, non-Latin scripts and verse/chorus labels alone do not classify a row as a credit. Required source/contributor attribution remains separate from the lyric body.

## Attribution and data flow

Authorized timing upgrades are contributed in background without blocking playback. Firebase atomically reserves each recording and enforces a shared 10-per-UTC-day cap with timestamps and five-minute spacing; unavailable coordination skips publishing. [Publication safeguards](background_contributions.md).

Unison requires linked `Lyrics from Unison` and submitter credits. The player footer and floating view include both links. Exported cards carry names/URLs, and share captions retain clickable source/curator links. Video/key identifiers are validated and URLs are constructed under the fixed Unison host.

Settings discloses that Unison receives the Spotify track ID and fallback providers receive song metadata. No new Android permission is added. Parsers run off the main thread; lyric responses are byte-bounded, TTML rejects DTD/entities, and YAML never instantiates arbitrary custom objects.

## Research and evidence

- [Unison API and attribution](https://docs.betterlyrics.org/unison), [TTML response contract](https://docs.betterlyrics.org/docs/response-format).
- [LRCLIB API](https://lrclib.net/docs), [Lyricsfile draft](https://github.com/tranxuanthang/lyricsfile/blob/main/SPECIFICATION.md).
- Live public payload probes on 2026-12-04 parsed 102 spans from the documented Unison sample and 210 spans from LRCLIB record 16232. One sampled Spotify-ID lookup returned 404, confirming that coverage is incomplete; fixture tests cover Spotify-ID success and fallback deterministically. Live lyric bodies remain in ignored scratch files rather than committed test fixtures.
