package com.terravox.mobcraft.controls

import android.content.Context

/**
 * Keeps the control profiles on the device: which layouts exist, which one is active and how every
 * button is placed, so a customized layout survives closing the game.
 */
class ControlStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Reads the saved profiles, or the Split Controls default when nothing is stored yet. */
    fun load(): ControlProfileSet {
        val text = prefs.getString(KEY, null) ?: return ControlProfileSet.defaults()
        return ControlProfileSet.decode(text) ?: ControlProfileSet.defaults()
    }

    fun save(set: ControlProfileSet) {
        prefs.edit().putString(KEY, ControlProfileSet.encode(set)).apply()
    }

    /** Throws the customization away and stores the Split Controls default again. */
    fun reset(): ControlProfileSet {
        val defaults = ControlProfileSet.defaults()
        save(defaults)
        return defaults
    }

    private companion object {
        const val PREFS = "mobcraft_controls"
        const val KEY = "profiles"
    }
}
