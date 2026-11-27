package com.perch.timer

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * T-20: old databases are built with raw SQL (the exported 2.json, and 2.json minus `snooze` and `endElapsed`-era columns
 * for v1; 1.json was never exported), then opened through Room with the real migrations. Room validates the result
 * against the v3 schema on open, so a wrong column type or default fails here.
 */
@RunWith(RobolectricTestRunner::class)
class RoomMigrationTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    private val timerV1 = "CREATE TABLE IF NOT EXISTS `timer` (`id` INTEGER NOT NULL, `label` TEXT NOT NULL, `totalMs` INTEGER NOT NULL, `endAt` INTEGER, `pausedRemainingMs` INTEGER, PRIMARY KEY(`id`))"
    private val alarmsV1 = "CREATE TABLE IF NOT EXISTS `alarms` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `hour` INTEGER NOT NULL, `minute` INTEGER NOT NULL, `label` TEXT NOT NULL, `days` INTEGER NOT NULL, `enabled` INTEGER NOT NULL, `soundUri` TEXT)"

    private fun legacyDb(name: String, version: Int, vararg sql: String) {
        ctx.deleteDatabase(name)
        ctx.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
            sql.forEach(db::execSQL)
            db.version = version
        }
    }

    private fun open(name: String) = Room.databaseBuilder(ctx, TimerDatabase::class.java, name)
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3).allowMainThreadQueries().build()

    @Test fun migrate1To2To3_keepsRowsAndFillsDefaults() {
        legacyDb(
            "v1.db", 1, alarmsV1, timerV1,
            "INSERT INTO alarms (hour,minute,label,days,enabled,soundUri) VALUES (7,30,'work',62,1,NULL)",
            "INSERT INTO timer (id,label,totalMs,endAt,pausedRemainingMs) VALUES (0,'tea',300000,1700000000000,NULL)",
        )
        val db = open("v1.db")
        val a = runBlocking { db.dao().alarms() }.single()
        assertEquals(7, a.hour); assertEquals(30, a.minute); assertEquals("work", a.label); assertEquals(62, a.days)
        assertEquals(true, a.snooze) // 1->2 default
        assertNull(a.nextAt); assertNull(a.snoozeUntil) // 2->3
        val t = runBlocking { db.dao().timer() }!!
        assertEquals("tea", t.label); assertEquals(1_700_000_000_000L, t.endAt); assertNull(t.endElapsed)
        db.close()
    }

    @Test fun migrate2To3_keepsRows() {
        legacyDb(
            "v2.db", 2,
            "CREATE TABLE IF NOT EXISTS `alarms` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `hour` INTEGER NOT NULL, `minute` INTEGER NOT NULL, `label` TEXT NOT NULL, `days` INTEGER NOT NULL, `enabled` INTEGER NOT NULL, `soundUri` TEXT, `snooze` INTEGER NOT NULL)",
            timerV1,
            "INSERT INTO alarms (hour,minute,label,days,enabled,soundUri,snooze) VALUES (6,0,'',0,0,'content://s',0)",
        )
        val db = open("v2.db")
        val a = runBlocking { db.dao().alarms() }.single()
        assertEquals(false, a.snooze); assertEquals(false, a.enabled); assertEquals("content://s", a.soundUri)
        assertNull(a.nextAt); assertNull(a.snoozeUntil)
        db.close()
    }
}
