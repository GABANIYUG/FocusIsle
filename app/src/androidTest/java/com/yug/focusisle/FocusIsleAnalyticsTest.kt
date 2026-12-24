package com.yug.focusisle

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yug.focusisle.data.local.FocusIsleDao
import com.yug.focusisle.data.local.FocusIsleDatabase
import com.yug.focusisle.data.local.FocusSession
import com.yug.focusisle.data.repository.FocusIsleRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class TestClock(
    private var instant: Instant,
    private var zone: ZoneId
) : Clock() {
    override fun getZone(): ZoneId = zone
    override fun withZone(zone: ZoneId): Clock = TestClock(instant, zone)
    override fun instant(): Instant = instant
}

@RunWith(AndroidJUnit4::class)
class FocusIsleAnalyticsTest {

    private lateinit var database: FocusIsleDatabase
    private lateinit var dao: FocusIsleDao
    private lateinit var repository: FocusIsleRepository
    private val testZoneId: ZoneId = ZoneId.of("UTC")

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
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

    // 1. A day containing multiple sessions has correct aggregated minutes, count and Sunlight.
    @Test
    fun test1_multipleSessionsOnSameDay_aggregatesCorrectly() = runBlocking {
        val date = LocalDate.of(2025, 5, 10)
        val morningTime = ZonedDateTime.of(2025, 5, 10, 10, 0, 0, 0, testZoneId).toInstant().toEpochMilli()
        val afternoonTime = ZonedDateTime.of(2025, 5, 10, 14, 0, 0, 0, testZoneId).toInstant().toEpochMilli()

        dao.recordCompletedSession(
            FocusSession(sessionId = "s1", durationMinutes = 25, sunlightEarned = 5, completedAt = morningTime)
        )
        dao.recordCompletedSession(
            FocusSession(sessionId = "s2", durationMinutes = 45, sunlightEarned = 9, completedAt = afternoonTime)
        )

        val startOfDay = date.atStartOfDay(testZoneId).toInstant().toEpochMilli()
        val endOfDay = date.plusDays(1).atStartOfDay(testZoneId).toInstant().toEpochMilli()

        val sessions = dao.observeFocusSessionsBetween(startOfDay, endOfDay).first()
        assertEquals(2, sessions.size)

        val (totalMinutes, totalSunlight) = sessions.sumOf { it.durationMinutes } to sessions.sumOf { it.sunlightEarned }

        assertEquals(70, totalMinutes)
        assertEquals(14, totalSunlight)
    }

    // 2. A date with no sessions still appears with zeros.
    @Test
    fun test2_dateWithNoSessions_returnsZeros() = runBlocking {
        val emptyDate = LocalDate.of(2025, 5, 11)
        val startOfDay = emptyDate.atStartOfDay(testZoneId).toInstant().toEpochMilli()
        val endOfDay = emptyDate.plusDays(1).atStartOfDay(testZoneId).toInstant().toEpochMilli()

        val sessions = dao.observeFocusSessionsBetween(startOfDay, endOfDay).first()
        assertEquals(0, sessions.size)
    }

    // 3. Weekly statistics contain exactly seven dates.
    @Test
    fun test3_weeklyStats_containsExactlySevenDates() = runBlocking {
        val weeklyStats = repository.observeWeeklyFocusStats(clock = Clock.system(testZoneId), pollIntervalMillis = 60_000L).first()
        assertEquals(7, weeklyStats.dailyStats.size)
    }

    // 4. Sessions near local midnight are assigned to the correct date.
    @Test
    fun test4_sessionsNearMidnight_assignedToCorrectDate() = runBlocking {
        val dateMay10 = LocalDate.of(2025, 5, 10)
        val dateMay11 = LocalDate.of(2025, 5, 11)

        val justBeforeMidnight = ZonedDateTime.of(2025, 5, 10, 23, 59, 59, 0, testZoneId).toInstant().toEpochMilli()
        val justAfterMidnight = ZonedDateTime.of(2025, 5, 11, 0, 0, 1, 0, testZoneId).toInstant().toEpochMilli()

        dao.recordCompletedSession(
            FocusSession(sessionId = "m1", durationMinutes = 25, sunlightEarned = 5, completedAt = justBeforeMidnight)
        )
        dao.recordCompletedSession(
            FocusSession(sessionId = "m2", durationMinutes = 30, sunlightEarned = 6, completedAt = justAfterMidnight)
        )

        val may10Start = dateMay10.atStartOfDay(testZoneId).toInstant().toEpochMilli()
        val may10End = dateMay10.plusDays(1).atStartOfDay(testZoneId).toInstant().toEpochMilli()

        val may11Start = dateMay11.atStartOfDay(testZoneId).toInstant().toEpochMilli()
        val may11End = dateMay11.plusDays(1).atStartOfDay(testZoneId).toInstant().toEpochMilli()

        val may10Sessions = dao.observeFocusSessionsBetween(may10Start, may10End).first()
        val may11Sessions = dao.observeFocusSessionsBetween(may11Start, may11End).first()

        assertEquals(1, may10Sessions.size)
        assertEquals(25, may10Sessions[0].durationMinutes)

        assertEquals(1, may11Sessions.size)
        assertEquals(30, may11Sessions[0].durationMinutes)
    }

    // 5. Weekly totals equal the sum of daily values.
    @Test
    fun test5_weeklyTotalsEqualSumOfDailyValues() = runBlocking {
        val today = LocalDate.now(testZoneId)
        val yesterday = today.minusDays(1)

        val todayTime = today.atStartOfDay(testZoneId).plusHours(2).toInstant().toEpochMilli()
        val yesterdayTime = yesterday.atStartOfDay(testZoneId).plusHours(3).toInstant().toEpochMilli()

        dao.recordCompletedSession(
            FocusSession(sessionId = "w1", durationMinutes = 25, sunlightEarned = 5, completedAt = todayTime)
        )
        dao.recordCompletedSession(
            FocusSession(sessionId = "w2", durationMinutes = 15, sunlightEarned = 3, completedAt = yesterdayTime)
        )

        val weeklyStats = repository.observeWeeklyFocusStats(clock = Clock.system(testZoneId), pollIntervalMillis = 60_000L).first()

        val sumMinutes = weeklyStats.dailyStats.sumOf { it.totalFocusMinutes }
        val sumSessions = weeklyStats.dailyStats.sumOf { it.completedSessionsCount }
        val sumSunlight = weeklyStats.dailyStats.sumOf { it.totalSunlightEarned }

        assertEquals(sumMinutes, weeklyStats.totalFocusMinutes)
        assertEquals(sumSessions, weeklyStats.totalCompletedSessionsCount)
        assertEquals(sumSunlight, weeklyStats.totalSunlightEarned)
        assertEquals(40, weeklyStats.totalFocusMinutes)
        assertEquals(2, weeklyStats.totalCompletedSessionsCount)
        assertEquals(8, weeklyStats.totalSunlightEarned)
    }

    // 6. Today's statistics update when new completed sessions enter the database.
    @Test
    fun test6_todayStats_updateWhenNewSessionRecorded() = runBlocking {
        val initialStats = repository.observeTodayFocusStats(clock = Clock.system(testZoneId), pollIntervalMillis = 60_000L).first()
        val initialMinutes = initialStats.totalFocusMinutes

        repository.completeFocusSession(durationMinutes = 25, sessionId = "live-session-1")

        val updatedStats = repository.observeTodayFocusStats(clock = Clock.system(testZoneId), pollIntervalMillis = 60_000L).first()
        assertEquals(initialMinutes + 25, updatedStats.totalFocusMinutes)
        assertEquals(1, updatedStats.completedSessionsCount)
        assertEquals(5, updatedStats.totalSunlightEarned)
    }

    // 7. Timezone change via zoneIdProvider while same Clock instance remains in use.
    @Test
    fun test7_timezoneChangeAndDuplicateQuerySuppression() = runBlocking {
        val fixedClock = Clock.fixed(Instant.parse("2025-05-10T12:00:00Z"), ZoneId.of("UTC"))
        var currentZone = ZoneId.of("UTC")
        val zoneProvider: () -> ZoneId = { currentZone }

        val emissions = mutableListOf<Pair<LocalDate, ZoneId>>()
        val job = launch {
            repository.currentDateFlow(
                clock = fixedClock,
                zoneIdProvider = zoneProvider,
                pollIntervalMillis = 10L
            ).collect { pair ->
                emissions.add(pair)
            }
        }

        // Allow initial emission
        kotlinx.coroutines.delay(30L)
        assertEquals(1, emissions.size)
        assertEquals(ZoneId.of("UTC"), emissions[0].second)

        // Change timezone dynamically while fixedClock instance remains unchanged
        currentZone = ZoneId.of("UTC+3")
        kotlinx.coroutines.delay(40L)

        job.cancel()

        assertTrue(emissions.size >= 2)
        assertEquals(ZoneId.of("UTC+3"), emissions.last().second)
    }
}
