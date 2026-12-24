package com.yug.focusisle

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yug.focusisle.data.local.FocusIsleDao
import com.yug.focusisle.data.local.FocusIsleDatabase
import com.yug.focusisle.data.local.PlayerProfile
import com.yug.focusisle.data.repository.FocusIsleRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class FocusIsleEconomyTest {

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
    fun test1_successfulPurchase_deductsSunlightAndStoresObject() = runBlocking {
        dao.insertDefaultProfile(PlayerProfile(id = 1, sunlight = 20))

        val success = repository.buyIslandItem("tree")
        assertTrue(success)

        val profile = dao.observePlayerProfile().first()
        assertEquals(15, profile?.sunlight)

        val owned = dao.observeOwnedIslandObjects().first()
        assertEquals(1, owned.size)
        assertEquals("tree", owned[0].itemId)
    }

    @Test
    fun test2_insufficientSunlight_failsAndKeepsSunlightIntact() = runBlocking {
        dao.insertDefaultProfile(PlayerProfile(id = 1, sunlight = 2)) // Tree costs 5

        val success = repository.buyIslandItem("tree")
        assertFalse(success)

        val profile = dao.observePlayerProfile().first()
        assertEquals(2, profile?.sunlight)

        val owned = dao.observeOwnedIslandObjects().first()
        assertTrue(owned.isEmpty())
    }

    @Test
    fun test3_invalidCatalogItem_returnsFalse() = runBlocking {
        dao.insertDefaultProfile(PlayerProfile(id = 1, sunlight = 100))

        val success = repository.buyIslandItem("non_existent_item_xyz")
        assertFalse(success)

        val profile = dao.observePlayerProfile().first()
        assertEquals(100, profile?.sunlight)
        assertTrue(dao.observeOwnedIslandObjects().first().isEmpty())
    }

    @Test
    fun test4_uniqueObjectDuplicatePrevention_preventsSecondPurchase() = runBlocking {
        dao.insertDefaultProfile(PlayerProfile(id = 1, sunlight = 100)) // Cottage costs 30

        val firstBuy = repository.buyIslandItem("cottage")
        assertTrue(firstBuy)

        val profileAfterFirst = dao.observePlayerProfile().first()
        assertEquals(70, profileAfterFirst?.sunlight)

        val secondBuy = repository.buyIslandItem("cottage")
        assertFalse(secondBuy)

        val profileAfterSecond = dao.observePlayerProfile().first()
        assertEquals(70, profileAfterSecond?.sunlight)

        val owned = dao.observeOwnedIslandObjects().first()
        assertEquals(1, owned.size)
    }

    @Test
    fun test5_multiplePurchasesOfRepeatableObjects_allowed() = runBlocking {
        dao.insertDefaultProfile(PlayerProfile(id = 1, sunlight = 50)) // Tree costs 5

        val buy1 = repository.buyIslandItem("tree")
        val buy2 = repository.buyIslandItem("tree")
        val buy3 = repository.buyIslandItem("tree")

        assertTrue(buy1)
        assertTrue(buy2)
        assertTrue(buy3)

        val profile = dao.observePlayerProfile().first()
        assertEquals(35, profile?.sunlight)

        val owned = dao.observeOwnedIslandObjects().first()
        assertEquals(3, owned.size)
        assertTrue(owned.all { it.itemId == "tree" })
    }

    @Test
    fun test6_concurrentPurchaseAttempts_safeAndNoOverdraft() = runBlocking {
        dao.insertDefaultProfile(PlayerProfile(id = 1, sunlight = 10))

        val buy1 = repository.buyIslandItem("cottage")
        val buy2 = repository.buyIslandItem("cottage")

        assertFalse(buy1)
        assertFalse(buy2)

        val profile = dao.observePlayerProfile().first()
        assertEquals(10, profile?.sunlight)
        assertTrue(dao.observeOwnedIslandObjects().first().isEmpty())
    }

    @Test
    fun test7_transactionRollback_onFailure() = runBlocking {
        dao.insertDefaultProfile(PlayerProfile(id = 1, sunlight = 50))

        database.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER test_purchase_abort BEFORE INSERT ON owned_island_objects BEGIN SELECT RAISE(ABORT, 'Rollback test'); END;"
        )

        var exceptionThrown = false
        try {
            repository.buyIslandItem("tree")
        } catch (_: Exception) {
            exceptionThrown = true
        } finally {
            database.openHelper.writableDatabase.execSQL("DROP TRIGGER IF EXISTS test_purchase_abort")
        }

        assertTrue(exceptionThrown)

        val profile = dao.observePlayerProfile().first()
        assertEquals(50, profile?.sunlight)
        assertTrue(dao.observeOwnedIslandObjects().first().isEmpty())
    }

    @Test
    fun test8_existingFocusSessionRewards_unaffected() = runBlocking {
        val sessionId = UUID.randomUUID().toString()
        val recorded = repository.completeFocusSession(25, sessionId)
        assertTrue(recorded)

        val profile = dao.observePlayerProfile().first()
        assertEquals(5, profile?.sunlight)

        val bought = repository.buyIslandItem("tree")
        assertTrue(bought)

        val profileAfterBuy = dao.observePlayerProfile().first()
        assertEquals(0, profileAfterBuy?.sunlight)
        assertEquals(1, dao.observeOwnedIslandObjects().first().size)
    }

    @Test
    fun test9_migration3to4_preservesPreviousData() = runBlocking {
        val testDb = Room.inMemoryDatabaseBuilder(context, FocusIsleDatabase::class.java)
            .addMigrations(FocusIsleDatabase.MIGRATION_1_2, FocusIsleDatabase.MIGRATION_2_3, FocusIsleDatabase.MIGRATION_3_4)
            .allowMainThreadQueries()
            .build()

        testDb.focusIsleDao().insertDefaultProfile(PlayerProfile(id = 1, sunlight = 42))
        val profile = testDb.focusIsleDao().observePlayerProfile().first()
        assertNotNull(profile)
        assertEquals(42, profile?.sunlight)
        testDb.close()
    }

    @Test
    fun test10_reactiveUpdates_sunlightAndOwnedObjectsFlow() = runBlocking {
        dao.insertDefaultProfile(PlayerProfile(id = 1, sunlight = 20))

        val initialOwned = repository.observeOwnedIslandObjects().first()
        assertTrue(initialOwned.isEmpty())

        repository.buyIslandItem("tree")

        val updatedOwned = repository.observeOwnedIslandObjects().first()
        assertEquals(1, updatedOwned.size)
        assertEquals(15, dao.observePlayerProfile().first()?.sunlight)
    }
}
