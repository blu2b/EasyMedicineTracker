package de.easymedicinetracker.data

import de.easymedicinetracker.logic.Due
import de.easymedicinetracker.logic.Schedule
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

/** Alle Änderungen laufen hier durch, damit Erinnerungen und Backup immer nachziehen. */
class Repository(private val dao: MedDao, private val photos: Photos, private val onChanged: suspend () -> Unit) {
    val snapshot: Flow<Snapshot> = combine(dao.medicinesFlow(), dao.plansFlow(), dao.intakesFlow(), ::Snapshot)

    // Zwei schnelle Einnahmen dürfen nicht dieselbe Planzeit erledigen.
    private val mutex = Mutex()

    suspend fun current(): Snapshot = dao.snapshot()

    /**
     * Schnellaktion „Jetzt“ – von Startseite, Mitteilung und später Widget gleich genutzt.
     * null, wenn das Medikament fehlt oder die gewählte Planzeit schon erledigt ist.
     */
    suspend fun take(medicineId: Long, at: LocalDateTime = LocalDateTime.now(), due: Due? = null): Intake? = change {
        mutex.withLock {
            val s = dao.snapshot()
            val done = due != null && Schedule.intakeFor(due, s.intakes) != null
            if (done || s.medicines.none { it.id == medicineId }) null
            else Schedule.intake(s, medicineId, at, due).let { i -> i.copy(id = dao.upsert(i)) }
        }
    }

    suspend fun saveIntake(i: Intake): Intake = change { dao.upsert(i).let { id -> if (id > 0) i.copy(id = id) else i } }

    suspend fun deleteIntake(id: Long) = change { dao.deleteIntake(id) }

    suspend fun saveMedicine(m: Medicine, plans: List<Plan>): Long = change { dao.saveMedicine(m, plans).also { cleanPhotos() } }

    suspend fun deleteMedicine(id: Long) = change { dao.deleteMedicine(id); cleanPhotos() }

    suspend fun restore(s: Snapshot) = change {
        // Fotos stehen nicht in der CSV; auf demselben Gerät sind sie meist noch da.
        dao.replaceAll(s.copy(medicines = s.medicines.map { m -> m.copy(photo = m.photo?.takeIf(photos::exists)) }))
        cleanPhotos()
    }

    /** Läuft zu Ende, auch wenn die App direkt nach dem Tippen geschlossen wird. */
    private suspend fun <T> change(block: suspend () -> T): T = withContext(NonCancellable) { block().also { onChanged() } }

    private suspend fun cleanPhotos() = photos.cleanUp(dao.medicines().mapNotNull { it.photo }.toSet())
}
