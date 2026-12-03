package com.kinderman.pudinzinho.core

import org.junit.Assert.assertEquals
import org.junit.Test

class BookSegmenterTest {
    @Test fun preservesParagraphsAndGlobalSentenceIndices() {
        val chapters = BookSegmenter.segment("# Primeiro\n\nOlá! Tudo bem?\n\nSim.\n\n# Segundo\n\nAté logo.")
        assertEquals(listOf("Primeiro", "Segundo"), chapters.map { it.title })
        assertEquals(listOf(2, 1), chapters.first().paragraphs.map { it.sentences.size })
        assertEquals(listOf(0, 1, 2, 3), chapters.flatMap { it.paragraphs }
            .flatMap { it.sentences }.map { it.globalIndex })
    }

    @Test fun retainsAbbreviationsDecimalsAndDialogue() {
        val chapter = BookSegmenter.segment("Dr. Silva pagou 3.50. — Sério? Sim!").single()
        assertEquals(listOf("Dr. Silva pagou 3.50.", "— Sério?", "Sim!"),
            chapter.paragraphs.single().sentences.map { it.text })
    }

    @Test fun emptyTextProducesNoChapters() {
        assertEquals(emptyList<BookChapter>(), BookSegmenter.segment(" \n\n "))
    }

    @Test fun detectsPortugueseAndEnglishBookLanguage() {
        assertEquals("pt-br", BookSegmenter.detectLanguage("Não há distância que apague o coração."))
        assertEquals("en-us", BookSegmenter.detectLanguage("There is no distance that can fade the heart."))
    }
}
