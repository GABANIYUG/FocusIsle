package com.yug.focusisle.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PlayerProfile::class,
        FocusSession::class,
        ActiveFocusSession::class,
        OwnedIslandObject::class,
        IslandProject::class
    ],
    version = 9,
    exportSchema = false
)
abstract class FocusIsleDatabase : RoomDatabase() {

    abstract fun focusIsleDao(): FocusIsleDao

    companion object {

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. Add column with default empty string for existing rows
                db.execSQL("ALTER TABLE focus_sessions ADD COLUMN sessionId TEXT NOT NULL DEFAULT ''")

                // 2. Ensure all existing legacy rows get a unique session identifier
                db.execSQL("UPDATE focus_sessions SET sessionId = 'legacy_' || id WHERE sessionId = ''")

                // 3. Create the unique index on sessionId
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_focus_sessions_sessionId` ON `focus_sessions` (`sessionId`)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `active_focus_sessions` (
                        `id` INTEGER NOT NULL,
                        `sessionId` TEXT NOT NULL,
                        `durationMinutes` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `deadlineElapsedRealtime` INTEGER,
                        `remainingMillis` INTEGER NOT NULL,
                        `bootCount` INTEGER NOT NULL,
                        `createdAtEpochMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                """)
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `owned_island_objects` (
                        `instanceId` TEXT NOT NULL,
                        `itemId` TEXT NOT NULL,
                        `purchasedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`instanceId`)
                    )
                """)
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE owned_island_objects ADD COLUMN gridX INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE owned_island_objects ADD COLUMN gridY INTEGER DEFAULT NULL")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE player_profile ADD COLUMN lastAcknowledgedLevel INTEGER NOT NULL DEFAULT 1")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE active_focus_sessions ADD COLUMN intention TEXT")
                db.execSQL("ALTER TABLE focus_sessions ADD COLUMN intention TEXT")
                db.execSQL("ALTER TABLE focus_sessions ADD COLUMN reflection TEXT")
                db.execSQL("ALTER TABLE player_profile ADD COLUMN dailyGoalMinutes INTEGER NOT NULL DEFAULT 60")
                db.execSQL("ALTER TABLE player_profile ADD COLUMN lastFocusMinutes INTEGER NOT NULL DEFAULT 25")
                db.execSQL("""
                    UPDATE player_profile SET lastFocusMinutes = COALESCE(
                        (SELECT durationMinutes FROM active_focus_sessions
                         WHERE id = 1 AND durationMinutes IN (15,25,45,60)),
                        (SELECT durationMinutes FROM focus_sessions
                         WHERE durationMinutes IN (15,25,45,60) ORDER BY completedAt DESC, id DESC LIMIT 1),
                        25
                    ) WHERE id = 1
                """)
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS island_projects (
                        projectId TEXT NOT NULL PRIMARY KEY,
                        minutes INTEGER NOT NULL,
                        lastSessionId TEXT,
                        lastCredit INTEGER NOT NULL,
                        completedAt INTEGER
                    )
                """)
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE island_projects ADD COLUMN selected INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE island_projects SET selected = 1 WHERE projectId = 'first_light' AND completedAt IS NULL")
            }
        }

        @Volatile
        private var INSTANCE: FocusIsleDatabase? = null

        @Volatile
        private var DEMO_INSTANCE: FocusIsleDatabase? = null

        fun getDatabase(context: Context): FocusIsleDatabase {
            val isDemo = try {
                com.yug.focusisle.debug.DebugPreferences.isDemoMode(context)
            } catch (_: Throwable) {
                false
            }

            if (isDemo) {
                return DEMO_INSTANCE ?: synchronized(this) {
                    DEMO_INSTANCE ?: Room.databaseBuilder(
                        context.applicationContext,
                        FocusIsleDatabase::class.java,
                        "focusisle_demo_database"
                    )
                        .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9)
                        .build().also { DEMO_INSTANCE = it }
                }
            } else {
                return INSTANCE ?: synchronized(this) {
                    INSTANCE ?: Room.databaseBuilder(
                        context.applicationContext,
                        FocusIsleDatabase::class.java,
                        "focusisle_database"
                    )
                        .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9)
                        .build().also { INSTANCE = it }
                }
            }
        }
    }
}
