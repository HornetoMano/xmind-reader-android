package br.felipe.xmindreader.prefs

import android.content.Context
import android.content.SharedPreferences

/** User-selectable app theme. */
enum class ThemeMode(val label: String) {
    SYSTEM("Sistema"),
    LIGHT("Claro"),
    DARK("Escuro"),
}

/** How the current mind map is shown. */
enum class ViewMode {
    LIST,
    MAP,
}

/**
 * Tiny SharedPreferences-backed store for user preferences:
 * theme, last view mode, and update-check bookkeeping.
 * (No DataStore dependency needed for three scalars.)
 */
object AppPreferences {

    private const val PREFS_NAME = "xmind_reader_preferences"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_VIEW_MODE = "view_mode"
    private const val KEY_AUTO_CHECK_UPDATES = "auto_check_updates"
    private const val KEY_LAST_UPDATE_CHECK = "last_update_check_at"

    /** Re-check GitHub at most once a day, automatically. */
    const val AUTO_CHECK_INTERVAL_MS: Long = 24L * 60 * 60 * 1000

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadThemeMode(context: Context): ThemeMode =
        runCatching { ThemeMode.valueOf(prefs(context).getString(KEY_THEME_MODE, null).orEmpty()) }
            .getOrDefault(ThemeMode.SYSTEM)

    fun saveThemeMode(context: Context, mode: ThemeMode) {
        prefs(context).edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    fun loadViewMode(context: Context): ViewMode =
        runCatching { ViewMode.valueOf(prefs(context).getString(KEY_VIEW_MODE, null).orEmpty()) }
            .getOrDefault(ViewMode.LIST)

    fun saveViewMode(context: Context, mode: ViewMode) {
        prefs(context).edit().putString(KEY_VIEW_MODE, mode.name).apply()
    }

    fun isAutoCheckEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_CHECK_UPDATES, true)

    fun setAutoCheckEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_CHECK_UPDATES, enabled).apply()
    }

    fun lastUpdateCheckAt(context: Context): Long =
        prefs(context).getLong(KEY_LAST_UPDATE_CHECK, 0L)

    fun saveLastUpdateCheck(context: Context, atMillis: Long = System.currentTimeMillis()) {
        prefs(context).edit().putLong(KEY_LAST_UPDATE_CHECK, atMillis).apply()
    }

    fun shouldAutoCheck(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
        intervalMillis: Long = AUTO_CHECK_INTERVAL_MS,
    ): Boolean =
        isAutoCheckEnabled(context) && nowMillis - lastUpdateCheckAt(context) >= intervalMillis
}
