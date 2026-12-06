# Eight-track timing audit

Parent: [PROJECT_CONTEXT](../PROJECT_CONTEXT.md). Rules: [Source flow](lyrics_sources.md).

Captured 2026-12-05 00:52 America/La_Paz; replayed through production providers/parsers and timeline on emulator after fixes. Original studio recordings; Spotify embed metadata supplied exact duration. Raw responses and temporary harness stay in ignored `.scratch/lyrics_audit`, outside application/test assets in normal builds.

| Recording | Spotify track ID | Duration ms | Unison | LRCLIB | M-Provider | NetEase fallback | Selected |
|---|---|---:|---|---|---|---|---|
| My Immortal — Evanescence | 1C0vXECyJHUeqOo2Etvrr2 | 262533 | 404 | Line | Word, 464 segments | Not needed | Word, M-Provider |
| Lithium — Evanescence | 5YaLFRpqpUzgLLDcukNn0H | 224106 | 404 | Line | No word timing | Line | Line, LRCLIB |
| Going Under — Evanescence | 3UygY7qW2cvG9Llkay6i1i | 214946 | 404 | Line | Line only, rejected | Word, 179 spans | Word, NetEase |
| Black — Pearl Jam | 5Xak5fmy089t0FYmh3VJiY | 342653 | 404 | Line | Word, 610 segments | Not needed | Word, M-Provider |
| Too Sad — Ex:Re | 7ykoMxLreMQ5pmIHV9hVmP | 327540 | 404 | Plain | Word, 391 segments | Not needed | Word, M-Provider |
| Sweater Weather — The Neighbourhood | 2QjOHCTQ1Jl3zawyYOpxh6 | 240400 | Timing rejected | Word, 348 spans | Word, 645 segments | Not needed | Word, LRCLIB |
| Blue Hair — TV Girl | 39sDitIeCMrVX2QyXHY46t | 217000 | 404 | Word, 158 spans | Word, 292 segments | Not needed | Word, LRCLIB |
| Falsa Valsa — Adorável Clichê | 6t7RyfzXe6kEk2t2N7Adcn | 213250 | 404 | Line | Line only, rejected | No lyrics | Line, LRCLIB |

All returned documents had valid character ranges and word starts within line bounds. Accepted vocals stayed within recording duration plus the existing two-second allowance; progressive fill was verified between supplied word starts. Counts represent source segments, including whitespace, rather than linguistic word counts. [Inspected player capture](../DesignSystem/Screenshots/lyrics_word_audit.png).

Sweater Weather's Unison TTML parsed, but its last vocal end was 242962 ms: 562 ms beyond the existing allowance. The guard remains intact; alternate valid word timing was selected.

LRCLIB's unquoted `no`/`off` scalars were interpreted as booleans by YAML 1.1 and rejected. YAML 1.2 boolean resolution fixes these real payloads while retaining safe construction and all bounds. Selection now prioritizes word sync, line sync, then plain lyrics, preserving provider order within each tier and usable fallbacks on later misses/errors.

Search also exposed live/remastered/cover alternatives for Lithium and Going Under; they were not substituted for the requested studio recordings. This audit verifies supplied timing and rendering, not alignment against listened audio. Provider availability can change.
