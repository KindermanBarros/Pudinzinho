package com.kinderman.pudinzinho.ui.theme

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.graphics.ColorUtils
import com.kinderman.pudinzinho.core.AlbumPalette

internal object LauncherIconSwitcher {
    private const val DEFAULT_ALIAS = ".MainActivityPlum"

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

    private var lastAlias: String? = null
    private var pendingAlias: String? = null

    fun update(palette: AlbumPalette) {
        pendingAlias = aliasFor(palette)
    }

    fun applyPending(context: Context) {
        val target = pendingAlias ?: return
        if (target == lastAlias) return
        lastAlias = target
        val pm = context.packageManager
        val pkg = context.packageName
        val targetComponent = ComponentName(pkg, "$pkg$target")
        val targetState = pm.getComponentEnabledSetting(targetComponent)
        val alreadyEnabled = targetState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
            (target == DEFAULT_ALIAS && targetState == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        if (!alreadyEnabled) {
            pm.setComponentEnabledSetting(
                targetComponent,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
        for (alias in aliases) {
            if (alias == target) continue
            val component = ComponentName(pkg, "$pkg$alias")
            val state = pm.getComponentEnabledSetting(component)
            val isEnabled = state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
                (alias == DEFAULT_ALIAS && state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            if (isEnabled) {
                pm.setComponentEnabledSetting(
                    component,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }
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
