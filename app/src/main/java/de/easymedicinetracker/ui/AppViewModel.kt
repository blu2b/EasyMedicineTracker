package de.easymedicinetracker.ui

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.easymedicinetracker.AppContainer
import de.easymedicinetracker.backup.CsvException
import de.easymedicinetracker.data.Intake
import de.easymedicinetracker.data.Medicine
import de.easymedicinetracker.data.Plan
import de.easymedicinetracker.data.Snapshot
import de.easymedicinetracker.logic.Due
import de.easymedicinetracker.logic.Schedule
import de.easymedicinetracker.logic.Texts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDateTime

data class Message(val text: String, val undo: (() -> Unit)? = null)

/** Medikament in Bearbeitung. Lebt im ViewModel, damit Drehen und Kamera nichts verlieren. */
data class MedicineDraft(val medicine: Medicine, val plans: List<Plan>, val original: List<Plan>)

/** Offener Eingabebogen: neue Einnahme (id 0) oder Korrektur einer vorhandenen. */
data class IntakeDraft(val intake: Intake, val due: Due? = null)

class AppViewModel(private val c: AppContainer) : ViewModel() {
    /** null, solange noch geladen wird. */
    val data = c.repository.snapshot.stateIn<Snapshot?>(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val settings = c.settings.data
    val photos = c.photos

    private val channel = Channel<Message>(Channel.BUFFERED)
    val messages = channel.receiveAsFlow()

    var draft by mutableStateOf<MedicineDraft?>(null)
    var sheet by mutableStateOf<IntakeDraft?>(null)
    var pendingRestore by mutableStateOf<Pair<Uri, Snapshot>?>(null)
        private set
    var backingUp by mutableStateOf(false)
        private set
    private var saving = false

    // Einnahmen

    fun take(medicine: Medicine, due: Due? = null) = viewModelScope.launch {
        val i = c.repository.take(medicine.id, due = due) ?: return@launch
        val slot = i.slot?.let { " (${it.label})" }.orEmpty()
        channel.send(Message("${medicine.name} um ${Texts.time(i.takenAt)} erfasst$slot") { undo(i.id) })
    }

    private fun undo(id: Long) { viewModelScope.launch { c.repository.deleteIntake(id) } }

    fun openSheet(medicineId: Long, due: Due? = null) {
        val s = data.value ?: return
        val now = LocalDateTime.now()
        val at = due?.at?.takeIf { it <= now } ?: now
        sheet = IntakeDraft(Schedule.intake(s, medicineId, at, due), due)
    }

    fun openSheet(i: Intake) { sheet = IntakeDraft(i) }

    fun saveSheet(edited: Intake) = viewModelScope.launch {
        val d = sheet ?: return@launch
        sheet = null
        val s = c.repository.current()
        val result = if (edited.id == 0L && d.due == null) {
            // Frei gewählter Zeitpunkt: Planzeit erst jetzt passend zur Uhrzeit bestimmen.
            val m = Schedule.nearestOpen(s.plansOf(edited.medicineId), s.intakesOf(edited.medicineId), edited.takenAt)
            edited.copy(slot = m?.slot, slotDate = m?.date, planId = m?.plan?.id ?: edited.planId)
        } else edited
        val saved = c.repository.saveIntake(result)
        val text = if (edited.id == 0L) "Erfasst: ${Texts.shortDay(saved.takenAt.toLocalDate())}, ${Texts.time(saved.takenAt)}" else "Änderung gespeichert"
        channel.send(Message(text, if (edited.id == 0L) ({ undo(saved.id) }) else null))
    }

    fun deleteIntake(i: Intake) = viewModelScope.launch {
        sheet = null
        c.repository.deleteIntake(i.id)
        channel.send(Message("Einnahme gelöscht") { viewModelScope.launch { c.repository.saveIntake(i) } })
    }

    // Medikamente

    fun startDraft(medicineId: Long?) {
        val s = data.value ?: return
        val m = s.medicines.firstOrNull { it.id == medicineId } ?: Medicine(name = "")
        val plans = if (m.id == 0L) emptyList() else s.plansOf(m.id)
        draft = MedicineDraft(m, plans, plans)
    }

    fun saveDraft(onSaved: () -> Unit) {
        val d = draft ?: return
        if (saving) return
        saving = true
        viewModelScope.launch {
            try {
                val now = LocalDateTime.now()
                // Geänderte Pläne erinnern erst ab jetzt, nicht rückwirkend.
                val plans = d.plans.map { p -> if (p in d.original) p else p.copy(activeFrom = now) }
                val m = d.medicine
                c.repository.saveMedicine(m.copy(name = m.name.trim(), product = m.product.trim(), pzn = m.pzn.trim()), plans)
                onSaved()
            } finally {
                saving = false
            }
        }
    }

    fun deleteMedicine(id: Long, onDone: () -> Unit) = viewModelScope.launch {
        c.repository.deleteMedicine(id)
        channel.send(Message("Medikament gelöscht"))
        onDone()
    }

    fun importPhoto(uri: Uri) = viewModelScope.launch {
        try {
            val name = c.photos.import(uri)
            draft = draft?.let { it.copy(medicine = it.medicine.copy(photo = name)) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            channel.send(Message("Das Foto konnte nicht gelesen werden"))
        }
    }

    // Backup

    fun setBackupTarget(uri: Uri) = viewModelScope.launch {
        try {
            c.backup.setTarget(uri)
        } catch (e: SecurityException) {
            channel.send(Message("Dieser Speicherort erlaubt keinen dauerhaften Zugriff"))
            return@launch
        }
        backupNow()
    }

    fun setAutoBackup(on: Boolean) {
        c.settings.update { it.copy(autoBackup = on) }
        if (on) c.backup.requestAuto()
    }

    fun backupNow() = viewModelScope.launch {
        if (backingUp) return@launch
        backingUp = true
        try {
            channel.send(Message(if (c.backup.run()) "Backup gespeichert" else "Backup fehlgeschlagen"))
        } finally {
            backingUp = false
        }
    }

    fun readBackup(uri: Uri) = viewModelScope.launch {
        try {
            val s = c.backup.read(uri)
            if (s.isEmpty) channel.send(Message("Das Backup ist leer"))
            else if (c.repository.current().isEmpty) restore(uri, s)
            else pendingRestore = uri to s
        } catch (e: CancellationException) {
            throw e
        } catch (e: CsvException) {
            channel.send(Message(e.message!!))
        } catch (e: Exception) {
            channel.send(Message("Die Datei konnte nicht gelesen werden"))
        }
    }

    fun confirmRestore() = viewModelScope.launch {
        val (uri, s) = pendingRestore ?: return@launch
        pendingRestore = null
        restore(uri, s)
    }

    fun cancelRestore() { pendingRestore = null }

    private suspend fun restore(uri: Uri, s: Snapshot) {
        c.repository.restore(s)
        // Neues Handy: gleich in dieselbe Datei weitersichern, wenn der Speicherort das zulässt.
        if (settings.value.backupUri == null) runCatching { c.backup.setTarget(uri) }.onSuccess { c.backup.requestAuto() }
        channel.send(Message("${s.medicines.size} Medikamente und ${s.intakes.size} Einnahmen wiederhergestellt"))
    }
}
