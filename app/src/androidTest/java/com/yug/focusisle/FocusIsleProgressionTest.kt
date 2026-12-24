package com.yug.focusisle

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yug.focusisle.data.local.FocusIsleDao
import com.yug.focusisle.data.local.FocusIsleDatabase
import com.yug.focusisle.data.local.OwnedIslandObject
import com.yug.focusisle.data.local.PlayerProfile
import com.yug.focusisle.data.model.IslandProgressionConfig
import com.yug.focusisle.data.repository.FocusIsleRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class FocusIsleProgressionTest {

    private lateinit var context: Context
    private lateinit var database: FocusIsleDatabase
    private lateinit var dao: FocusIsleDao
    private lateinit var repository: FocusIsleRepository

    @Before
    fun createDb() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(
            context,
            FocusIsleDatabase::class.java
        ).allowMainThreadQueries().build()

        dao = database.focusIsleDao()
        repository = FocusIsleRepository(dao)
    }

    @After
    @Throws(IOException::class)
    fun closeDb() {
        database.close()
    }

    @Test
    fun test1_initialIslandLevel_isLevelOne() = runBlocking {
        dao.insertDefaultProfile(PlayerProfile(id = 1))
        val profile = dao.observePlayerProfile().first()

        assertEquals(1, profile?.islandLevel ?: 1)
        assertEquals(0, profile?.totalFocusMinutes ?: 0)
        assertEquals(1, IslandProgressionConfig.calculateLevel(0))
    }

    @Test
    fun test2_progressionThresholds_calculateCorrectLevels() {
        assertEquals(1, IslandProgressionConfig.calculateLevel(0))
        assertEquals(1, IslandProgressionConfig.calculateLevel(55))
        assertEquals(2, IslandProgressionConfig.calculateLevel(60))
        assertEquals(2, IslandProgressionConfig.calculateLevel(175))
        assertEquals(3, IslandProgressionConfig.calculateLevel(180))
        assertEquals(3, IslandProgressionConfig.calculateLevel(350))
        assertEquals(4, IslandProgressionConfig.calculateLevel(360))
        assertEquals(4, IslandProgressionConfig.calculateLevel(590))
        assertEquals(5, IslandProgressionConfig.calculateLevel(600))
        assertEquals(5, IslandProgressionConfig.calculateLevel(1000))
    }

    @Test
    fun test3_progressImmediatelyBeforeAndAfterThreshold(): Unit = runBlocking {
        val session1 = UUID.randomUUID().toString()
        repository.completeFocusSession(55, session1)
        var profile = dao.observePlayerProfile().first()
        assertEquals(1, profile?.islandLevel)
        assertEquals(55, profile?.totalFocusMinutes)

        val session2 = UUID.randomUUID().toString()
        repository.completeFocusSession(5, session2) // Total 60 min
        profile = dao.observePlayerProfile().first()
        assertEquals(2, profile?.islandLevel)
        assertEquals(60, profile?.totalFocusMinutes)
    }

    @Test
    fun test4_maximumConfiguredLevel_handlesMaxProgression(): Unit = runBlocking {
        val sessionId = UUID.randomUUID().toString()
        repository.completeFocusSession(600, sessionId)

        val profile = dao.observePlayerProfile().first()
        assertEquals(5, profile?.islandLevel)
        assertEquals(600, profile?.totalFocusMinutes)
        assertEquals(1.0f, IslandProgressionConfig.getProgressFraction(600, 5), 0.001f)
        assertNull(IslandProgressionConfig.getNextMilestone(5))
    }

    @Test
    fun test5_purchasingItems_doesNotReduceLevel(): Unit = runBlocking {
        val sessionId = UUID.randomUUID().toString()
        repository.completeFocusSession(60, sessionId)

        val profileBeforeBuy = dao.observePlayerProfile().first()
        assertEquals(2, profileBeforeBuy?.islandLevel)
        assertEquals(12, profileBeforeBuy?.sunlight)

        val bought = repository.buyIslandItem("tree")
        assertTrue(bought)

        val profileAfterBuy = dao.observePlayerProfile().first()
        assertEquals(2, profileAfterBuy?.islandLevel)
        assertEquals(7, profileAfterBuy?.sunlight)
        assertEquals(60, profileAfterBuy?.totalFocusMinutes)
    }

    @Test
    fun test6_pausedAndResetSessions_doNotGrantProgression(): Unit = runBlocking {
        dao.insertDefaultProfile(PlayerProfile(id = 1, sunlight = 0, totalFocusMinutes = 0, islandLevel = 1))

        repository.startActiveFocusSession(
            sessionId = "paused-session",
            durationMinutes = 60,
            deadlineElapsedRealtime = 100000L,
            remainingMillis = 60000L,
            bootCount = 0
        )
        repository.pauseActiveFocusSession("paused-session", 60000L)
        repository.resetActiveFocusSession("paused-session")

        val profile = dao.observePlayerProfile().first()
        assertEquals(1, profile?.islandLevel)
        assertEquals(0, profile?.totalFocusMinutes)
    }

    @Test
    fun test7_duplicateSessionCompletion_doesNotGrantDuplicateProgression(): Unit = runBlocking {
        val sessionId = "duplicate-progression-id"

        val first = repository.completeFocusSession(60, sessionId)
        assertTrue(first)

        var profile = dao.observePlayerProfile().first()
        assertEquals(2, profile?.islandLevel)
        assertEquals(60, profile?.totalFocusMinutes)

        val second = repository.completeFocusSession(60, sessionId)
        assertFalse(second)

        profile = dao.observePlayerProfile().first()
        assertEquals(2, profile?.islandLevel)
        assertEquals(60, profile?.totalFocusMinutes)
    }

    @Test
    fun test8_databaseMigrationAndExistingUserData_remainSafe(): Unit = runBlocking {
        val testDb = Room.inMemoryDatabaseBuilder(context, FocusIsleDatabase::class.java)
            .addMigrations(
                FocusIsleDatabase.MIGRATION_1_2,
                FocusIsleDatabase.MIGRATION_2_3,
                FocusIsleDatabase.MIGRATION_3_4,
                FocusIsleDatabase.MIGRATION_4_5
            )
            .allowMainThreadQueries()
            .build()

        testDb.focusIsleDao().insertDefaultProfile(PlayerProfile(id = 1, sunlight = 50, totalFocusMinutes = 180, islandLevel = 3))

        val profile = testDb.focusIsleDao().observePlayerProfile().first()
        assertNotNull(profile)
        assertEquals(3, profile?.islandLevel)
        assertEquals(180, profile?.totalFocusMinutes)
        testDb.close()
    }

    @Test
    fun test9_environmentalScenery_milestoneMetadata() {
        val level1 = IslandProgressionConfig.getMilestone(1)
        val level3 = IslandProgressionConfig.getMilestone(3)
        val level5 = IslandProgressionConfig.getMilestone(5)

        assertEquals("Starter Isle", level1.unlockTitle)
        assertEquals("Cobblestone Paths", level3.unlockTitle)
        assertEquals("Paradise Isle", level5.unlockTitle)
    }

    @Test
    fun test10_existingObjectPlacement_remainsUnaffectedByLevelUp(): Unit = runBlocking {
        val instanceId = UUID.randomUUID().toString()
        dao.insertOwnedObject(
            OwnedIslandObject(
                instanceId = instanceId,
                itemId = "tree",
                purchasedAt = System.currentTimeMillis(),
                gridX = 3,
                gridY = 3
            )
        )

        val sessionId = UUID.randomUUID().toString()
        repository.completeFocusSession(60, sessionId)

        val profile = dao.observePlayerProfile().first()
        assertEquals(2, profile?.islandLevel)

        val placed = dao.observePlacedObjects().first()
        assertEquals(1, placed.size)
        assertEquals(instanceId, placed[0].instanceId)
        assertEquals(3, placed[0].gridX)
        assertEquals(3, placed[0].gridY)
    }
}
