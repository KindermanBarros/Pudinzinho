# Lyric sources and real word timing

Parent: [PROJECT_CONTEXT](../PROJECT_CONTEXT.md).

## Lookup order

1. `UnisonProvider`: public `GET https://unison.betterlyrics.org/lyrics?spotify=<trackId>`, no Spotify authorization headers/cookies or API key. Accept only `success: true`, `format: ttml`, `syncType: richsync`, valid word timing and linked provider/submitter metadata. Reject `linked_video` matches, which can use a different recording.
2. `LrclibProvider`: existing metadata lookup. When `hasWordSync` is true, parse `lyricsfile` YAML first. If unavailable/invalid, retain `syncedLyrics` LRC and `plainLyrics` fallback.
3. Existing lyrics.ovh plain-text provider.

Unison has a five-second overall budget, four-second per-call timeout and one retry for a 503 with short `Retry-After`; 404, rate limits, unsupported data or failed requests fall through. External cancellation is preserved. The existing 32-entry/hour repository cache avoids repeat downloads; ETag refresh can be added later without a second cache now.

## Formats and rendering

- `LyricWordSpan.endMs` and `LyricLine.endMs` preserve explicit source ends. TTML syllable spacing is retained, including text between adjacent spans. TTML clock times and parent-relative offset units are supported; frames/ticks and unsupported timing fail safely to the next provider.
- `TtmlParser` handles nested lead-vocal syllables. Background-vocal, translation and romanization annotations are omitted from the primary text; simultaneous independent voice animation is outside this renderer's scope. Overlapping verse ends remain intact.
- `LyricsfileParser` uses SnakeYAML SafeConstructor, exact version `1.0`, bounded codepoints/depth/aliases, duplicate-key rejection and validated integer times/text ranges. Supplied words must reconstruct the line text. The draft's unresolved nonzero `metadata.offset_ms` is not guessed; invalid YAML falls back to legacy LRC.
- Word ends are optional in Lyricsfile: missing ends remain absent and use the next supplied timestamp or verse end for display. No invented end is saved. A payload flag alone never creates word timing without valid parsed spans.
- Only supplied word/syllable timing drives progressive fill. Line-only lyrics highlight whole lines at their timestamps and show “Por verso”; rich lyrics show “Por palavra”. The previous fixed/learned vocal-cadence interpolation has been removed.
- Explicit verse ends create blank rows for instrumental gaps/outros, and explicit word ends hold fill during intra-line pauses. Unknown vocal endings and output latency still cannot be measured from metadata alone.

## Attribution and data flow

Unison requires linked `Lyrics from Unison` and submitter credits. The player footer and floating view include both links. Exported cards carry names/URLs, and share captions retain clickable source/curator links. Video/key identifiers are validated and URLs are constructed under the fixed Unison host.

Settings discloses that Unison receives the Spotify track ID and fallback providers receive song metadata. No new Android permission is added. Parsers run off the main thread; lyric responses are byte-bounded, TTML rejects DTD/entities, and YAML never instantiates arbitrary custom objects.

## Research and evidence

- [Unison API and attribution](https://docs.betterlyrics.org/unison), [TTML response contract](https://docs.betterlyrics.org/docs/response-format).
- [LRCLIB API](https://lrclib.net/docs), [Lyricsfile draft](https://github.com/tranxuanthang/lyricsfile/blob/main/SPECIFICATION.md).
- [syncedlyrics](https://github.com/moehmeni/syncedlyrics) is an upstream-provider orchestrator. Its Musixmatch enhanced path converts richsync data into word starts; no Python runtime or source was copied into this app.
- Live public payload probes on 2026-12-04 parsed 102 spans from the documented Unison sample and 210 spans from LRCLIB record 16232. One sampled Spotify-ID lookup returned 404, confirming that coverage is incomplete; fixture tests cover Spotify-ID success and fallback deterministically. Live lyric bodies remain in ignored scratch files rather than committed test fixtures.
