
package com.yug.focusisle.data.repository

import com.yug.focusisle.data.local.FocusIsleDao
import com.yug.focusisle.data.local.FocusSession
import com.yug.focusisle.data.local.IslandProject
import com.yug.focusisle.data.model.IslandProjectConfig
import com.yug.focusisle.data.local.PlayerProfile
import com.yug.focusisle.data.model.DailyFocusStats
import com.yug.focusisle.data.model.FocusOptions
import com.yug.focusisle.data.model.WeeklyFocusStats
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class FocusIsleRepository(
    private val dao: FocusIsleDao
) {

    // Observe the player's profile.
    fun observePlayerProfile(): Flow<PlayerProfile?> {
        return dao.observePlayerProfile()
    }

    // Observe the complete session history.
    fun observeAllFocusSessions(): Flow<List<FocusSession>> {
        return dao.observeAllFocusSessions()
    }

    // Create the player's profile if it does not exist and reconcile progression level.
    suspend fun ensurePlayerProfile() {
        dao.insertDefaultProfile(PlayerProfile())
        val profile = dao.getPlayerProfileSnapshot()
        if (profile != null) {
            val expectedLevel = com.yug.focusisle.data.model.IslandProgressionConfig.calculateLevel(profile.totalFocusMinutes)
            if (profile.islandLevel < expectedLevel) {
                dao.reconcileIslandLevel(expectedLevel)
            }
        }
    }

    // Reactive stream emitting the current local date and zone, updating periodically across midnight or timezone changes.
    fun currentDateFlow(
        clock: java.time.Clock = java.time.Clock.systemUTC(),
        zoneIdProvider: () -> ZoneId = { ZoneId.systemDefault() },
        pollIntervalMillis: Long = 60_000L
    ): Flow<Pair<LocalDate, ZoneId>> = flow {
        while (true) {
            val zone = zoneIdProvider()
            val today = Instant.ofEpochMilli(clock.millis()).atZone(zone).toLocalDate()
            emit(Pair(today, zone))
            delay(pollIntervalMillis)
        }
    }.distinctUntilChanged()

    // Observe today's focus statistics with automatic midnight and timezone refresh.
    fun observeTodayFocusStats(
        clock: java.time.Clock = java.time.Clock.systemUTC(),
        zoneIdProvider: () -> ZoneId = { ZoneId.systemDefault() },
        pollIntervalMillis: Long = 60_000L
    ): Flow<DailyFocusStats> {
        return currentDateFlow(clock, zoneIdProvider, pollIntervalMillis).flatMapLatest { (today, zoneId) ->
            val startOfDay = today.atStartOfDay(zoneId).toInstant().toEpochMilli()
            val startOfNextDay = today.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()

            dao.observeFocusSessionsBetween(startOfDay, startOfNextDay).map { sessions ->
                DailyFocusStats(
                    date = today,
                    totalFocusMinutes = sessions.sumOf { it.durationMinutes },
                    completedSessionsCount = sessions.size,
                    totalSunlightEarned = sessions.sumOf { it.sunlightEarned }
                )
            }
        }
    }

    // Observe rolling 7-calendar-day focus statistics (today + 6 preceding days) with automatic midnight and timezone refresh.
    fun observeWeeklyFocusStats(
        clock: java.time.Clock = java.time.Clock.systemUTC(),
        zoneIdProvider: () -> ZoneId = { ZoneId.systemDefault() },
        pollIntervalMillis: Long = 60_000L
    ): Flow<WeeklyFocusStats> {
        return currentDateFlow(clock, zoneIdProvider, pollIntervalMillis).flatMapLatest { (today, zoneId) ->
            val dates = (6L downTo 0L).map { today.minusDays(it) }
            val startTime = dates.first().atStartOfDay(zoneId).toInstant().toEpochMilli()
            val endTime = today.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()

            dao.observeFocusSessionsBetween(startTime, endTime).map { sessions ->
                val sessionsByDate = sessions.groupBy { session ->
                    Instant.ofEpochMilli(session.completedAt).atZone(zoneId).toLocalDate()
                }

                val dailyStatsList = dates.map { date ->
                    val daySessions = sessionsByDate[date] ?: emptyList()
                    DailyFocusStats(
                        date = date,
                        totalFocusMinutes = daySessions.sumOf { it.durationMinutes },
                        completedSessionsCount = daySessions.size,
                        totalSunlightEarned = daySessions.sumOf { it.sunlightEarned }
                    )
                }

                val totalMinutes = dailyStatsList.sumOf { it.totalFocusMinutes }
                val totalSessions = dailyStatsList.sumOf { it.completedSessionsCount }
                val totalSunlight = dailyStatsList.sumOf { it.totalSunlightEarned }
                val todayStats = dailyStatsList.last()

                WeeklyFocusStats(
                    dailyStats = dailyStatsList,
                    totalFocusMinutes = totalMinutes,
                    totalCompletedSessionsCount = totalSessions,
                    totalSunlightEarned = totalSunlight,
                    todayStats = todayStats
                )
            }
        }
    }

    // Observe recent focus sessions with a configurable limit.
    fun observeRecentFocusSessions(limit: Int = 10): Flow<List<FocusSession>> {
        require(limit > 0) {
            "Limit must be greater than zero."
        }
        return dao.observeRecentFocusSessions(limit)
    }

    // Calculate focus minutes completed today.
    fun observeTodayFocusMinutes(
        clock: java.time.Clock = java.time.Clock.systemUTC(),
        zoneIdProvider: () -> ZoneId = { ZoneId.systemDefault() }
    ): Flow<Int> {
        return observeTodayFocusStats(clock, zoneIdProvider).map { it.totalFocusMinutes }
    }

    // Save one completed focus session.
    suspend fun completeFocusSession(durationMinutes: Int, sessionId: String): Boolean {

        require(durationMinutes > 0) {
            "Focus duration must be greater than zero."
        }
        require(sessionId.isNotBlank()) {
            "Session identifier must not be blank."
        }

        // Every 5 completed minutes earn 1 Sunlight.
        val sunlightEarned = durationMinutes / 5

        val session = FocusSession(
            sessionId = sessionId,
            durationMinutes = durationMinutes,
            sunlightEarned = sunlightEarned,
            completedAt = System.currentTimeMillis()
        )

        // The DAO records the session and updates player progress
        // together in one database transaction.
        return dao.recordCompletedSession(session)
    }

    // Observe active focus session.
    fun observeActiveFocusSession(): Flow<com.yug.focusisle.data.local.ActiveFocusSession?> {
        return dao.observeActiveFocusSession()
    }

    // Get active focus session snapshot.
    suspend fun getActiveFocusSession(): com.yug.focusisle.data.local.ActiveFocusSession? {
        return dao.getActiveFocusSession()
    }

    suspend fun completedSessionById(sessionId: String): FocusSession? =
        dao.completedSessionById(sessionId)

    suspend fun setDailyGoal(minutes: Int) {
        require(minutes in FocusOptions.goals)
        ensurePlayerProfile()
        check(dao.updateDailyGoal(minutes) == 1)
    }

    suspend fun saveReflection(sessionId: String, answer: String?): Boolean {
        require(answer == null || answer in FocusOptions.reflections)
        return dao.updateReflection(sessionId, answer) == 1
    }

    // Start an active focus session.
    suspend fun startActiveFocusSession(
        sessionId: String,
        durationMinutes: Int,
        deadlineElapsedRealtime: Long,
        remainingMillis: Long,
        bootCount: Int,
        intention: String? = null
    ): Boolean {
        require(intention == null || intention in FocusOptions.intentions)
        require(sessionId.isNotBlank()) { "Session identifier must not be blank." }
        require(durationMinutes > 0) { "Duration must be greater than zero." }

        val activeSession = com.yug.focusisle.data.local.ActiveFocusSession(
            id = 1,
            sessionId = sessionId,
            durationMinutes = durationMinutes,
            status = "RUNNING",
            deadlineElapsedRealtime = deadlineElapsedRealtime,
            remainingMillis = remainingMillis,
            bootCount = bootCount,
            createdAtEpochMillis = System.currentTimeMillis(),
            intention = intention
        )
        return dao.startWithPreferences(activeSession)
    }

    // Pause active focus session conditionally.
    suspend fun pauseActiveFocusSession(sessionId: String, remainingMillis: Long): Boolean {
        return dao.pauseSessionConditionally(sessionId, remainingMillis) > 0
    }

    // Pause current active focus session.
    suspend fun pauseActiveFocusSession(remainingMillis: Long) {
        val current = dao.getActiveFocusSession() ?: return
        pauseActiveFocusSession(current.sessionId, remainingMillis)
    }

    // Resume active focus session conditionally.
    suspend fun resumeActiveFocusSession(sessionId: String, deadlineElapsedRealtime: Long): Boolean {
        return dao.resumeSessionConditionally(sessionId, deadlineElapsedRealtime) > 0
    }

    // Resume current active focus session.
    suspend fun resumeActiveFocusSession(deadlineElapsedRealtime: Long) {
        val current = dao.getActiveFocusSession() ?: return
        resumeActiveFocusSession(current.sessionId, deadlineElapsedRealtime)
    }

    // Reset / abandon active focus session conditionally.
    suspend fun resetActiveFocusSession(sessionId: String): Boolean {
        return dao.deleteActiveSessionConditionally(sessionId) > 0
    }

    // Reset / abandon any active focus session unconditionally.
    suspend fun resetActiveFocusSession() {
        dao.deleteActiveFocusSession()
    }

    // Complete active focus session safely with strict validation.
    suspend fun completeActiveSessionSafely(
        durationMinutes: Int,
        sessionId: String,
        expectedBootCount: Int,
        currentElapsedRealtime: Long
    ): Boolean {
        require(durationMinutes > 0) { "Duration must be greater than zero." }
        require(sessionId.isNotBlank()) { "Session identifier must not be blank." }

        val sunlightEarned = durationMinutes / 5
        val session = FocusSession(
            sessionId = sessionId,
            durationMinutes = durationMinutes,
            sunlightEarned = sunlightEarned,
            // History uses the time the session was recorded, even for a delayed alarm.
            completedAt = System.currentTimeMillis()
        )
        return dao.completeActiveSessionSafely(session, expectedBootCount, currentElapsedRealtime)
    }

    // Complete active focus session and clear active record atomically (legacy/unconditional fallback if needed).
    suspend fun completeActiveFocusSession(durationMinutes: Int, sessionId: String): Boolean {
        require(durationMinutes > 0) { "Duration must be greater than zero." }
        require(sessionId.isNotBlank()) { "Session identifier must not be blank." }

        val sunlightEarned = durationMinutes / 5
        val session = FocusSession(
            sessionId = sessionId,
            durationMinutes = durationMinutes,
            sunlightEarned = sunlightEarned,
            completedAt = System.currentTimeMillis()
        )
        return dao.completeAndClearActiveSession(session)
    }

    fun observeFirstLight(): Flow<IslandProject?> =
        dao.observeProject(IslandProjectConfig.FIRST_LIGHT)

    suspend fun startFirstLight(): Boolean = chooseProject(IslandProjectConfig.FIRST_LIGHT)

    fun observeProjects(): Flow<List<IslandProject>> = dao.observeProjects()

    suspend fun chooseProject(id: String): Boolean = dao.chooseProject(id)

    // Observe owned island objects.
    fun observeOwnedIslandObjects(): Flow<List<com.yug.focusisle.data.local.OwnedIslandObject>> {
        return dao.observeOwnedIslandObjects()
    }

    // Observe total owned island objects count.
    fun observeTotalOwnedObjectsCount(): Flow<Int> {
        return dao.observeOwnedIslandObjects().map { it.size }
    }

    // Buy an island item from the catalog.
    suspend fun buyIslandItem(itemId: String): Boolean {
        val definition = com.yug.focusisle.data.model.IslandItemCatalog.getItem(itemId) ?: return false
        val instanceId = UUID.randomUUID().toString()
        val purchasedAt = System.currentTimeMillis()
        return dao.purchaseIslandItemTransaction(
            itemId = definition.itemId,
            cost = definition.cost,
            isUnique = definition.isUnique,
            instanceId = instanceId,
            purchasedAt = purchasedAt
        )
    }

    // Observe placed island objects.
    fun observePlacedObjects(): Flow<List<com.yug.focusisle.data.local.OwnedIslandObject>> {
        return dao.observePlacedObjects()
    }

    // Observe inventory (unplaced) island objects.
    fun observeInventoryObjects(): Flow<List<com.yug.focusisle.data.local.OwnedIslandObject>> {
        return dao.observeInventoryObjects()
    }

    // Place or move an owned object on the grid.
    suspend fun placeObject(instanceId: String, targetX: Int, targetY: Int): Boolean {
        require(instanceId.isNotBlank()) { "Instance ID must not be blank." }
        val allOwned = dao.getOwnedIslandObjectsSnapshot()
        val obj = allOwned.find { it.instanceId == instanceId } ?: return false
        val definition = com.yug.focusisle.data.model.IslandItemCatalog.getItem(obj.itemId) ?: return false

        return dao.placeOrMoveObjectTransaction(
            instanceId = instanceId,
            targetX = targetX,
            targetY = targetY,
            width = definition.width,
            height = definition.height
        )
    }

    // Return a placed object to inventory.
    suspend fun returnToInventory(instanceId: String): Boolean {
        require(instanceId.isNotBlank()) { "Instance ID must not be blank." }
        return dao.returnToInventoryTransaction(instanceId)
    }

    // Acknowledge level-up celebration.
    suspend fun acknowledgeLevelUp(level: Int) {
        dao.acknowledgeLevelUp(level)
    }
}
