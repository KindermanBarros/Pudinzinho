package com.kinderman.pudinzinho.core

object ArtworkSource {
    /** App Remote image identifiers need a public image URL for Coil/export. */
    fun url(source: String?): String? {
        val value = source?.trim()?.takeIf { it.isNotBlank() && it != "null" } ?: return null
        if (value.startsWith("spotify:image:")) {
            val id = value.removePrefix("spotify:image:")
            return id.takeIf { it.matches(Regex("[A-Fa-f0-9]{40}")) }
                ?.let { "https://i.scdn.co/image/$it" }
        }
        return value.takeIf {
            it.startsWith("https://") || it.startsWith("http://") ||
                it.startsWith("file:///") || it.startsWith("content://")
        }
    }
}

/** Deduplicates SDK cover requests and retries missing covers after a short failure cooldown. */
class ArtworkRequestPolicy {
    private val pending = mutableMapOf<String, Long>()
    private val retryAt = object : LinkedHashMap<String, Long>(32, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?) = size > 32
    }

    fun begin(uri: String, nowMs: Long): Boolean {
        if (pending[uri]?.let { nowMs - it < 10_000 } == true || nowMs < (retryAt[uri] ?: 0L)) return false
        pending[uri] = nowMs
        return true
    }

    fun finish(uri: String, success: Boolean, nowMs: Long) {
        pending.remove(uri)
        if (success) retryAt.remove(uri) else retryAt[uri] = nowMs + 10_000
    }

    fun clear() { pending.clear(); retryAt.clear() }
}
