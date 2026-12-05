package com.kinderman.pudinzinho.data.preferences

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.kinderman.pudinzinho.core.OverlayBounds
import com.kinderman.pudinzinho.core.LyricsContribution

/** Typed wrapper over app preferences so UI and services do not hardcode preference keys. */
class PreferencesStore(
    val raw: SharedPreferences,
    private val memories: SharedPreferences,
) {
    constructor(context: Context) : this(
        raw = context.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE),
        memories = context.getSharedPreferences(MEMORIES_PREFS, Context.MODE_PRIVATE),
    )

    var darkMode: Boolean
        get() = raw.getBoolean(KEY_DARK, true)
        set(value) {
            raw.edit { putBoolean(KEY_DARK, value) }
        }

    var mediaListenerPrompted: Boolean
        get() = raw.getBoolean("media-listener-prompted", false)
        set(value) {
            raw.edit { putBoolean("media-listener-prompted", value) }
        }

    fun lyricOffsetMs(trackUri: String): Long = raw.getLong("$KEY_OFFSET_PREFIX$trackUri", 0L)

    fun lyricDraft(trackUri: String) = LyricsContribution(
        raw.getString("lyric-draft-plain:$trackUri", "").orEmpty(),
        raw.getString("lyric-draft-synced:$trackUri", "").orEmpty(),
    )

    fun saveLyricDraft(trackUri: String, draft: LyricsContribution) {
        raw.edit {
            putString("lyric-draft-plain:$trackUri", draft.plain)
            putString("lyric-draft-synced:$trackUri", draft.synced)
        }
    }

    fun setLyricOffsetMs(trackUri: String, offsetMs: Long) {
        raw.edit { putLong("$KEY_OFFSET_PREFIX$trackUri", offsetMs) }
    }

    fun isMemoryFavorite(id: Int): Boolean = memories.getBoolean("$KEY_FAVORITE_PREFIX$id", false)

    fun setMemoryFavorite(id: Int, favorite: Boolean) {
        memories.edit { putBoolean("$KEY_FAVORITE_PREFIX$id", favorite) }
    }

    fun readFloatingBounds(defaultBounds: OverlayBounds): OverlayBounds = OverlayBounds(
        x = raw.getInt(KEY_FLOATING_X, defaultBounds.x),
        y = raw.getInt(KEY_FLOATING_Y, defaultBounds.y),
        width = raw.getInt(KEY_FLOATING_WIDTH, defaultBounds.width),
        height = raw.getInt(KEY_FLOATING_HEIGHT, defaultBounds.height),
    )

    fun readFloatingBubbleBounds(defaultX: Int, defaultY: Int, size: Int): OverlayBounds = OverlayBounds(
        x = raw.getInt(KEY_FLOATING_BUBBLE_X, defaultX),
        y = raw.getInt(KEY_FLOATING_BUBBLE_Y, defaultY),
        width = size,
        height = size,
    )

    fun isFloatingFullLyrics(): Boolean = raw.getBoolean(KEY_FLOATING_FULL, false)

    fun saveFloatingGeometry(bounds: OverlayBounds, bubbleBounds: OverlayBounds, fullLyrics: Boolean) {
        raw.edit {
            putInt(KEY_FLOATING_X, bounds.x)
            putInt(KEY_FLOATING_Y, bounds.y)
            putInt(KEY_FLOATING_WIDTH, bounds.width)
            putInt(KEY_FLOATING_HEIGHT, bounds.height)
            putInt(KEY_FLOATING_BUBBLE_X, bubbleBounds.x)
            putInt(KEY_FLOATING_BUBBLE_Y, bubbleBounds.y)
            putBoolean(KEY_FLOATING_FULL, fullLyrics)
        }
    }

    companion object {
        const val APP_PREFS = "pudinzinho_preferences"
        const val MEMORIES_PREFS = "memories"
        private const val KEY_DARK = "dark"
        private const val KEY_OFFSET_PREFIX = "offset:"
        private const val KEY_FAVORITE_PREFIX = "favorite:"
        private const val KEY_FLOATING_X = "floating_x"
        private const val KEY_FLOATING_Y = "floating_y"
        private const val KEY_FLOATING_WIDTH = "floating_width"
        private const val KEY_FLOATING_HEIGHT = "floating_height"
        private const val KEY_FLOATING_BUBBLE_X = "floating_bubble_x"
        private const val KEY_FLOATING_BUBBLE_Y = "floating_bubble_y"
        private const val KEY_FLOATING_FULL = "floating_full"
    }
}
