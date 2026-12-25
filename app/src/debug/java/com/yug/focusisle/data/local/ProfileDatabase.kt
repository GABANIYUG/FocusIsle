package com.yug.focusisle.data.local

import android.content.Context
import com.yug.focusisle.debug.DebugPreferences

internal fun profileDatabaseName(context: Context): String =
    if (DebugPreferences.isDemoMode(context)) "focusisle_demo_database" else FocusIsleDatabase.PROFILE
