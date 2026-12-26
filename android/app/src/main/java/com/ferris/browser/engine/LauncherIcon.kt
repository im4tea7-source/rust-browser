package com.ferris.browser.engine

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Theme-matched launcher icon (v2.6.0).
 *
 * Every launcher entry is an `<activity-alias>` targeting `.MainActivity`:
 * `LauncherDefault` (default icon) plus one per built-in theme. MainActivity
 * itself carries no MAIN/LAUNCHER filter, so switching icons only ever enables
 * or disables *aliases* — disabling an alias' target activity would make the
 * alias itself unlaunchable on some launchers.
 *
 * Exactly one alias is enabled at a time, and [ensureLaunchable] re-enables the
 * default if a preference/handle mismatch would otherwise leave zero entries.
 */
object LauncherIcon {

    private val themeAliases: Map<String, String> = listOf(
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

    fun aliasFor(themeId: String?): String? = themeId?.let { themeAliases[it] }

    /**
     * Point the launcher at [themeId]'s icon, or back at the default icon when
     * [enabled] is false or the theme is unknown.
     */
    fun apply(context: Context, themeId: String?, enabled: Boolean) {
        val target = (if (enabled) aliasFor(themeId) else null) ?: DEFAULT
        val pm = context.packageManager
        val pkg = context.packageName

        (listOf(DEFAULT) + themeAliases.values).forEach { simple ->
            val current = runCatching {
                pm.getComponentEnabledSetting(ComponentName(pkg, aliasName(simple)))
            }.getOrNull()
            val want = if (simple == target) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            if (current != want) {
                runCatching {
                    pm.setComponentEnabledSetting(
                        ComponentName(pkg, aliasName(simple)),
                        want,
                        PackageManager.DONT_KILL_APP,
                    )
                }
            }
        }

        ensureLaunchable(context)
    }

    /** If no launcher alias is enabled, enable the default one. */
    fun ensureLaunchable(context: Context) {
        val pm = context.packageManager
        val pkg = context.packageName
        val anyEnabled = (listOf(DEFAULT) + themeAliases.values).any { simple ->
            runCatching {
                pm.getComponentEnabledSetting(ComponentName(pkg, aliasName(simple))) !=
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }.getOrDefault(false)
        }
        if (!anyEnabled) {
            runCatching {
                pm.setComponentEnabledSetting(
                    ComponentName(pkg, aliasName(DEFAULT)),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }
    }

    private fun aliasName(simple: String) = "$ALIAS_PKG$simple"

    private const val ALIAS_PKG = ".icon."
    private const val DEFAULT = "LauncherDefault"
}
