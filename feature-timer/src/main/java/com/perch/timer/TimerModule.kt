package com.perch.timer

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.perch.core.alarms.AlarmsReader
import com.perch.core.alarms.NextAlarm
import com.perch.core.settings.SettingsRepository
import com.perch.core.time.ClockTicker
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.Instant
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * B6: the soonest of the enabled alarms, pending snoozes and the running timer, from Room;
 * re-evaluated every minute so a fired repeating alarm moves on.
 */
class RoomAlarmsReader @Inject constructor(dao: TimerDao, ticker: ClockTicker) : AlarmsReader {
    override val nextAlarm: Flow<NextAlarm?> =
        combine(dao.observeAlarms(), dao.observeTimer(), ticker.now) { alarms, timer, now -> nextUp(alarms, timer, now) }
}

internal fun nextUp(alarms: List<AlarmEntity>, timer: TimerEntity?, now: ZonedDateTime): NextAlarm? {
    fun at(ms: Long) = Instant.ofEpochMilli(ms).atZone(now.zone)
    val candidates = alarms.filter { it.enabled }.map { NextAlarm(it.next(now), it.label.ifBlank { "Alarm" }) } +
        alarms.mapNotNull { a -> a.snoozeUntil?.let { NextAlarm(at(it), "${a.label.ifBlank { "Alarm" }} (snoozed)") } } +
        listOfNotNull(timer?.endAt?.let { NextAlarm(at(it), timer.label.ifBlank { "Timer" }) })
    return candidates.filter { !it.time.isBefore(now) }.minByOrNull { it.time }
}

internal val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE alarms ADD COLUMN snooze INTEGER NOT NULL DEFAULT 1")
    }
}

/** C3, C4, C13: nullable columns, so existing rows read as "not scheduled / no snooze / no elapsed end". */
internal val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE alarms ADD COLUMN nextAt INTEGER")
        db.execSQL("ALTER TABLE alarms ADD COLUMN snoozeUntil INTEGER")
        db.execSQL("ALTER TABLE timer ADD COLUMN endElapsed INTEGER")
    }
}

@Module
@InstallIn(SingletonComponent::class)
object TimerDbModule {
    @Provides @Singleton
    fun db(@ApplicationContext context: Context): TimerDatabase {
        // Device-protected storage so alarms can be re-armed and fire before first unlock (direct boot).
        val de = context.createDeviceProtectedStorageContext()
        de.moveDatabaseFrom(context, "timer.db") // no-op once moved; carries over DBs from builds before direct boot
        return Room.databaseBuilder(de, TimerDatabase::class.java, "timer.db").addMigrations(MIGRATION_1_2, MIGRATION_2_3).build()
    }

    @Provides
    fun dao(db: TimerDatabase): TimerDao = db.dao()
}

@Module
@InstallIn(SingletonComponent::class)
interface TimerBindingsModule {
    @Binds
    fun alarmsReader(impl: RoomAlarmsReader): AlarmsReader
}

/** For receivers and the service (no @AndroidEntryPoint, same pattern as :core PageScaffold). */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface TimerEntryPoint {
    fun scheduler(): AlarmScheduler
    fun settings(): SettingsRepository
}

internal fun Context.timerDeps(): TimerEntryPoint =
    EntryPointAccessors.fromApplication(applicationContext, TimerEntryPoint::class.java)
