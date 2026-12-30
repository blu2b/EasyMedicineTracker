package de.easymedicinetracker.logic

import de.easymedicinetracker.data.Medicine
import de.easymedicinetracker.data.Snapshot
import java.time.LocalDate

/** Text und „erledigt“ für die Statusanzeige auf Startseite und Widget. */
fun status(s: Snapshot, m: Medicine, today: LocalDate): Pair<String, Boolean> {
    val intakes = s.intakesOf(m.id)
    val dues = Schedule.dues(s.plansOf(m.id), today)
    if (dues.isEmpty()) {
        val last = intakes.maxByOrNull { it.takenAt } ?: return "Noch nichts erfasst" to false
        val day = if (last.takenAt.toLocalDate() == today) "heute" else Texts.shortDay(last.takenAt.toLocalDate())
        return "Zuletzt $day, ${Texts.time(last.takenAt)}" to false
    }
    val done = dues.count { Schedule.intakeFor(it, intakes) != null }
    return if (done == dues.size) "Heute erledigt" to true else "Heute $done von ${dues.size}" to false
}
