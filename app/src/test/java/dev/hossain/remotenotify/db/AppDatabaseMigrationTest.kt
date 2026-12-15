package dev.hossain.remotenotify.db

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppDatabaseMigrationTest {
    private lateinit var context: Context
    private lateinit var helper: SupportSQLiteOpenHelper
    private lateinit var database: SupportSQLiteDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(TEST_DB)

        val config =
            SupportSQLiteOpenHelper.Configuration
                .builder(context)
                .name(TEST_DB)
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(3) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            createVersion3Schema(db)
                        }

                        override fun onUpgrade(
                            db: SupportSQLiteDatabase,
                            oldVersion: Int,
                            newVersion: Int,
                        ) = Unit
                    },
                ).build()

        helper = FrameworkSQLiteOpenHelperFactory().create(config)
        database = helper.writableDatabase
    }

    @After
    fun tearDown() {
        helper.close()
        context.deleteDatabase(TEST_DB)
    }

    @Test
    fun `migrate 3 to 4 marks legacy triggered rows unconfirmed and backfills other statuses`() {
        insertV3Log(id = 1L, checkedAt = 1_000L, triggered = true, notifierType = "EMAIL")
        insertV3Log(id = 2L, checkedAt = 2_000L, triggered = false, notifierType = null)
        insertV3Log(id = 3L, checkedAt = 3_000L, triggered = false, notifierType = "EMAIL")

        AppDatabase.MIGRATION_3_4.migrate(database)

        val statuses = mutableListOf<Pair<Long, String>>()
        database.query("SELECT id, delivery_status FROM alert_check_log ORDER BY id").use { cursor ->
            while (cursor.moveToNext()) {
                statuses.add(cursor.getLong(0) to cursor.getString(1))
            }
        }

        // Legacy triggered rows are not trusted as SENT because the old worker recorded
        // non-throwing HTTP failures as triggered. They must not suppress retries after upgrade.
        assertThat(statuses)
            .containsExactly(
                1L to "UNCONFIRMED",
                2L to "NOT_TRIGGERED",
                3L to "SKIPPED",
            ).inOrder()
    }

    @Test
    fun `migrate 3 to 4 adds non-null delivery status column with default`() {
        AppDatabase.MIGRATION_3_4.migrate(database)

        var columnName: String? = null
        var notNull = false
        var defaultValue: String? = null
        database.query("PRAGMA table_info(alert_check_log)").use { cursor ->
            while (cursor.moveToNext()) {
                if (cursor.getString(1) == "delivery_status") {
                    columnName = cursor.getString(1)
                    notNull = cursor.getInt(3) == 1
                    defaultValue = cursor.getString(4)
                }
            }
        }

        assertThat(columnName).isEqualTo("delivery_status")
        assertThat(notNull).isTrue()
        assertThat(defaultValue).isEqualTo("'NOT_TRIGGERED'")
    }

    private fun createVersion3Schema(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `alert_config` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `type` TEXT NOT NULL,
                `battery_percentage` INTEGER NOT NULL DEFAULT -1,
                `storage_min_space_gb` INTEGER NOT NULL DEFAULT -1,
                `alert_mode` TEXT NOT NULL DEFAULT 'THRESHOLD',
                `created_on` INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `alert_check_log` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `alert_config_id` INTEGER NOT NULL,
                `checked_at` INTEGER NOT NULL,
                `alert_state_value` INTEGER NOT NULL,
                `is_alert_triggered` INTEGER NOT NULL,
                `alert_type` TEXT NOT NULL,
                `notifier_type` TEXT,
                FOREIGN KEY(`alert_config_id`) REFERENCES `alert_config`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_alert_check_log_alert_config_id` ON `alert_check_log` (`alert_config_id`)",
        )
        db.execSQL(
            "INSERT INTO alert_config (id, type, battery_percentage, storage_min_space_gb, alert_mode, created_on) " +
                "VALUES (1, 'BATTERY', 20, 0, 'THRESHOLD', 1000)",
        )
    }

    private fun insertV3Log(
        id: Long,
        checkedAt: Long,
        triggered: Boolean,
        notifierType: String?,
    ) {
        val triggeredValue = if (triggered) 1 else 0
        val notifierValue = notifierType?.let { "'$it'" } ?: "NULL"
        database.execSQL(
            "INSERT INTO alert_check_log " +
                "(id, alert_config_id, checked_at, alert_state_value, is_alert_triggered, alert_type, notifier_type) " +
                "VALUES ($id, 1, $checkedAt, 15, $triggeredValue, 'BATTERY', $notifierValue)",
        )
    }

    private companion object {
        const val TEST_DB = "migration-test.db"
    }
}
