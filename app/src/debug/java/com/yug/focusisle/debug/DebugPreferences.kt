package com.yug.focusisle.debug

import android.content.Context

// Only the debug source set can read or enable demo mode.
object DebugPreferences {
    private const val PREFS_NAME = "focusisle_debug_prefs"
    private const val KEY_DEMO_MODE = "is_demo_mode"
    private const val KEY_HIDE_DEBUG = "hide_debug_controls"

    fun isDemoMode(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_DEMO_MODE, false)
    }

    fun setDemoMode(context: Context, enabled: Boolean) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_DEMO_MODE, enabled).apply()
    }

    fun isHideDebug(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_HIDE_DEBUG, false)
    }

    fun setHideDebug(context: Context, hide: Boolean) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_HIDE_DEBUG, hide).apply()
    }
}
