package com.aethergui.app.core

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Stealth launcher identity: which name/icon the home screen shows.
 *
 * Original implementation (no third-party code or artwork): every choice
 * is an <activity-alias> in the manifest pointing at MainActivity. Only
 * the aliases are ever enabled/disabled - MainActivity itself always
 * stays enabled, so the aether://import and aethergui://connect deep
 * links, notification taps, the QS tile and automation intents (all of
 * which address MainActivity directly) keep working in every disguise.
 *
 * Honest limits: this changes the launcher entry only. Inside the app,
 * in notifications and in Android's app list the app is still Aether,
 * and a home-screen shortcut pinned to the old entry may need re-pinning
 * after a switch (launchers own that cache; some take a few seconds to
 * refresh the icon/name).
 */
enum class LauncherDisguise(val aliasClass: String) {
    DEFAULT("com.aethergui.app.LauncherDefault"),
    CALCULATOR("com.aethergui.app.LauncherCalculator"),
    WEATHER("com.aethergui.app.LauncherWeather"),
    NOTES("com.aethergui.app.LauncherNotes"),
    CLOCK("com.aethergui.app.LauncherClock"),
}

object StealthLauncher {

    /**
     * Make [mode] the one enabled launcher alias. The chosen alias is
     * enabled first and the others disabled after, so there is never a
     * moment with no launcher entry at all. DONT_KILL_APP keeps the
     * running process (and a live tunnel) untouched. Idempotent: aliases
     * already in the wanted state are left alone, so calling this on
     * every app start to reconcile a restored/reset setting is free.
     */
    fun apply(context: Context, mode: LauncherDisguise) {
        val pm = context.packageManager
        val pkg = context.packageName
        setEnabled(pm, ComponentName(pkg, mode.aliasClass), true)
        LauncherDisguise.entries
            .filter { it != mode }
            .forEach { setEnabled(pm, ComponentName(pkg, it.aliasClass), false) }
    }

    private fun setEnabled(pm: PackageManager, component: ComponentName, enabled: Boolean) {
        // The manifest declares LauncherDefault enabled and the disguises
        // disabled, so COMPONENT_ENABLED_STATE_DEFAULT already means the
        // right thing for each; only a real mismatch needs a write.
        val state = pm.getComponentEnabledSetting(component)
        val currentlyEnabled = when (state) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> false
            else -> component.className == LauncherDisguise.DEFAULT.aliasClass
        }
        if (currentlyEnabled == enabled) return
        pm.setComponentEnabledSetting(
            component,
            if (enabled) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            },
            PackageManager.DONT_KILL_APP,
        )
    }
}
