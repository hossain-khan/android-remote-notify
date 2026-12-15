package dev.hossain.remotenotify.db

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Room database for the weather alert app.
 * Mainly contains the cities with coordinates.
 *
 * - https://developer.android.com/training/data-storage/room
 */
@Database(
    entities = [AlertConfigEntity::class, AlertCheckLogEntity::class],
    version = 4,
    exportSchema = true,
    // https://developer.android.com/training/data-storage/room/migrating-db-versions
    // https://github.com/hossain-khan/android-weather-alert/issues/272#issuecomment-2629512823
    // https://medium.com/androiddevelopers/room-auto-migrations-d5370b0ca6eb
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
    ],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun notificationDao(): AlertConfigDao

    abstract fun alertCheckLogDao(): AlertCheckLogDao

    companion object {
        /**
         * Adds `delivery_status` to check logs and backfills existing rows from the legacy
         * `is_alert_triggered` / `notifier_type` columns.
         *
         * Legacy triggered rows are mapped to [AlertDeliveryStatus.UNCONFIRMED] rather than `SENT`:
         * the old worker marked non-throwing `sendNotification()` calls as triggered even when the
         * sender returned `false` (HTTP failure), so their delivery outcome cannot be trusted.
         */
        val MIGRATION_3_4 =
            object : Migration(3, 4) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE alert_check_log ADD COLUMN delivery_status TEXT NOT NULL DEFAULT 'NOT_TRIGGERED'",
                    )
                    db.execSQL(
                        """
                        UPDATE alert_check_log
                        SET delivery_status = CASE
                            WHEN is_alert_triggered = 1 THEN 'UNCONFIRMED'
                            WHEN notifier_type IS NOT NULL THEN 'SKIPPED'
                            ELSE 'NOT_TRIGGERED'
                        END
                        """.trimIndent(),
                    )
                }
            }
    }
}
