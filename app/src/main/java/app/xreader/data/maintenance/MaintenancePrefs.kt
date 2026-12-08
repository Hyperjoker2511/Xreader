package app.xreader.data.maintenance

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Dec7 update (§A4 + Amendment 1): the maintenance pass's own
 * persisted state — the on/off switch (default ON, the owner's
 * KaiwReader ruling), the last pass's plain record, and the
 * one-time reconciliation sweep's report (what it reclaimed,
 * and whether the Storage screen has shown that report yet —
 * it is shown ONCE).
 */
data class MaintenanceSettings(
    /** Automatic maintenance (periodic + at-start threshold
     * pass). Default ON. */
    val autoEnabled: Boolean = true,
    /** When the last maintenance pass ran (0 = never). */
    val lastPassAtMillis: Long = 0L,
    /** What the last pass reclaimed. */
    val lastPassBytes: Long = 0L,
    val lastPassFiles: Int = 0,
    /** Amendment 1: the one-time sweep has run. */
    val sweepDone: Boolean = false,
    /** What the one-time sweep reclaimed — the headline number
     * the Storage screen shows once. */
    val sweepFiles: Int = 0,
    val sweepBytes: Long = 0L,
    /** The sweep's report has been shown on the Storage screen. */
    val sweepNoteShown: Boolean = false
)

private val Context.maintenanceDataStore: DataStore<Preferences>
    by preferencesDataStore(name = "maintenance_prefs")

class MaintenancePrefs(private val store: DataStore<Preferences>) {

    constructor(context: Context) :
        this(context.applicationContext.maintenanceDataStore)

    val settings: Flow<MaintenanceSettings> = store.data.map { prefs ->
        MaintenanceSettings(
            autoEnabled = prefs[AUTO_ENABLED] ?: true,
            lastPassAtMillis = prefs[LAST_PASS_AT] ?: 0L,
            lastPassBytes = prefs[LAST_PASS_BYTES] ?: 0L,
            lastPassFiles = prefs[LAST_PASS_FILES] ?: 0,
            sweepDone = prefs[SWEEP_DONE] ?: false,
            sweepFiles = prefs[SWEEP_FILES] ?: 0,
            sweepBytes = prefs[SWEEP_BYTES] ?: 0L,
            sweepNoteShown = prefs[SWEEP_NOTE_SHOWN] ?: false
        )
    }

    suspend fun setAutoEnabled(value: Boolean) {
        store.edit { it[AUTO_ENABLED] = value }
    }

    suspend fun recordPass(atMillis: Long, bytes: Long, files: Int) {
        store.edit { prefs ->
            prefs[LAST_PASS_AT] = atMillis
            prefs[LAST_PASS_BYTES] = bytes
            prefs[LAST_PASS_FILES] = files
        }
    }

    suspend fun recordSweep(files: Int, bytes: Long) {
        store.edit { prefs ->
            prefs[SWEEP_DONE] = true
            prefs[SWEEP_FILES] = files
            prefs[SWEEP_BYTES] = bytes
        }
    }

    suspend fun markSweepNoteShown() {
        store.edit { it[SWEEP_NOTE_SHOWN] = true }
    }

    companion object {
        private val AUTO_ENABLED = booleanPreferencesKey("auto_enabled")
        private val LAST_PASS_AT = longPreferencesKey("last_pass_at")
        private val LAST_PASS_BYTES = longPreferencesKey("last_pass_bytes")
        private val LAST_PASS_FILES = intPreferencesKey("last_pass_files")
        private val SWEEP_DONE = booleanPreferencesKey("sweep_done")
        private val SWEEP_FILES = intPreferencesKey("sweep_files")
        private val SWEEP_BYTES = longPreferencesKey("sweep_bytes")
        private val SWEEP_NOTE_SHOWN =
            booleanPreferencesKey("sweep_note_shown")
    }
}
