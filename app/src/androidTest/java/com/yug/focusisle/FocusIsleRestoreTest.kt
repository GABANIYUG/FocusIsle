package com.yug.focusisle

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yug.focusisle.data.local.FocusIsleDatabase
import com.yug.focusisle.data.local.OwnedIslandObject
import com.yug.focusisle.data.local.RestoreCleanup
import com.yug.focusisle.data.repository.FocusIsleRepository
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FocusIsleRestoreTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()

    private fun exercise(restored: Boolean, paused: Boolean) = runBlocking {
        val name = "restore-test-${UUID.randomUUID()}.db"
        val marker = File(app.noBackupFilesDir, "$name.marker")
        fun open() = Room.databaseBuilder(app, FocusIsleDatabase::class.java, name)
            .addCallback(RestoreCleanup(marker)).build()

        var db = open()
        try {
            val before = db.focusIsleDao()
            val repo = FocusIsleRepository(before)
            assertTrue(repo.completeFocusSession(45, "done"))
            assertTrue(repo.saveReflection("done", "Yes"))
            before.insertOwnedObject(OwnedIslandObject("palm", "tree", 1L, 1, 2))
            assertTrue(repo.startActiveFocusSession("old", 25, 1500000L, 1500000L, 1, "Study"))
            if (paused) assertTrue(repo.pauseActiveFocusSession("old", 60000L))
            val active = checkNotNull(before.getActiveFocusSession())
            val profile = checkNotNull(before.getPlayerProfileSnapshot())
            val projects = before.projectSnapshot()
            assertNotNull(projects.single().completedAt)
            val items = before.getOwnedIslandObjectsSnapshot()
            val history = before.observeAllFocusSessions().first()
            db.close()
            if (restored) assertTrue(marker.createNewFile())

            db = open()
            val after = db.focusIsleDao()
            if (restored) {
                assertNull(after.getActiveFocusSession())
                assertFalse(FocusIsleRepository(after).completeActiveSessionSafely(25, "old", 1, 1600000L))
            } else {
                assertEquals(active, after.getActiveFocusSession())
            }
            assertFalse(marker.exists())
            assertEquals(profile, after.getPlayerProfileSnapshot())
            assertEquals(projects, after.projectSnapshot())
            assertEquals(items, after.getOwnedIslandObjectsSnapshot())
            assertEquals(history, after.observeAllFocusSessions().first())

            if (restored) {
                val next = FocusIsleRepository(after)
                assertTrue(next.startActiveFocusSession("new", 15, 900000L, 900000L, 2))
                db.close()
                db = open()
                assertEquals("new", db.focusIsleDao().getActiveFocusSession()?.sessionId)
            }
        } finally {
            db.close()
            app.deleteDatabase(name)
            marker.delete()
        }
    }

    @Test fun restoredRunningTimerCannotClaimAnotherReward() { exercise(true, false) }
    @Test fun restoredPausedTimerDoesNotDisplaceTheNextTimer() { exercise(true, true) }
    @Test fun normalReopenKeepsRunningTimer() { exercise(false, false) }
    @Test fun normalReopenKeepsPausedTimer() { exercise(false, true) }
}
