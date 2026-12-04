package com.kinderman.pudinzinho.data.memories

import org.junit.Assert.assertEquals
import org.junit.Test

class MemoryCatalogTest {
    @Test fun passengerStartsAtTheVerseThatContinuesIntoDropTheseDown() {
        val json = java.io.File("src/main/assets/memories/catalog.json").readText()
        val passenger = MemoryCatalog.parse(json).single { it.id == 39 }
        assertEquals(152890L, passenger.startMs)
    }

    @Test fun auditedExcerptsUseTheirMatchingLrcLineRatherThanEarlierLines() {
        val json = java.io.File("src/main/assets/memories/catalog.json").readText()
        val entries = MemoryCatalog.parse(json).associateBy { it.id }
        val verifiedStarts = mapOf(5 to 79880L, 16 to 81490L, 22 to 65490L, 42 to 26740L)
        verifiedStarts.forEach { (id, expected) ->
            assertEquals("Wrong LRC occurrence for memory $id", expected, entries.getValue(id).startMs)
        }
    }
    @Test fun bundledCatalogAndArtworkAreComplete() {
        val assets = java.io.File("src/main/assets")
        val entries = MemoryCatalog.parse(java.io.File(assets, "memories/catalog.json").readText())
        entries.forEach { entry ->
            org.junit.Assert.assertTrue(java.io.File(assets, "memories/art/${entry.id}.jpg").length() > 0)
        }
    }
    @Test(expected = IllegalArgumentException::class)
    fun rejectsIncompleteCatalog() { MemoryCatalog.parse("[]") }

    @Test fun readsAllOriginalIdsAndLineBreaks() {
        val catalog = (1..60).joinToString(prefix = "[", postfix = "]") { id ->
            """{"id":$id,"title":"Title","artist":"Artist","album":"Album",
                "excerpt":"Line one\nLine two","trackUri":"spotify:track:6iYCxsk2wgJhex5IUMyZE4",
                "accentHex":"#702219","startMs":1000,"durationMs":2000}"""
        }
        assertEquals((1..60).toList(), MemoryCatalog.parse(catalog).map { it.id })
        assertEquals("Line one\nLine two", MemoryCatalog.parse(catalog).first().excerpt)
    }
}
