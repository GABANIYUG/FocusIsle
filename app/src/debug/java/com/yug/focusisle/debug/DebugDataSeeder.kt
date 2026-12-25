package com.yug.focusisle.debug

import com.yug.focusisle.data.local.FocusIsleDao
import com.yug.focusisle.data.local.FocusSession
import com.yug.focusisle.data.local.OwnedIslandObject
import com.yug.focusisle.data.local.PlayerProfile
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

object DebugDataSeeder {

    suspend fun loadCompleteDemoProfile(dao: FocusIsleDao) {
        dao.clearProjects()
        dao.clearPlayerProfile()
        dao.clearFocusSessions()
        dao.clearOwnedObjects()
        dao.clearActiveSessions()

        // 1. Insert PlayerProfile: totalFocusMinutes = 1500, islandLevel = 5, sunlight = 45, lastAcknowledgedLevel = 5
        val profile = PlayerProfile(
            id = 1,
            sunlight = 45,
            totalFocusMinutes = 1500,
            islandLevel = 5,
            lastAcknowledgedLevel = 5
        )
        dao.insertDefaultProfile(profile)

        // 2. Generate 57 completed focus sessions totaling 1500 lifetime minutes and 300 Sunlight earned
        val zone = ZoneId.systemDefault()
        val now = LocalDate.now(zone)
        val sessions = mutableListOf<FocusSession>()

        fun addSession(daysAgo: Long, duration: Int) {
            val millis = now.minusDays(daysAgo).atStartOfDay(zone).toInstant().toEpochMilli() + 3600_000L
            sessions.add(
                FocusSession(
                    sessionId = UUID.randomUUID().toString(),
                    durationMinutes = duration,
                    sunlightEarned = duration / 5,
                    completedAt = millis
                )
            )
        }

        // Last 7 calendar days (285 minutes, 10 sessions, 57 sunlight)
        addSession(0, 25)
        addSession(0, 15)
        addSession(1, 60)
        addSession(2, 15)
        addSession(3, 25)
        addSession(3, 25)
        addSession(3, 25)
        addSession(4, 45)
        addSession(6, 25)
        addSession(6, 25)

        // Older records (1215 minutes, 47 sessions, 243 sunlight)
        for (i in 0 until 45) {
            val daysAgo = 7L + (i % 24)
            addSession(daysAgo, 25)
        }
        addSession(8, 45)
        addSession(15, 45)

        for (session in sessions) {
            dao.insertFocusSession(session)
        }

        // 3. Generate 8 owned island objects (6 placed, 2 unplaced)
        val ownedItems = listOf(
            Triple("tree", 1, 5),
            Triple("tree", 4, 6),
            Triple("tree", null, null),
            Triple("garden", 5, 4),
            Triple("garden", null, null),
            Triple("cottage", 3, 3),
            Triple("library", 1, 1),
            Triple("lighthouse", 6, 1)
        )

        for ((itemId, gx, gy) in ownedItems) {
            dao.insertOwnedObject(
                OwnedIslandObject(
                    instanceId = UUID.randomUUID().toString(),
                    itemId = itemId,
                    purchasedAt = System.currentTimeMillis() - 86400_000L,
                    gridX = gx,
                    gridY = gy
                )
            )
        }
    }

    suspend fun resetDemoData(dao: FocusIsleDao) {
        dao.clearProjects()
        dao.clearPlayerProfile()
        dao.clearFocusSessions()
        dao.clearOwnedObjects()
        dao.clearActiveSessions()
        dao.insertDefaultProfile(PlayerProfile(id = 1, sunlight = 0, totalFocusMinutes = 0, islandLevel = 1, lastAcknowledgedLevel = 1))
    }
}
