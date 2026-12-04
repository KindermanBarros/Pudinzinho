package com.kinderman.pudinzinho.data.memories

import android.content.Context
import com.kinderman.pudinzinho.core.MemoryCardEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class MemoryCatalogItem(
    val id: Int,
    val title: String,
    val artist: String,
    val album: String,
    val excerpt: String,
    val trackUri: String,
    val imageUrl: String? = null,
    val accentHex: String,
    val startMs: Long,
    val durationMs: Long,
)

/** Validates the bundled catalog before exposing any memory to the UI. */
object MemoryCatalog {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(raw: String): List<MemoryCardEntry> {
        val entries = json.decodeFromString<List<MemoryCatalogItem>>(raw).map { item ->
            MemoryCardEntry(
                id = item.id,
                title = item.title,
                artist = item.artist,
                album = item.album,
                excerpt = item.excerpt,
                trackUri = item.trackUri,
                imageUrl = item.imageUrl,
                accentHex = item.accentHex,
                startMs = item.startMs,
                durationMs = item.durationMs,
            )
        }
        require(entries.size == 60 && entries.map { it.id }.toSet() == (1..60).toSet()) {
            "Memory catalog must contain all 60 original cards"
        }
        return entries.sortedBy { it.id }
    }
}

/** Caches the bundled 60-card catalog in memory and loads it off the main thread when preloaded. */
class MemoryCatalogRepository(private val context: Context) {
    @Volatile
    private var cached: List<MemoryCardEntry>? = null

    suspend fun load(): List<MemoryCardEntry> = cached ?: withContext(Dispatchers.IO) {
        loadBlocking()
    }

    fun loadBlocking(): List<MemoryCardEntry> = cached ?: synchronized(this) {
        cached ?: context.assets.open("memories/catalog.json").bufferedReader().use {
            MemoryCatalog.parse(it.readText())
        }.also { cached = it }
    }
}
