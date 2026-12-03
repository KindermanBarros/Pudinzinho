package com.kinderman.pudinzinho.data

import android.content.SharedPreferences

/** Opt-in snapshots stay on this device and never contain tokens. */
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
}
