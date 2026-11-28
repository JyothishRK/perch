package com.perch.core.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey

import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.perch.core.pages.Page
import com.perch.core.pages.savedPage
import com.perch.core.pages.visiblePages


import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton

enum class PhotoSource { LOCAL_FOLDER, AMBIENT }

/** When the app keeps the screen awake while it is in front. */
enum class KeepScreenOn { ALWAYS, WHEN_CHARGING }

/** UX7: how clock times are written. SYSTEM follows the phone's 12/24 h setting. */
enum class TimeFormatPref { SYSTEM, H12, H24 }

// A corrupt file would otherwise throw on every read and crash-loop the app: start from defaults instead.
private val Context.settingsDataStore by preferencesDataStore(
    "settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** All non-secret app settings. Secrets go in [com.perch.core.secret.SecretStore]. */
@Singleton
class SettingsRepository internal constructor(private val store: DataStore<Preferences>) {
    @Inject constructor(@ApplicationContext context: Context) : this(context.settingsDataStore)

    private object K {
        val lastPage = intPreferencesKey("last_page") // up to 3.0: the pager index, read once for migration
        val lastPageName = stringPreferencesKey("last_page_name")
        val hiddenPages = stringSetPreferencesKey("hidden_pages")
        val idleReturnMin = intPreferencesKey("idle_return_min")
        val claudeEnabled = booleanPreferencesKey("claude_enabled")
        val photoSource = stringPreferencesKey("photo_source")
        val photoFolderUri = stringPreferencesKey("photo_folder_uri")
        val photoIntervalSec = intPreferencesKey("photo_interval_sec")
        val photoShuffle = booleanPreferencesKey("photo_shuffle")
        val alarmSoundUri = stringPreferencesKey("alarm_sound_uri")
        val nightStart = intPreferencesKey("night_start_min")
        val nightEnd = intPreferencesKey("night_end_min")
        val nightDimEnabled = booleanPreferencesKey("night_dim_enabled")
        val claudeOrgUuid = stringPreferencesKey("claude_org_uuid")
        val claudePlanName = stringPreferencesKey("claude_plan_name")
        val keepScreenOn = stringPreferencesKey("keep_screen_on")
        val nightBrightness = floatPreferencesKey("night_brightness")
        val timeFormat = stringPreferencesKey("time_format")
        val onboardingDone = booleanPreferencesKey("onboarding_done")
        val gestureHintShown = booleanPreferencesKey("gesture_hint_shown")
        val lastSeenVersion = longPreferencesKey("last_seen_version_code")
    }

    private fun <T> read(f: (Preferences) -> T): Flow<T> =
        store.data
            .catch { if (it is IOException) emit(emptyPreferences()) else throw it } // unreadable: use defaults
            .map(f)
            .distinctUntilChanged()
    private suspend fun <T> write(key: Preferences.Key<T>, value: T?) {
        store.edit { if (value == null) it.remove(key) else it[key] = value }
    }

    /** The page shown last, by name so it survives pages being hidden or shown (UX10). */
    val lastPage: Flow<Page> = read { p -> savedPage(p[K.lastPageName], p[K.lastPage]) }

    suspend fun setLastPage(value: Page) = write(K.lastPageName, value.name)

    /** Pages the user hid in Settings > Pages. Never contains the Clock. */
    val hiddenPages: Flow<Set<Page>> = read(::hiddenFrom)
    suspend fun setPageHidden(page: Page, hidden: Boolean) {
        if (page == Page.CLOCK) return
        store.edit { p ->
            val now = hiddenFrom(p).let { if (hidden) it + page else it - page }
            p[K.hiddenPages] = now.map { it.name }.toSet()
        }
    }
    private fun hiddenFrom(p: Preferences): Set<Page> =
        p[K.hiddenPages].orEmpty().mapNotNull { n -> Page.entries.firstOrNull { it.name == n } }.toSet() - Page.CLOCK

    /** The pager's pages, in order (UX10). One read, so the first frame can use it. */
    val visiblePages: Flow<List<Page>> = read { p -> visiblePages(hiddenFrom(p), p[K.claudeEnabled] ?: false) }

    /** Minutes without a touch before the pager goes back to the Clock; 0 = off (the default). */
    val idleReturnMin: Flow<Int> = read { (it[K.idleReturnMin] ?: 0).takeIf { m -> m in IDLE_RETURN_CHOICES } ?: 0 }
    suspend fun setIdleReturnMin(value: Int) = write(K.idleReturnMin, value.takeIf { it in IDLE_RETURN_CHOICES } ?: 0)

    val claudeEnabled: Flow<Boolean> = read { it[K.claudeEnabled] ?: false }
    suspend fun setClaudeEnabled(value: Boolean) = write(K.claudeEnabled, value)

    val photoSource: Flow<PhotoSource> =
        read { p -> PhotoSource.entries.firstOrNull { it.name == p[K.photoSource] } ?: PhotoSource.LOCAL_FOLDER }
    suspend fun setPhotoSource(value: PhotoSource) = write(K.photoSource, value.name)

    /** SAF tree URI of the picked folder; null = default Pictures/Perch. */
    val photoFolderUri: Flow<String?> = read { it[K.photoFolderUri] }
    suspend fun setPhotoFolderUri(value: String?) = write(K.photoFolderUri, value)

    val photoIntervalSec: Flow<Int> = read { (it[K.photoIntervalSec] ?: 30).coerceIn(PHOTO_INTERVAL_RANGE) }
    suspend fun setPhotoIntervalSec(value: Int) = write(K.photoIntervalSec, value.coerceIn(PHOTO_INTERVAL_RANGE))

    val photoShuffle: Flow<Boolean> = read { it[K.photoShuffle] ?: true }
    suspend fun setPhotoShuffle(value: Boolean) = write(K.photoShuffle, value)

    /** null = system default alarm ringtone (RingtoneManager.TYPE_ALARM). */
    val alarmSoundUri: Flow<String?> = read { it[K.alarmSoundUri] }
    suspend fun setAlarmSoundUri(value: String?) = write(K.alarmSoundUri, value)

    val nightStart: Flow<LocalTime> = read { LocalTime.ofSecondOfDay((it[K.nightStart] ?: 23 * 60) * 60L) }
    suspend fun setNightStart(value: LocalTime) = write(K.nightStart, value.hour * 60 + value.minute)

    val nightEnd: Flow<LocalTime> = read { LocalTime.ofSecondOfDay((it[K.nightEnd] ?: 7 * 60) * 60L) }
    suspend fun setNightEnd(value: LocalTime) = write(K.nightEnd, value.hour * 60 + value.minute)

    val nightDimEnabled: Flow<Boolean> = read { it[K.nightDimEnabled] ?: true }
    suspend fun setNightDimEnabled(value: Boolean) = write(K.nightDimEnabled, value)

    /** Window brightness (0..1) while night dimming is on. */
    val nightBrightness: Flow<Float> =
        read { (it[K.nightBrightness] ?: DEFAULT_NIGHT_BRIGHTNESS).coerceIn(NIGHT_BRIGHTNESS_RANGE) }
    suspend fun setNightBrightness(value: Float) = write(K.nightBrightness, value.coerceIn(NIGHT_BRIGHTNESS_RANGE))

    val claudeOrgUuid: Flow<String?> = read { it[K.claudeOrgUuid] }
    suspend fun setClaudeOrgUuid(value: String?) = write(K.claudeOrgUuid, value)

    val claudePlanName: Flow<String?> = read { it[K.claudePlanName] }
    suspend fun setClaudePlanName(value: String?) = write(K.claudePlanName, value)

    val keepScreenOn: Flow<KeepScreenOn> =
        read { p -> KeepScreenOn.entries.firstOrNull { it.name == p[K.keepScreenOn] } ?: KeepScreenOn.WHEN_CHARGING }
    suspend fun setKeepScreenOn(value: KeepScreenOn) = write(K.keepScreenOn, value.name)

    /** UX1: the first-run setup was finished or skipped. */
    val onboardingDone: Flow<Boolean> = read { it[K.onboardingDone] ?: false }
    suspend fun setOnboardingDone() = write(K.onboardingDone, true)

    /** UX2: the one-time swipe / long-press hint was dismissed. */
    val gestureHintShown: Flow<Boolean> = read { it[K.gestureHintShown] ?: false }
    suspend fun setGestureHintShown() = write(K.gestureHintShown, true)

    /** UX17: the versionCode whose "What's new" the user has seen (0 = none yet). */
    val lastSeenVersion: Flow<Long> = read { it[K.lastSeenVersion] ?: 0L }
    suspend fun setLastSeenVersion(value: Long) = write(K.lastSeenVersion, value)

    val timeFormat: Flow<TimeFormatPref> =
        read { p -> TimeFormatPref.entries.firstOrNull { it.name == p[K.timeFormat] } ?: TimeFormatPref.SYSTEM }
    suspend fun setTimeFormat(value: TimeFormatPref) = write(K.timeFormat, value.name)

    companion object {

        val PHOTO_INTERVAL_RANGE = 10..600
        val IDLE_RETURN_CHOICES = listOf(0, 5, 15, 30)
        const val DEFAULT_NIGHT_BRIGHTNESS = 0.05f
        val NIGHT_BRIGHTNESS_RANGE = 0.01f..0.3f
    }
}
