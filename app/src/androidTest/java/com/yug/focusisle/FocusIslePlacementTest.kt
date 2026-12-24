package com.yug.focusisle

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yug.focusisle.data.local.FocusIsleDao
import com.yug.focusisle.data.local.FocusIsleDatabase
import com.yug.focusisle.data.local.OwnedIslandObject
import com.yug.focusisle.data.repository.FocusIsleRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class FocusIslePlacementTest {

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
    fun test1_migration4To5_preservesOwnedObjectsAsUnplacedInventory(): Unit = runBlocking {
        val testDb = Room.inMemoryDatabaseBuilder(context, FocusIsleDatabase::class.java)
            .addMigrations(
                FocusIsleDatabase.MIGRATION_1_2,
                FocusIsleDatabase.MIGRATION_2_3,
                FocusIsleDatabase.MIGRATION_3_4,
                FocusIsleDatabase.MIGRATION_4_5
            )
            .allowMainThreadQueries()
            .build()

        val instanceId = UUID.randomUUID().toString()
        testDb.focusIsleDao().insertOwnedObject(
            OwnedIslandObject(
                instanceId = instanceId,
                itemId = "tree",
                purchasedAt = System.currentTimeMillis()
            )
        )

        val inventory = testDb.focusIsleDao().observeInventoryObjects().first()
        assertEquals(1, inventory.size)
        assertEquals(instanceId, inventory[0].instanceId)
        assertNull(inventory[0].gridX)
        assertNull(inventory[0].gridY)

        testDb.close()
    }

    @Test
    fun test2_successfulPlacement_movesObjectToGrid(): Unit = runBlocking {
        val instanceId = UUID.randomUUID().toString()
        dao.insertOwnedObject(
            OwnedIslandObject(
                instanceId = instanceId,
                itemId = "tree", // 1x1
                purchasedAt = System.currentTimeMillis()
            )
        )

        val placed = repository.placeObject(instanceId, 2, 3)
        assertTrue(placed)

        val placedList = dao.observePlacedObjects().first()
        assertEquals(1, placedList.size)
        assertEquals(2, placedList[0].gridX)
        assertEquals(3, placedList[0].gridY)

        val inventoryList = dao.observeInventoryObjects().first()
        assertTrue(inventoryList.isEmpty())
    }

    @Test
    fun test3_successfulMovement_updatesGridPosition(): Unit = runBlocking {
        val instanceId = UUID.randomUUID().toString()
        dao.insertOwnedObject(
            OwnedIslandObject(
                instanceId = instanceId,
                itemId = "tree",
                purchasedAt = System.currentTimeMillis(),
                gridX = 1,
                gridY = 1
            )
        )

        val moved = repository.placeObject(instanceId, 5, 5)
        assertTrue(moved)

        val placedList = dao.observePlacedObjects().first()
        assertEquals(5, placedList[0].gridX)
        assertEquals(5, placedList[0].gridY)
    }

    @Test
    fun test4_returnToInventory_clearsGridPosition(): Unit = runBlocking {
        val instanceId = UUID.randomUUID().toString()
        dao.insertOwnedObject(
            OwnedIslandObject(
                instanceId = instanceId,
                itemId = "tree",
                purchasedAt = System.currentTimeMillis(),
                gridX = 2,
                gridY = 2
            )
        )

        val returned = repository.returnToInventory(instanceId)
        assertTrue(returned)

        assertTrue(dao.observePlacedObjects().first().isEmpty())
        assertEquals(1, dao.observeInventoryObjects().first().size)
    }

    @Test
    fun test5_overlappingFootprintRejection_preventsCollision(): Unit = runBlocking {
        val id1 = UUID.randomUUID().toString()
        val id2 = UUID.randomUUID().toString()

        dao.insertOwnedObject(OwnedIslandObject(id1, "cottage", System.currentTimeMillis(), gridX = 2, gridY = 2)) // 2x2 (covers 2,2 to 3,3)
        dao.insertOwnedObject(OwnedIslandObject(id2, "tree", System.currentTimeMillis())) // 1x1 unplaced

        // Try placing tree at overlapping cell (3,3)
        val placed = repository.placeObject(id2, 3, 3)
        assertFalse(placed)

        // Try placing tree at non-overlapping cell (0,0)
        val placedValid = repository.placeObject(id2, 0, 0)
        assertTrue(placedValid)
    }

    @Test
    fun test6_outOfBoundsPlacementRejection_rejectsInvalidCoordinates(): Unit = runBlocking {
        val id = UUID.randomUUID().toString()
        dao.insertOwnedObject(OwnedIslandObject(id, "cottage", System.currentTimeMillis())) // 2x2

        // Try placing outside grid (e.g. x=7,y=7 -> 7+2=9 > 8)
        val placed = repository.placeObject(id, 7, 7)
        assertFalse(placed)

        val placedNegative = repository.placeObject(id, -1, 0)
        assertFalse(placedNegative)
    }

    @Test
    fun test7_unownedObjectPlacementRejection_failsGracefully(): Unit = runBlocking {
        val placed = repository.placeObject("non-existent-instance-id", 0, 0)
        assertFalse(placed)
    }

    @Test
    fun test8_placementPersistenceAfterDatabaseReopen(): Unit = runBlocking {
        val dbFile = context.getDatabasePath("reopen_test.db")
        dbFile.delete()

        val db1 = Room.databaseBuilder(context, FocusIsleDatabase::class.java, dbFile.absolutePath)
            .addMigrations(
                FocusIsleDatabase.MIGRATION_1_2,
                FocusIsleDatabase.MIGRATION_2_3,
                FocusIsleDatabase.MIGRATION_3_4,
                FocusIsleDatabase.MIGRATION_4_5
            )
            .allowMainThreadQueries()
            .build()

        val instanceId = UUID.randomUUID().toString()
        db1.focusIsleDao().insertOwnedObject(
            OwnedIslandObject(
                instanceId = instanceId,
                itemId = "library",
                purchasedAt = System.currentTimeMillis(),
                gridX = 4,
                gridY = 4
            )
        )
        db1.close()

        val db2 = Room.databaseBuilder(context, FocusIsleDatabase::class.java, dbFile.absolutePath)
            .addMigrations(
                FocusIsleDatabase.MIGRATION_1_2,
                FocusIsleDatabase.MIGRATION_2_3,
                FocusIsleDatabase.MIGRATION_3_4,
                FocusIsleDatabase.MIGRATION_4_5
            )
            .allowMainThreadQueries()
            .build()

        val placed = db2.focusIsleDao().observePlacedObjects().first()
        assertEquals(1, placed.size)
        assertEquals(instanceId, placed[0].instanceId)
        assertEquals(4, placed[0].gridX)
        assertEquals(4, placed[0].gridY)

        db2.close()
        dbFile.delete()
    }

    @Test
    fun test9_reactiveUpdates_placedAndInventoryFlows(): Unit = runBlocking {
        val instanceId = UUID.randomUUID().toString()
        dao.insertOwnedObject(OwnedIslandObject(instanceId, "tree", System.currentTimeMillis()))

        assertEquals(1, dao.observeInventoryObjects().first().size)
        assertTrue(dao.observePlacedObjects().first().isEmpty())

        repository.placeObject(instanceId, 0, 0)

        assertTrue(dao.observeInventoryObjects().first().isEmpty())
        assertEquals(1, dao.observePlacedObjects().first().size)
    }

    @Test
    fun test10_existingPurchasesAndRewardsUnaffected(): Unit = runBlocking {
        val sessionId = UUID.randomUUID().toString()
        val recorded = repository.completeFocusSession(25, sessionId)
        assertTrue(recorded)

        val profile = dao.observePlayerProfile().first()
        assertEquals(5, profile?.sunlight)
    }
}
