package de.example.pokemoncollection.data.backup

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Persisted configuration and status for automatic backups. */
data class AutoBackupSettings(
    val isEnabled: Boolean = false,
    val intervalMinutes: Int = 5,
    val maxBackups: Int = 5,
    val directoryUri: String? = null,
    val directoryName: String? = null,
    val lastBackupAtMillis: Long? = null,
    val lastError: String? = null
)

class AutoBackupPreferences(context: Context) {

    private val preferences = context.applicationContext.getSharedPreferences(
        PREFERENCES_NAME,
        Context.MODE_PRIVATE
    )

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<AutoBackupSettings> = _settings.asStateFlow()

    @Synchronized
    fun setEnabled(enabled: Boolean) {
        update {
            it.copy(
                isEnabled = enabled,
                lastError = if (enabled) null else it.lastError
            )
        }
    }

    @Synchronized
    fun setIntervalMinutes(minutes: Int) {
        update { it.copy(intervalMinutes = minutes.coerceIn(1, 30)) }
    }

    @Synchronized
    fun setMaxBackups(maxBackups: Int) {
        update { it.copy(maxBackups = maxBackups.coerceIn(1, 10)) }
    }

    @Synchronized
    fun setDirectory(uri: String?, name: String?) {
        update {
            it.copy(
                directoryUri = uri,
                directoryName = name,
                isEnabled = if (uri == null) false else it.isEnabled,
                lastError = null
            )
        }
    }

    @Synchronized
    fun markBackupSucceeded(timestampMillis: Long = System.currentTimeMillis()) {
        update {
            it.copy(
                lastBackupAtMillis = timestampMillis,
                lastError = null
            )
        }
    }

    @Synchronized
    fun markBackupFailed(message: String) {
        update { it.copy(lastError = message) }
    }

    private fun update(transform: (AutoBackupSettings) -> AutoBackupSettings) {
        val next = transform(_settings.value)
        preferences.edit()
            .putBoolean(KEY_ENABLED, next.isEnabled)
            .putInt(KEY_INTERVAL_MINUTES, next.intervalMinutes)
            .putInt(KEY_MAX_BACKUPS, next.maxBackups)
            .putString(KEY_DIRECTORY_URI, next.directoryUri)
            .putString(KEY_DIRECTORY_NAME, next.directoryName)
            .putLong(KEY_LAST_BACKUP_AT, next.lastBackupAtMillis ?: 0L)
            .putString(KEY_LAST_ERROR, next.lastError)
            .apply()
        _settings.value = next
    }

    private fun readSettings(): AutoBackupSettings = AutoBackupSettings(
        isEnabled = preferences.getBoolean(KEY_ENABLED, false),
        intervalMinutes = preferences.getInt(KEY_INTERVAL_MINUTES, 5).coerceIn(1, 30),
        maxBackups = preferences.getInt(KEY_MAX_BACKUPS, 5).coerceIn(1, 10),
        directoryUri = preferences.getString(KEY_DIRECTORY_URI, null),
        directoryName = preferences.getString(KEY_DIRECTORY_NAME, null),
        lastBackupAtMillis = preferences.getLong(KEY_LAST_BACKUP_AT, 0L)
            .takeIf { it > 0L },
        lastError = preferences.getString(KEY_LAST_ERROR, null)
    )

    private companion object {
        const val PREFERENCES_NAME = "auto_backup_preferences"
        const val KEY_ENABLED = "enabled"
        const val KEY_INTERVAL_MINUTES = "interval_minutes"
        const val KEY_MAX_BACKUPS = "max_backups"
        const val KEY_DIRECTORY_URI = "directory_uri"
        const val KEY_DIRECTORY_NAME = "directory_name"
        const val KEY_LAST_BACKUP_AT = "last_backup_at"
        const val KEY_LAST_ERROR = "last_error"
    }
}
