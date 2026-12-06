package com.kinderman.pudinzinho.ui.floating

import android.text.Spanned
import android.text.style.URLSpan
import android.view.View
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.core.LyricsCredit
import org.junit.Assert.*
import org.junit.Test

class LyricsCreditViewTest {
    @Test fun floatingLyricsKeepBothCreditLinksAndClearThemWithTheDocument() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val view = FloatingLyricsView(instrumentation.targetContext)
            val credit = LyricsCredit("Unison", "https://unison.betterlyrics.org/song/abcDEF123_-",
                "Curator", "https://unison.betterlyrics.org/curator/key-123")
            view.render("Song", "Artist", "Our song", true, credit = credit)
            val label = view.findViewWithTag<TextView>("lyrics-credit")
            assertEquals(View.VISIBLE, label.visibility)
            val text = label.text as Spanned
            assertEquals(listOf(credit.providerUrl, credit.contributorUrl),
                text.getSpans(0, text.length, URLSpan::class.java).map { it.url })
            view.render("Other song", "Artist", "Other lyrics", true)
            assertEquals(View.GONE, label.visibility)
            assertEquals("", label.text.toString())
        }
    }
}
