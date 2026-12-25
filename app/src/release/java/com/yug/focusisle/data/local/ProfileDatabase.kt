package com.yug.focusisle.data.local

import android.content.Context

// A release never reads developer preferences, including ones left by an older backup.
@Suppress("UNUSED_PARAMETER")
internal fun profileDatabaseName(context: Context): String = FocusIsleDatabase.PROFILE
