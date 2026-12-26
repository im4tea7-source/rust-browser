package com.ferris.browser.engine

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Theme-matched launcher icon (v2.6.0).
 *
 * The manifest ships one `<activity-alias>` per built-in theme, all disabled.
 * When "Match icon to theme" is on we enable the alias for the active theme and
 * disable the rest; the plain `.MainActivity` entry stays enabled as the
 * fallback so the app can never end up without a launchable component.
 *
 * Alias names mirror the theme ids: `aero-glass` -> `.icon.LauncherAeroGlass`.
 */
object LauncherIcon {

    /** theme id -> manifest alias simple class name (no package). */
    private val aliases: Map<String, String> = listOf(
        "aero-glass",
        "dark-aero",
        "windows-xp",
        "windows-vista",
        "windows-98",
        "olderbrother-core",
        "graffiti",
        "wii",
        "xbox-360",
        "xbox-original",
        "ps2",
        "xbox-series-x",
        "cmd",
    ).associateWith { id ->
        "Launcher" + id.split("-").joinToString("") { w ->
            w.replaceFirstChar { c -> c.uppercase() }
        }
    }

    fun aliasFor(themeId: String?): String? = themeId?.let { aliases[it] }

    /**
     * Point the launcher at [themeId]'s icon, or at the default icon when
     * [enabled] is false / the theme is unknown.
     */
    fun apply(context: Context, themeId: String?, enabled: Boolean) {
        val target = if (enabled) aliasFor(themeId) else null
        val pkg = context.packageName
        val all = aliases.values + DEFAULT

        // Keep the default entry enabled only when no theme icon is active.
        setEnabled(context, ComponentName(pkg, ".MainActivity"), target == null)

        all.forEach { simple ->
            setEnabled(context, ComponentName(pkg, "$ALIAS_PKG$simple"), simple == target)
        }

        // Belt and braces: never leave the app unlaunchable.
        ensureLaunchable(context)
    }

    /** If every launcher entry is disabled, re-enable the plain one. */
    fun ensureLaunchable(context: Context) {
        val pkg = context.packageName
        val candidates = listOf(DEFAULT) + aliases.values
        val anyEnabled = candidates.any { simple ->
            runCatching {
                val name = if (simple == DEFAULT) pkg else "$pkg$ALIAS_PKG$simple"
                context.packageManager.getComponentEnabledSetting(ComponentName(pkg, name)) !=
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }.getOrDefault(false)
        }
        if (!anyEnabled) setEnabled(context, ComponentName(pkg, ".MainActivity"), true)
    }

    private fun setEnabled(context: Context, name: ComponentName, enabled: Boolean) {
        runCatching {
            val current = context.packageManager.getComponentEnabledSetting(name)
            val target = if (enabled) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            if (current != target) {
                context.packageManager.setComponentEnabledSetting(
                    name,
                    target,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }
    }

    private const val ALIAS_PKG = ".icon."
    private const val DEFAULT = "MainActivity"
}
