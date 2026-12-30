package app.hatch.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import app.hatch.core.ui.ThemeId

/** Switches the launcher icon by enabling exactly one activity-alias (see the manifest). */
object LauncherIcons {
    private fun alias(id: ThemeId) = when (id) {
        ThemeId.PHOSPHOR -> "app.hatch.LauncherPhosphor"
        ThemeId.ICE -> "app.hatch.LauncherIce"
        ThemeId.SYNTHWAVE -> "app.hatch.LauncherSynthwave"
        ThemeId.AMBER -> "app.hatch.LauncherAmber"
    }

    fun current(context: Context): ThemeId =
        ThemeId.entries.firstOrNull { isEnabled(context, it) } ?: ThemeId.DEFAULT

    /** Enables [target] first, then disables the rest, so a launcher entry always exists. */
    fun apply(context: Context, target: ThemeId) {
        if (current(context) == target && ThemeId.entries.count { isEnabled(context, it) } == 1) return
        set(context, target, true)
        ThemeId.entries.filter { it != target }.forEach { set(context, it, false) }
    }

    private fun isEnabled(context: Context, id: ThemeId): Boolean {
        val state = context.packageManager.getComponentEnabledSetting(ComponentName(context.packageName, alias(id)))
        return when (state) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> id == ThemeId.DEFAULT // manifest default
            else -> false
        }
    }

    private fun set(context: Context, id: ThemeId, enabled: Boolean) {
        context.packageManager.setComponentEnabledSetting(
            ComponentName(context.packageName, alias(id)),
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
    }
}
