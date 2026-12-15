package app.betterweather.settings

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import app.betterweather.R

/** The three launcher icons. Each is an activity-alias in the manifest; exactly one is enabled. */
object AppIcon {
    data class Choice(val key: String, val label: String, val alias: String, val foreground: Int)

    val CHOICES = listOf(
        Choice("lines", "Lines", ".LauncherLines", R.drawable.ic_icon_lines),
        Choice("sun", "Sun & cloud", ".LauncherSun", R.drawable.ic_icon_sun),
        Choice("ring", "Agree ring", ".LauncherRing", R.drawable.ic_icon_ring),
    )

    /** Turns on the picked icon's launcher entry and turns the others off. */
    fun apply(context: Context, key: String) {
        val pm = context.packageManager
        val pick = CHOICES.firstOrNull { it.key == key } ?: CHOICES.first()
        // Enable first, so the app never has zero launcher entries.
        (listOf(pick) + CHOICES.filter { it != pick }).forEach { c ->
            val state = if (c == pick) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            runCatching {
                pm.setComponentEnabledSetting(ComponentName(context.packageName, "app.betterweather" + c.alias), state, PackageManager.DONT_KILL_APP)
            }
        }
    }
}
