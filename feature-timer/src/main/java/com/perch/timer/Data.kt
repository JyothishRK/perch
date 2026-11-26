package com.perch.timer

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow
import java.time.LocalTime
import java.time.ZonedDateTime

@Entity(tableName = "alarms")
data class AlarmEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val hour: Int,
    val minute: Int,
    val label: String = "",
    /** See [daysOf]; 0 = one-shot. */
    val days: Int = 0,
    val enabled: Boolean = true,
    /** null = SettingsRepository.alarmSoundUri, else system default alarm. */
    val soundUri: String? = null,
    /** false = no Snooze button or notification action while this alarm rings. */
    val snooze: Boolean = true,
) {
    fun next(now: ZonedDateTime): ZonedDateTime = nextOccurrence(LocalTime.of(hour, minute), daysOf(days), now)
}

/** Single row (id 0). Running: endAt set. Paused: pausedRemainingMs set. No row: idle. */
@Entity(tableName = "timer")
data class TimerEntity(
    @PrimaryKey val id: Int = 0,
    val label: String,
    val totalMs: Long,
    val endAt: Long?,
    val pausedRemainingMs: Long?,
) {
    fun remainingAt(nowMs: Long): Long = endAt?.let { remainingMs(it, nowMs) } ?: pausedRemainingMs ?: totalMs
}

@Dao
interface TimerDao {
    @Query("SELECT * FROM alarms ORDER BY hour, minute")
    fun observeAlarms(): Flow<List<AlarmEntity>>

    @Query("SELECT * FROM alarms")
    suspend fun alarms(): List<AlarmEntity>

    @Query("SELECT * FROM alarms WHERE id = :id")
    suspend fun alarm(id: Int): AlarmEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAlarm(alarm: AlarmEntity): Long

    @Delete
    suspend fun deleteAlarm(alarm: AlarmEntity)

    @Query("SELECT * FROM timer WHERE id = 0")
    fun observeTimer(): Flow<TimerEntity?>

    @Query("SELECT * FROM timer WHERE id = 0")
    suspend fun timer(): TimerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setTimer(timer: TimerEntity)

    @Query("DELETE FROM timer")
    suspend fun clearTimer()
}

@Database(entities = [AlarmEntity::class, TimerEntity::class], version = 2, exportSchema = false)
abstract class TimerDatabase : RoomDatabase() {
    abstract fun dao(): TimerDao
}
