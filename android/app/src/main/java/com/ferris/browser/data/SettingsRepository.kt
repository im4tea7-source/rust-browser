package com.ferris.browser.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "ferris_settings")

/** Mirrors rust/src/settings.rs Settings. Defaults match Rust Default. */
data class BrowserSettings(
    val searchTemplate: String = "https://duckduckgo.com/?q=%s",
    val homepage: String = "https://duckduckgo.com",
    val jsEnabled: Boolean = true,
    val desktopUa: Boolean = false,
    val blockerEnabled: Boolean = true,
    val cosmeticHiding: Boolean = true,
    val httpsFirst: Boolean = true,
    val darkMode: String = "system", // system | light | dark
    val accentSeed: String = "ferris",
    val clearHistoryOnExit: Boolean = false,
    val extensionInjection: Boolean = true,
    val themeId: String = "aero-glass",
    val restoreTabs: Boolean = true,
    val easylistEnabled: Boolean = true,
    val reduceMotion: Boolean = false,
    val iconFollowsTheme: Boolean = false,
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val SEARCH = stringPreferencesKey("search_template")
        val HOME = stringPreferencesKey("homepage")
        val JS = booleanPreferencesKey("js_enabled")
        val DESKTOP_UA = booleanPreferencesKey("desktop_ua")
        val BLOCKER = booleanPreferencesKey("blocker_enabled")
        val COSMETIC = booleanPreferencesKey("cosmetic_hiding")
        val HTTPS_FIRST = booleanPreferencesKey("https_first")
        val DARK = stringPreferencesKey("dark_mode")
        val ACCENT = stringPreferencesKey("accent_seed")
        val CLEAR_EXIT = booleanPreferencesKey("clear_history_on_exit")
        val EXT_INJECT = booleanPreferencesKey("extension_injection")
        val THEME = stringPreferencesKey("theme_id")
        val RESTORE_TABS = booleanPreferencesKey("restore_tabs")
        val EASYLIST = booleanPreferencesKey("easylist_enabled")
        val REDUCE_MOTION = booleanPreferencesKey("reduce_motion")
        val ICON_FOLLOWS = booleanPreferencesKey("icon_follows_theme")
    }

    val settings: Flow<BrowserSettings> = context.dataStore.data.map { p ->
        BrowserSettings(
            searchTemplate = p[Keys.SEARCH] ?: "https://duckduckgo.com/?q=%s",
            homepage = p[Keys.HOME] ?: "https://duckduckgo.com",
            jsEnabled = p[Keys.JS] ?: true,
            desktopUa = p[Keys.DESKTOP_UA] ?: false,
            blockerEnabled = p[Keys.BLOCKER] ?: true,
            cosmeticHiding = p[Keys.COSMETIC] ?: true,
            httpsFirst = p[Keys.HTTPS_FIRST] ?: true,
            darkMode = p[Keys.DARK] ?: "system",
            accentSeed = p[Keys.ACCENT] ?: "ferris",
            clearHistoryOnExit = p[Keys.CLEAR_EXIT] ?: false,
            extensionInjection = p[Keys.EXT_INJECT] ?: true,
            themeId = p[Keys.THEME] ?: "aero-glass",
            restoreTabs = p[Keys.RESTORE_TABS] ?: true,
            easylistEnabled = p[Keys.EASYLIST] ?: true,
            reduceMotion = p[Keys.REDUCE_MOTION] ?: false,
            iconFollowsTheme = p[Keys.ICON_FOLLOWS] ?: false,
        )
    }

    suspend fun setSearchTemplate(v: String) = context.dataStore.edit { it[Keys.SEARCH] = v }
    suspend fun setHomepage(v: String) = context.dataStore.edit { it[Keys.HOME] = v }
    suspend fun setJsEnabled(v: Boolean) = context.dataStore.edit { it[Keys.JS] = v }
    suspend fun setDesktopUa(v: Boolean) = context.dataStore.edit { it[Keys.DESKTOP_UA] = v }
    suspend fun setBlocker(v: Boolean) = context.dataStore.edit { it[Keys.BLOCKER] = v }
    suspend fun setCosmetic(v: Boolean) = context.dataStore.edit { it[Keys.COSMETIC] = v }
    suspend fun setHttpsFirst(v: Boolean) = context.dataStore.edit { it[Keys.HTTPS_FIRST] = v }
    suspend fun setDarkMode(v: String) = context.dataStore.edit { it[Keys.DARK] = v }
    suspend fun setAccent(v: String) = context.dataStore.edit { it[Keys.ACCENT] = v }
    suspend fun setClearOnExit(v: Boolean) = context.dataStore.edit { it[Keys.CLEAR_EXIT] = v }
    suspend fun setExtensionInjection(v: Boolean) = context.dataStore.edit { it[Keys.EXT_INJECT] = v }
    suspend fun setTheme(v: String) = context.dataStore.edit { it[Keys.THEME] = v }
    suspend fun setRestoreTabs(v: Boolean) = context.dataStore.edit { it[Keys.RESTORE_TABS] = v }
    suspend fun setEasylist(v: Boolean) = context.dataStore.edit { it[Keys.EASYLIST] = v }
    suspend fun setReduceMotion(v: Boolean) = context.dataStore.edit { it[Keys.REDUCE_MOTION] = v }
    suspend fun setIconFollowsTheme(v: Boolean) = context.dataStore.edit { it[Keys.ICON_FOLLOWS] = v }
}
