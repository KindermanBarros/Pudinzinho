package com.kinderman.pudinzinho.data

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Opt-in snapshots contain only track URIs, never OAuth credentials or other profile data. */
class SharedLikesStore(private val preferences: SharedPreferences) {
    fun save(account: String, uris: List<String>) {
        preferences.edit().putStringSet("shared_likes:$account", uris.toSet()).apply()
    }

    fun read(account: String): Set<String>? =
        preferences.getStringSet("shared_likes:$account", null)?.toSet()

    fun clear() {
        val edit = preferences.edit()
        preferences.all.keys.filter { it.startsWith("shared_likes:") }.forEach { edit.remove(it) }
        edit.apply()
    }

    companion object {
        private val trackUri = Regex("spotify:track:[A-Za-z0-9]{22}")
        const val MAX_BYTES = 4 * 1024 * 1024
        private const val MAX_TRACKS = 50_000

        fun encode(owner: String, uris: List<String>): String {
            val unique = uris.distinct()
            require(unique.size <= MAX_TRACKS && unique.all { trackUri.matches(it) }) {
                "A biblioteca contém uma faixa inválida ou excede o limite de exportação."
            }
            return JSONObject().put("format", "pudinzinho-likes-v1")
                .put("owner", owner).put("tracks", JSONArray(unique)).toString()
        }

        /** Owner label is a user-supplied claim in the file, not proof of its authenticity. */
        fun decode(payload: String, expectedOwner: String): List<String> {
            require(payload.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "Arquivo muito grande." }
            val root = JSONObject(payload)
            require(root.optString("format") == "pudinzinho-likes-v1" &&
                root.optString("owner") == expectedOwner) { "Escolha o arquivo de curtidas da outra conta." }
            val entries = root.getJSONArray("tracks")
            require(entries.length() <= MAX_TRACKS) { "Arquivo de curtidas muito grande." }
            return (0 until entries.length()).map { index ->
                entries.getString(index).also { require(trackUri.matches(it)) { "Arquivo de curtidas inválido." } }
            }.distinct()
        }
    }
}
