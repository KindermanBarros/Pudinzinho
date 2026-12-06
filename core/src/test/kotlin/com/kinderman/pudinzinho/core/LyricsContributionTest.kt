package com.kinderman.pudinzinho.core

import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsContributionTest {
    @Test fun plainLyricsAndOptionalTimestampsAreValidatedBeforeReview() {
        assertNull(LyricsContribution("Words", "").problem(10_000))
        assertNull(LyricsContribution("", "[00:01.00]Words\n[00:03.00]").problem(10_000))
        assertNotNull(LyricsContribution("", "").problem(10_000))
        assertNotNull(LyricsContribution("Words", "[00:99.00]broken").problem(10_000))
        assertNotNull(LyricsContribution("Words", "[00:12.00]late").problem(10_000))
        assertNotNull(LyricsContribution("Words", "[00:03.00]b\n[00:01.00]a").problem(10_000))
        assertNotNull(LyricsContribution("Words", "[00:01.00]a\nuntimed").problem(10_000))
    }

    @Test fun syncedOnlyContributionDerivesPlainTextAndKeepsGaps() {
        val draft = LyricsContribution("", "[00:01.00]One\n[00:02.00]\n[00:03.00]Two")
        assertEquals("One\n\nTwo", draft.plainLyrics)
        assertEquals(listOf("One", "", "Two"), draft.document.lines.map { it.text })
        assertEquals("LRCLIB", draft.document.source)
    }
}
