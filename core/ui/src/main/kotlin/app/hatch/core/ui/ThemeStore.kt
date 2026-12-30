package app.hatch.core.ui

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Look-and-feel preferences. Nothing sensitive lives here. */
class ThemeStore(context: Context) {
    private val prefs = context.getSharedPreferences("hatch_ui", Context.MODE_PRIVATE)

    private val _theme = MutableStateFlow(ThemeId.parse(prefs.getString(KEY_THEME, null)))
    val theme: StateFlow<ThemeId> = _theme.asStateFlow()

    private val _iconFollowsTheme = MutableStateFlow(prefs.getBoolean(KEY_ICON, false))
    val iconFollowsTheme: StateFlow<Boolean> = _iconFollowsTheme.asStateFlow()

    fun setTheme(id: ThemeId) {
        prefs.edit().putString(KEY_THEME, id.name).apply()
        _theme.value = id
    }

    fun setIconFollowsTheme(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ICON, enabled).apply()
        _iconFollowsTheme.value = enabled
    }

    private companion object {
        const val KEY_THEME = "theme"
        const val KEY_ICON = "icon_follows_theme"
    }
}
