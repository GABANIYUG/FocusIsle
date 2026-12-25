package com.yug.focusisle

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yug.focusisle.data.local.FocusIsleDatabase
import com.yug.focusisle.data.local.OwnedIslandObject
import com.yug.focusisle.data.model.IslandProjectConfig as Projects
import com.yug.focusisle.data.repository.FocusIsleRepository
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FocusIsleProjectsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val file = "island-projects-${UUID.randomUUID()}.db"
    private lateinit var db: FocusIsleDatabase
    private val dao get() = db.focusIsleDao()
    private lateinit var repo: FocusIsleRepository

    @Before fun open() {
        db = Room.databaseBuilder(context, FocusIsleDatabase::class.java, file)
            .addMigrations(FocusIsleDatabase.MIGRATION_8_9).build()
        repo = FocusIsleRepository(dao)
    }

    @After fun close() {
        db.close()
        context.deleteDatabase(file)
    }

    private suspend fun own(item: String) {
        dao.insertOwnedObject(OwnedIslandObject(item, item, 1L))
    }

    @Test fun firstSessionStartsGroveAndExcessStillEarnsSunlight() = runBlocking {
        assertEquals(Projects.GROVE, Projects.current(repo.observeProjects().first())?.projectId)
        assertTrue(repo.completeFocusSession(15, "first"))
        assertEquals(3, dao.getPlayerProfileSnapshot()?.sunlight)
        assertEquals(15, dao.getProject(Projects.GROVE)?.minutes)
        assertTrue(repo.completeFocusSession(25, "second"))
        val grove = checkNotNull(dao.getProject(Projects.GROVE))
        assertEquals(30, grove.minutes)
        assertEquals(15, grove.lastCredit)
        assertNotNull(grove.completedAt)
        assertFalse(grove.selected)
        assertEquals(8, dao.getPlayerProfileSnapshot()?.sunlight)
        assertFalse(repo.chooseProject(Projects.GROVE))
        assertTrue(repo.completeFocusSession(15, "later"))
        assertEquals(listOf(grove), dao.projectSnapshot())
    }

    @Test fun invalidAndLockedChoicesNeverClearSelection() = runBlocking {
        assertTrue(repo.chooseProject(Projects.GROVE))
        for (id in listOf("unknown", Projects.READING, Projects.COVE, Projects.FIRST_LIGHT)) {
            assertFalse(repo.chooseProject(id))
        }
        assertTrue(dao.projectSnapshot().single().selected)
        assertEquals(Projects.GROVE, dao.projectSnapshot().single().projectId)
    }

    @Test fun ownershipInInventoryIsEnoughAndCostsNothingExtra() = runBlocking {
        own("garden")
        assertTrue(repo.chooseProject(Projects.COVE))
        assertTrue(repo.completeFocusSession(45, "garden"))
        assertEquals(9, dao.getPlayerProfileSnapshot()?.sunlight)
        val card = checkNotNull(dao.getProject(Projects.COVE))
        assertNotNull(card.completedAt)
        assertTrue(repo.placeObject("garden", 1, 2))
        assertTrue(repo.returnToInventory("garden"))
        assertEquals(card, dao.getProject(Projects.COVE))
        assertNull(dao.getProject(Projects.GROVE))
    }

    @Test fun switchingAndRestartKeepPartialProgressAndCards() = runBlocking {
        own("library")
        own("garden")
        assertTrue(repo.chooseProject(Projects.READING))
        assertTrue(repo.completeFocusSession(45, "book1"))
        assertTrue(repo.chooseProject(Projects.COVE))
        assertFalse(repo.completeFocusSession(45, "book1"))
        assertEquals(0, dao.getProject(Projects.COVE)?.minutes)
        assertTrue(repo.completeFocusSession(25, "flower"))
        db.close()
        open()
        assertEquals(Projects.COVE, dao.projectSnapshot().single { it.selected }.projectId)
        assertTrue(repo.chooseProject(Projects.READING))
        assertTrue(repo.completeFocusSession(60, "book2"))
        val card = checkNotNull(dao.getProject(Projects.READING))
        assertEquals(90, card.minutes)
        assertEquals(45, card.lastCredit)
        assertNotNull(card.completedAt)
        assertNull(Projects.current(dao.projectSnapshot()))
        assertEquals(25, dao.getProject(Projects.COVE)?.minutes)
        assertTrue(repo.chooseProject(Projects.COVE))
        assertTrue(repo.completeFocusSession(25, "flower2"))
        db.close()
        open()
        assertEquals(card, dao.getProject(Projects.READING))
        assertEquals(2, repo.observeProjects().first().count { it.completedAt != null })
    }

    @Test fun runningAndPausedSessionBothPreventSwitch() = runBlocking {
        own("garden")
        assertTrue(repo.chooseProject(Projects.COVE))
        assertTrue(repo.startActiveFocusSession("a", 25, 1_500_000L, 1_500_000L, 1))
        assertFalse(repo.chooseProject(Projects.GROVE))
        assertTrue(repo.pauseActiveFocusSession("a", 300_000L))
        assertFalse(repo.chooseProject(Projects.GROVE))
        assertTrue(repo.resetActiveFocusSession("a"))
        assertEquals(0, dao.getProject(Projects.COVE)?.minutes)
        assertTrue(repo.chooseProject(Projects.GROVE))
    }

    @Test fun racingChoicesAndDuplicateFinishesCreditOnlyOneProject() = runBlocking {
        own("garden")
        own("library")
        listOf(Projects.COVE, Projects.READING).map {
            async(Dispatchers.IO) { repo.chooseProject(it) }
        }.awaitAll()
        val chosen = dao.projectSnapshot().single { it.selected }
        val finishes = List(2) { async(Dispatchers.IO) { repo.completeFocusSession(25, "race") } }.awaitAll()
        assertEquals(1, finishes.count { it })
        assertEquals(25, dao.getProject(chosen.projectId)?.minutes)
        assertEquals(25, dao.projectSnapshot().sumOf { it.minutes })
        assertEquals(5, dao.getPlayerProfileSnapshot()?.sunlight)
    }

    private fun reopenAsVersionEight(completed: Boolean) {
        val sql = db.openHelper.writableDatabase
        sql.execSQL("DROP TABLE island_projects")
        FocusIsleDatabase.MIGRATION_7_8.migrate(sql)
        val values = if (completed) "60, 'ferry', 15, 1234" else "45, 'ferry', 45, NULL"
        sql.execSQL("INSERT INTO island_projects VALUES ('first_light', $values)")
        sql.version = 8
        db.close()
        open()
    }

    @Test fun versionEightKeepsUnfinishedBeaconActive() = runBlocking {
        own("lighthouse")
        reopenAsVersionEight(false)
        assertTrue(dao.projectSnapshot().single().selected)
        assertTrue(repo.completeFocusSession(15, "last"))
        assertEquals(60, dao.getProject(Projects.FIRST_LIGHT)?.minutes)
        assertNull(dao.getProject(Projects.GROVE))
    }

    @Test fun versionEightKeepsCompletedPostcardAndDate() = runBlocking {
        own("lighthouse")
        reopenAsVersionEight(true)
        assertNull(Projects.current(dao.projectSnapshot()))
        assertTrue(repo.chooseProject(Projects.GROVE))
        assertTrue(repo.completeFocusSession(25, "next"))
        assertEquals(1234L, dao.getProject(Projects.FIRST_LIGHT)?.completedAt)
        assertEquals(25, dao.getProject(Projects.GROVE)?.minutes)
    }
}
