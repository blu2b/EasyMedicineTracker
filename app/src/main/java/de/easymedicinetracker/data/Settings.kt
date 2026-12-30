package de.easymedicinetracker.data

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.core.net.toUri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDateTime

data class SettingsData(
    val backupUri: Uri? = null,
    val autoBackup: Boolean = true,
    val lastBackup: LocalDateTime? = null,
    /** Fehler des letzten Versuchs, null wenn er geklappt hat. */
    val backupError: String? = null,
    val lastReminderCheck: LocalDateTime? = null,
    /** Zuletzt im Widget erfasste Einnahme, solange dort „Rückgängig“ angeboten wird. */
    val widgetUndo: Long? = null,
)

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(
        SettingsData(
            prefs.getString("backupUri", null)?.toUri(), prefs.getBoolean("autoBackup", true),
            prefs.getString("lastBackup", null)?.let(LocalDateTime::parse), prefs.getString("backupError", null),
            prefs.getString("lastReminderCheck", null)?.let(LocalDateTime::parse),
            prefs.getLong("widgetUndo", 0).takeIf { it > 0 },
        ),
    )
    val data: StateFlow<SettingsData> = state

    @Synchronized
    fun update(change: (SettingsData) -> SettingsData) {
        val s = change(state.value)
        prefs.edit {
            putString("backupUri", s.backupUri?.toString())
            putBoolean("autoBackup", s.autoBackup)
            putString("lastBackup", s.lastBackup?.toString())
            putString("backupError", s.backupError)
            putString("lastReminderCheck", s.lastReminderCheck?.toString())
            putLong("widgetUndo", s.widgetUndo ?: 0)
        }
        state.value = s
    }
}
