package de.easymedicinetracker.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.easymedicinetracker.container
import de.easymedicinetracker.data.MedDao
import de.easymedicinetracker.data.Settings
import de.easymedicinetracker.data.Snapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/**
 * Schreibt die CSV in eine Datei, die man einmal über die Android-Dateiauswahl anlegt (z. B. in Google Drive).
 * Die App braucht dafür weder Google-Anmeldung noch Internetberechtigung; den Upload übernimmt die Drive-App.
 */
class Backup(private val context: Context, private val dao: MedDao, private val settings: Settings) {
    private val resolver = context.contentResolver
    private val mutex = Mutex()

    fun setTarget(uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        resolver.takePersistableUriPermission(uri, flags)
        val old = settings.data.value.backupUri
        if (old != null && old != uri) runCatching { resolver.releasePersistableUriPermission(old, flags) }
        settings.update { it.copy(backupUri = uri, lastBackup = null, backupError = null) }
    }

    /** true, wenn die Datei geschrieben wurde. Das Ergebnis steht danach auch in den Einstellungen. */
    suspend fun run(): Boolean = mutex.withLock {
        val uri = settings.data.value.backupUri ?: return false
        withContext(Dispatchers.IO) {
            try {
                val bytes = Csv.build(dao.snapshot()).toByteArray()
                (resolver.openOutputStream(uri, "wt") ?: throw IOException("Kein Zugriff")).use { it.write(bytes) }
                settings.update { it.copy(lastBackup = LocalDateTime.now(), backupError = null) }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                settings.update { it.copy(backupError = "Die Datei konnte nicht geschrieben werden. Lege das Ziel neu fest, falls das bestehen bleibt.") }
                false
            }
        }
    }

    suspend fun read(uri: Uri): Snapshot = withContext(Dispatchers.IO) {
        val text = (resolver.openInputStream(uri) ?: throw IOException()).use { it.readBytes().toString(Charsets.UTF_8) }
        Csv.parse(text)
    }

    /** Nach Änderungen: kurz sammeln, dann sichern. Läuft auch weiter, wenn die App geschlossen wird. */
    fun requestAuto() {
        val s = settings.data.value
        if (s.backupUri == null || !s.autoBackup) return
        WorkManager.getInstance(context).enqueueUniqueWork(
            "backup", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<BackupWorker>().setInitialDelay(5, TimeUnit.SECONDS).build(),
        )
    }
}

class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = when {
        applicationContext.container.backup.run() -> Result.success()
        runAttemptCount < 5 -> Result.retry()
        else -> Result.failure()
    }
}
