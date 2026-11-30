package com.kinderman.pudinzinho.data

import com.google.gson.JsonParser
import com.kinderman.pudinzinho.core.MemoryCardEntry

/** Validates the bundled catalog before exposing any memory to the UI. */
object MemoryCatalog {
    fun parse(json: String): List<MemoryCardEntry> {
        val entries = JsonParser.parseString(json).asJsonArray.map { element ->
            val item = element.asJsonObject
            MemoryCardEntry(
                id = item.get("id").asInt,
                title = item.get("title").asString,
                artist = item.get("artist").asString,
                album = item.get("album").asString,
                excerpt = item.get("excerpt").asString,
                trackUri = item.get("trackUri").asString,
                imageUrl = item.get("imageUrl")?.takeUnless { it.isJsonNull }?.asString,
                accentHex = item.get("accentHex").asString,
                startMs = item.get("startMs").asLong,
                durationMs = item.get("durationMs").asLong,
            )
        }
        require(entries.size == 60 && entries.map { it.id }.toSet() == (1..60).toSet()) {
            "Memory catalog must contain all 60 original cards"
        }
        return entries.sortedBy { it.id }
    }
}
