package dev.hossain.remotenotify.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import dev.hossain.remotenotify.notifier.NotifierType
import kotlinx.coroutines.flow.Flow

@Dao
interface AlertCheckLogDao {
    @Insert
    suspend fun insert(log: AlertCheckLogEntity)

    @Query(
        """
        SELECT * FROM alert_check_log
        ORDER BY checked_at DESC
    """,
    )
    fun getAllCheckLogs(): Flow<List<AlertCheckLogEntity>>

    @Query(
        """
        SELECT * FROM alert_check_log 
        WHERE alert_config_id = :alertConfigId 
        ORDER BY checked_at DESC 
        LIMIT 1
    """,
    )
    fun getLatestCheckForAlert(alertConfigId: Long): Flow<AlertCheckLogEntity?>

    /**
     * Returns the most recent check log for the given alert and notifier where the notification was
     * successfully sent.
     *
     * This is used to suppress duplicate threshold alerts per notifier without being affected by
     * more recent failed delivery attempts, other notifiers' deliveries, or non-triggered checks.
     */
    @Query(
        """
        SELECT * FROM alert_check_log
        WHERE alert_config_id = :alertConfigId
          AND notifier_type = :notifierType
          AND delivery_status = 'SENT'
        ORDER BY checked_at DESC
        LIMIT 1
    """,
    )
    fun getLatestSuccessfulCheckForAlertAndNotifier(
        alertConfigId: Long,
        notifierType: NotifierType,
    ): Flow<AlertCheckLogEntity?>

    @Query(
        """
        SELECT * FROM alert_check_log 
        WHERE alert_config_id = :alertConfigId 
        ORDER BY checked_at DESC
    """,
    )
    fun getCheckHistoryForAlert(alertConfigId: Long): Flow<List<AlertCheckLogEntity>>

    @Query("DELETE FROM alert_check_log WHERE alert_config_id = :alertConfigId")
    suspend fun deleteLogsForAlert(alertConfigId: Long)

    @Query("DELETE FROM alert_check_log")
    suspend fun deleteAllCheckLogs()

    @Query("SELECT COUNT(*) FROM alert_check_log")
    fun getCheckLogCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM alert_check_log WHERE delivery_status != 'NOT_TRIGGERED'")
    fun getTriggeredCheckLogCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM alert_check_log WHERE delivery_status = 'FAILED'")
    fun getFailedCheckLogCount(): Flow<Int>

    @Query(
        """
        SELECT * FROM alert_check_log 
        WHERE is_alert_triggered = 1 
        ORDER BY checked_at DESC
    """,
    )
    fun getTriggeredAlerts(): Flow<List<AlertCheckLogEntity>>

    @Query(
        """
        SELECT * FROM alert_check_log 
        ORDER BY checked_at DESC 
        LIMIT 1
    """,
    )
    fun getLatestCheckLog(): Flow<AlertCheckLogEntity?>

    @Transaction
    @Query(
        """
            SELECT * FROM alert_check_log
            ORDER BY checked_at DESC
            LIMIT :limit
        """,
    )
    fun getAllLogsWithConfig(limit: Int = 30): Flow<List<AlertLogWithConfig>>
}
