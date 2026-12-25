package com.yug.focusisle.data.local

import android.app.backup.BackupAgentHelper
import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File

internal fun restoreMarker(context: Context) =
    File(context.noBackupFilesDir, "restored_focus_profile")

class FocusIsleBackupAgent : BackupAgentHelper() {
    override fun onRestoreFile(
        data: ParcelFileDescriptor, size: Long, destination: File,
        type: Int, mode: Long, mtime: Long
    ) {
        super.onRestoreFile(data, size, destination, type, mode, mtime)
        // A settings-only restore must never cancel an unrelated local timer.
        if (type == TYPE_FILE &&
            destination.canonicalFile == getDatabasePath(FocusIsleDatabase.PROFILE).canonicalFile &&
            destination.isFile) {
            restoreMarker(this).createNewFile()
        }
    }
}

// Room calls this after schema migration and before a DAO or alarm can read the restored row.
// A clock deadline and boot count from another device cannot prove a session finished here.
internal class RestoreCleanup(private val marker: File) : RoomDatabase.Callback() {
    override fun onOpen(db: SupportSQLiteDatabase) {
        super.onOpen(db)
        if (!marker.isFile) return
        db.execSQL("DELETE FROM active_focus_sessions")
        // A failed write leaves the marker for retry. Do not accept a new timer with a stale marker.
        check(marker.delete() || !marker.exists()) { "Could not finish FocusIsle restore" }
    }
}
