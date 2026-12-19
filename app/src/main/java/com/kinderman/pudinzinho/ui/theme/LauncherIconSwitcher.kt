package com.kinderman.pudinzinho.ui.theme

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.edit
import androidx.core.graphics.ColorUtils
import com.kinderman.pudinzinho.core.AlbumPalette

internal object LauncherIconSwitcher {
    private const val DEFAULT_ALIAS = ".MainActivityPlum"
    private const val PREFS_NAME = "launcher_icon"
    private const val KEY_LAST_ALIAS = "last_alias"

    private val aliases = listOf(
        DEFAULT_ALIAS,
        ".MainActivityRose",
        ".MainActivityCrimson",
        ".MainActivityCoral",
        ".MainActivityAmber",
        ".MainActivityGold",
        ".MainActivityLime",
        ".MainActivityEmerald",
        ".MainActivityMint",
        ".MainActivityTeal",
        ".MainActivityCyan",
        ".MainActivityCobalt",
        ".MainActivityNavy",
        ".MainActivityIndigo",
        ".MainActivityViolet",
        ".MainActivityCharcoal",
    )

    private var pendingAlias: String? = null
    private var lastAlias: String? = null

    fun update(palette: AlbumPalette) {
        pendingAlias = aliasFor(palette)
    }

    fun applyPending(context: Context) {
        val target = pendingAlias ?: return
        pendingAlias = null
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val persisted = lastAlias ?: prefs.getString(KEY_LAST_ALIAS, null)?.also { lastAlias = it }
        if (target == persisted) return
        val pm = context.packageManager
        val pkg = context.packageName
        val changed = applyAliasChange(
            target = target,
            lastApplied = persisted,
            isEnabled = { alias ->
                runCatching {
                    val state = pm.getComponentEnabledSetting(ComponentName(pkg, "$pkg$alias"))
                    state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
                        (alias == DEFAULT_ALIAS && state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
                }.getOrDefault(false)
            },
            setEnabled = { alias, enabled ->
                pm.setComponentEnabledSetting(
                    ComponentName(pkg, "$pkg$alias"),
                    if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            },
        )
        if (changed) {
            lastAlias = target
            prefs.edit { putString(KEY_LAST_ALIAS, target) }
        }
    }

    internal fun applyAliasChange(
        target: String,
        lastApplied: String?,
        isEnabled: (String) -> Boolean,
        setEnabled: (String, Boolean) -> Unit,
    ): Boolean {
        if (target == lastApplied) return false
        if (!isEnabled(target)) {
            try {
                setEnabled(target, true)
            } catch (_: RuntimeException) {
                return false
            }
        }
        for (alias in aliases) {
            if (alias == target) continue
            if (isEnabled(alias)) {
                try {
                    setEnabled(alias, false)
                } catch (_: RuntimeException) {
                    // Leave remaining aliases untouched if the launcher/PM rejects the change.
                }
            }
        }
        return true
    }

    private fun aliasFor(palette: AlbumPalette): String {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(palette.glow, hsl)
        if (hsl[1] < 0.04f) return ".MainActivityCharcoal"
        val hue = hsl[0]
        return when {
            hue < 12f || hue >= 345f -> ".MainActivityCrimson"
            hue < 28f -> ".MainActivityCoral"
            hue < 44f -> ".MainActivityAmber"
            hue < 62f -> ".MainActivityGold"
            hue < 95f -> ".MainActivityLime"
            hue < 140f -> ".MainActivityEmerald"
            hue < 168f -> ".MainActivityMint"
            hue < 188f -> ".MainActivityTeal"
            hue < 208f -> ".MainActivityCyan"
            hue < 230f -> ".MainActivityCobalt"
            hue < 252f -> ".MainActivityNavy"
            hue < 275f -> ".MainActivityIndigo"
            hue < 305f -> ".MainActivityViolet"
            hue < 325f -> DEFAULT_ALIAS
            else -> ".MainActivityRose"
        }
    }
}
