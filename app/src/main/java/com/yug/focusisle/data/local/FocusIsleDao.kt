
package com.yug.focusisle.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.yug.focusisle.data.model.IslandProjectConfig
import kotlinx.coroutines.flow.Flow

@Dao
abstract class FocusIsleDao {

    // 1. Observe the player's profile.
    @Query("SELECT * FROM player_profile WHERE id = 1")
    abstract fun observePlayerProfile(): Flow<PlayerProfile?>

    // 2. Observe all completed focus sessions.
    @Query("SELECT * FROM focus_sessions ORDER BY completedAt DESC")
    abstract fun observeAllFocusSessions(): Flow<List<FocusSession>>

    // 3. Insert the default player profile if it doesn't exist.
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertDefaultProfile(profile: PlayerProfile)

    // 3b. Get snapshot of player profile.
    @Query("SELECT * FROM player_profile WHERE id = 1")
    abstract suspend fun getPlayerProfileSnapshot(): PlayerProfile?

    // 4. Insert a completed focus session.
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertFocusSession(session: FocusSession): Long

    // 5. Update the player's progress.
    @Query("""
        UPDATE player_profile
        SET sunlight = sunlight + :sunlightEarned,
            totalFocusMinutes = totalFocusMinutes + :focusMinutes,
            islandLevel = :newLevel
        WHERE id = 1
    """)
    abstract suspend fun updatePlayerProgress(
        sunlightEarned: Int,
        focusMinutes: Int,
        newLevel: Int
    )

    // 6. Observe focus minutes within a date range.
    @Query("""
        SELECT COALESCE(SUM(durationMinutes), 0)
        FROM focus_sessions
        WHERE completedAt >= :startTime
        AND completedAt < :endTime
    """)
    abstract fun observeFocusMinutesBetween(
        startTime: Long,
        endTime: Long
    ): Flow<Int>

    // 7. Observe focus sessions within a timestamp range.
    @Query("""
        SELECT * FROM focus_sessions
        WHERE completedAt >= :startTime
        AND completedAt < :endTime
        ORDER BY completedAt DESC
    """)
    abstract fun observeFocusSessionsBetween(
        startTime: Long,
        endTime: Long
    ): Flow<List<FocusSession>>

    // 8. Observe recent focus sessions with a configurable limit.
    @Query("""
        SELECT * FROM focus_sessions
        ORDER BY completedAt DESC
        LIMIT :limit
    """)
    abstract fun observeRecentFocusSessions(
        limit: Int
    ): Flow<List<FocusSession>>

    @Query("SELECT * FROM island_projects WHERE projectId = :id")
    abstract fun observeProject(id: String): Flow<IslandProject?>

    @Query("SELECT * FROM island_projects WHERE projectId = :id")
    abstract suspend fun getProject(id: String): IslandProject?

    @Query("SELECT EXISTS(SELECT 1 FROM owned_island_objects WHERE itemId = :itemId)")
    abstract suspend fun ownsItem(itemId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertProject(project: IslandProject): Long

    @Update
    abstract suspend fun updateProject(project: IslandProject): Int

    @Query("SELECT * FROM island_projects ORDER BY projectId")
    abstract fun observeProjects(): Flow<List<IslandProject>>

    @Query("SELECT * FROM island_projects")
    abstract suspend fun projectSnapshot(): List<IslandProject>

    @Query("UPDATE island_projects SET selected = 0 WHERE selected = 1")
    protected abstract suspend fun deselectProjects()

    // Selection and session starts serialize through Room, including after a process restart.
    @Transaction
    open suspend fun chooseProject(id: String): Boolean {
        val spec = IslandProjectConfig.find(id) ?: return false
        if (getActiveFocusSession() != null) return false
        if (spec.itemId != null && !ownsItem(spec.itemId)) return false
        val old = getProject(id)
        if (old?.completedAt != null || old?.selected == true) return false
        deselectProjects()
        if (old == null) {
            check(insertProject(IslandProject(id, selected = true)) != -1L)
        } else {
            check(updateProject(old.copy(selected = true)) == 1)
        }
        return true
    }

    @Query("DELETE FROM island_projects")
    abstract suspend fun clearProjects()

    // 9. Record a completed session as one transaction.
    @Transaction
    open suspend fun recordCompletedSession(session: FocusSession): Boolean {

        // Make sure the player profile exists.
        insertDefaultProfile(PlayerProfile())

        // Save the session history. Returns -1L if duplicate sessionId.
        val insertedRowId = insertFocusSession(session)

        // Only update player progress if the session insertion was genuinely new.
        if (insertedRowId != -1L) {
            val currentProfile = getPlayerProfileSnapshot() ?: PlayerProfile()
            val newTotalMinutes = currentProfile.totalFocusMinutes + session.durationMinutes
            val newLevel = com.yug.focusisle.data.model.IslandProgressionConfig.calculateLevel(newTotalMinutes)

            updatePlayerProgress(
                sunlightEarned = session.sunlightEarned,
                focusMinutes = session.durationMinutes,
                newLevel = newLevel
            )
            val rows = projectSnapshot()
            val project = IslandProjectConfig.current(rows)
            if (project != null) {
                val advanced = IslandProjectConfig.advance(project, session)
                if (advanced != project) {
                    if (rows.isEmpty()) check(insertProject(advanced) != -1L)
                    else check(updateProject(advanced) == 1)
                }
            }
            return true
        }
        return false
    }

    // 10. Observe the active focus session.
    @Query("SELECT * FROM active_focus_sessions WHERE id = 1")
    abstract fun observeActiveFocusSession(): Flow<ActiveFocusSession?>

    // 11. Get the active focus session snapshot.
    @Query("SELECT * FROM active_focus_sessions WHERE id = 1")
    abstract suspend fun getActiveFocusSession(): ActiveFocusSession?

    @Query("SELECT * FROM focus_sessions WHERE sessionId = :sessionId LIMIT 1")
    abstract suspend fun completedSessionById(sessionId: String): FocusSession?

    // id = 1 is the single active slot. A second start must never replace it.
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertActiveIfEmpty(session: ActiveFocusSession): Long

    @Query("UPDATE player_profile SET dailyGoalMinutes = :minutes WHERE id = 1")
    abstract suspend fun updateDailyGoal(minutes: Int): Int

    @Query("UPDATE player_profile SET lastFocusMinutes = :minutes WHERE id = 1")
    abstract suspend fun rememberDuration(minutes: Int): Int

    @Query("UPDATE focus_sessions SET reflection = :answer WHERE sessionId = :sessionId")
    abstract suspend fun updateReflection(sessionId: String, answer: String?): Int

    @Transaction
    open suspend fun startWithPreferences(session: ActiveFocusSession): Boolean {
        if (insertActiveIfEmpty(session) == -1L) return false
        insertDefaultProfile(PlayerProfile())
        check(rememberDuration(session.durationMinutes) == 1)
        return true
    }

    // 12. Insert or replace active focus session.
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertActiveFocusSession(session: ActiveFocusSession)

    // 13. Delete active focus session.
    @Query("DELETE FROM active_focus_sessions WHERE id = 1")
    abstract suspend fun deleteActiveFocusSession()

    // 14. Complete session and clear active session atomically.
    @Transaction
    open suspend fun completeAndClearActiveSession(session: FocusSession): Boolean {
        val active = getActiveFocusSession() ?: return false
        if (active.sessionId != session.sessionId) return false
        val recorded = recordCompletedSession(session.copy(intention = active.intention))
        deleteActiveSessionConditionally(active.sessionId)
        return recorded
    }

    // 15. Conditional pause session.
    @Query("UPDATE active_focus_sessions SET status = 'PAUSED', remainingMillis = :remainingMillis, deadlineElapsedRealtime = NULL WHERE id = 1 AND sessionId = :sessionId AND status = 'RUNNING'")
    abstract suspend fun pauseSessionConditionally(sessionId: String, remainingMillis: Long): Int

    // 16. Conditional resume session.
    @Query("UPDATE active_focus_sessions SET status = 'RUNNING', deadlineElapsedRealtime = :deadlineElapsedRealtime WHERE id = 1 AND sessionId = :sessionId AND status = 'PAUSED'")
    abstract suspend fun resumeSessionConditionally(sessionId: String, deadlineElapsedRealtime: Long): Int

    // 17. Conditional delete session.
    @Query("DELETE FROM active_focus_sessions WHERE id = 1 AND sessionId = :sessionId")
    abstract suspend fun deleteActiveSessionConditionally(sessionId: String): Int

    // 18. Safe completion transaction with strict validations.
    @Transaction
    open suspend fun completeActiveSessionSafely(
        session: FocusSession,
        expectedBootCount: Int,
        currentElapsedRealtime: Long
    ): Boolean {
        val active = getActiveFocusSession() ?: return false
        if (active.sessionId != session.sessionId) return false
        if (active.status != "RUNNING") return false
        if (active.durationMinutes != session.durationMinutes) return false
        if (session.sunlightEarned != active.durationMinutes / 5) return false
        if (active.bootCount != expectedBootCount) return false
        if (active.deadlineElapsedRealtime == null || active.deadlineElapsedRealtime > currentElapsedRealtime) return false

        // The persisted intention is authoritative even when the receiver wins.
        val recorded = recordCompletedSession(session.copy(intention = active.intention))
        deleteActiveSessionConditionally(session.sessionId)
        return recorded
    }

    // 19. Observe owned island objects.
    @Query("SELECT * FROM owned_island_objects ORDER BY purchasedAt DESC")
    abstract fun observeOwnedIslandObjects(): Flow<List<OwnedIslandObject>>

    // 20. Get owned island objects snapshot.
    @Query("SELECT * FROM owned_island_objects")
    abstract suspend fun getOwnedIslandObjectsSnapshot(): List<OwnedIslandObject>

    // 21. Insert owned island object.
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertOwnedObject(ownedObject: OwnedIslandObject)

    // 22. Deduct player sunlight if sufficient balance exists.
    @Query("""
        UPDATE player_profile
        SET sunlight = sunlight - :cost
        WHERE id = 1 AND sunlight >= :cost
    """)
    abstract suspend fun deductPlayerSunlight(cost: Int): Int

    // 23. Transaction-safe island item purchase.
    @Transaction
    open suspend fun purchaseIslandItemTransaction(
        itemId: String,
        cost: Int,
        isUnique: Boolean,
        instanceId: String,
        purchasedAt: Long
    ): Boolean {
        insertDefaultProfile(PlayerProfile())
        val ownedObjects = getOwnedIslandObjectsSnapshot()
        if (isUnique && ownedObjects.any { it.itemId == itemId }) {
            return false
        }
        val rowsUpdated = deductPlayerSunlight(cost)
        if (rowsUpdated <= 0) {
            return false
        }
        val ownedObject = OwnedIslandObject(
            instanceId = instanceId,
            itemId = itemId,
            purchasedAt = purchasedAt,
            gridX = null,
            gridY = null
        )
        insertOwnedObject(ownedObject)
        return true
    }

    // 24. Observe placed island objects.
    @Query("SELECT * FROM owned_island_objects WHERE gridX IS NOT NULL AND gridY IS NOT NULL")
    abstract fun observePlacedObjects(): Flow<List<OwnedIslandObject>>

    // 25. Observe unplaced inventory island objects.
    @Query("SELECT * FROM owned_island_objects WHERE gridX IS NULL OR gridY IS NULL")
    abstract fun observeInventoryObjects(): Flow<List<OwnedIslandObject>>

    // 26. Update object grid position.
    @Query("UPDATE owned_island_objects SET gridX = :gridX, gridY = :gridY WHERE instanceId = :instanceId")
    abstract suspend fun updateObjectPosition(instanceId: String, gridX: Int?, gridY: Int?)

    // 27. Transaction-safe placement or movement of an owned object.
    @Transaction
    open suspend fun placeOrMoveObjectTransaction(
        instanceId: String,
        targetX: Int,
        targetY: Int,
        width: Int,
        height: Int
    ): Boolean {
        if (targetX < 0 || targetY < 0 || targetX + width > 8 || targetY + height > 8) {
            return false
        }
        val allObjects = getOwnedIslandObjectsSnapshot()
        val targetObj = allObjects.find { it.instanceId == instanceId } ?: return false

        // Check collision with other placed objects
        for (obj in allObjects) {
            if (obj.instanceId != instanceId && obj.gridX != null && obj.gridY != null) {
                val def = com.yug.focusisle.data.model.IslandItemCatalog.getItem(obj.itemId) ?: continue
                val otherX = obj.gridX
                val otherY = obj.gridY
                val otherW = def.width
                val otherH = def.height

                if (targetX < otherX + otherW && targetX + width > otherX &&
                    targetY < otherY + otherH && targetY + height > otherY) {
                    return false
                }
            }
        }

        updateObjectPosition(instanceId, targetX, targetY)
        return true
    }

    // 28. Transaction-safe return to inventory.
    @Transaction
    open suspend fun returnToInventoryTransaction(instanceId: String): Boolean {
        val allObjects = getOwnedIslandObjectsSnapshot()
        if (allObjects.any { it.instanceId == instanceId }) {
            updateObjectPosition(instanceId, null, null)
            return true
        }
        return false
    }

    // 29. Acknowledge level-up celebration.
    @Query("UPDATE player_profile SET lastAcknowledgedLevel = :level WHERE id = 1 AND lastAcknowledgedLevel < :level")
    abstract suspend fun acknowledgeLevelUp(level: Int): Int

    // 30. Reconcile existing player island level based on total focus minutes.
    @Query("UPDATE player_profile SET islandLevel = :newLevel WHERE id = 1 AND islandLevel < :newLevel")
    abstract suspend fun reconcileIslandLevel(newLevel: Int): Int

    // 31. Debug table clearing helpers.
    @Query("DELETE FROM player_profile")
    abstract suspend fun clearPlayerProfile()

    @Query("DELETE FROM focus_sessions")
    abstract suspend fun clearFocusSessions()

    @Query("DELETE FROM owned_island_objects")
    abstract suspend fun clearOwnedObjects()

    @Query("DELETE FROM active_focus_sessions")
    abstract suspend fun clearActiveSessions()
}
