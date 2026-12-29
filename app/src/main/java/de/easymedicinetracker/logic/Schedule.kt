package de.easymedicinetracker.logic

import de.easymedicinetracker.data.Intake
import de.easymedicinetracker.data.Plan
import de.easymedicinetracker.data.Slot
import de.easymedicinetracker.data.SlotTime
import de.easymedicinetracker.data.Snapshot
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** Eine konkrete Planzeit an einem Tag. */
data class Due(val plan: Plan, val slotTime: SlotTime, val date: LocalDate) {
    val at: LocalDateTime get() = date.atTime(slotTime.time)
    val slot: Slot get() = slotTime.slot
}

object Schedule {
    /**
     * „Medikation jetzt“ erledigt die nächstgelegene offene Planzeit, aber höchstens so weit entfernt.
     * Sonst würde ein zweites Tippen am Morgen schon die Einnahme am Abend abhaken.
     */
    val MAX_DISTANCE: Duration = Duration.ofHours(6)

    /** Verpasste Erinnerungen (Gerät war aus) werden so lange nachgeholt. */
    val MAX_LATE: Duration = Duration.ofHours(3)

    fun dues(plans: List<Plan>, date: LocalDate): List<Due> =
        plans.flatMap { p -> p.times.map { Due(p, it, date) } }.sortedBy { it.at }

    fun intakeFor(due: Due, intakes: List<Intake>): Intake? =
        intakes.firstOrNull { it.planId == due.plan.id && it.slot == due.slot && it.slotDate == due.date }

    fun nearestOpen(plans: List<Plan>, intakes: List<Intake>, now: LocalDateTime): Due? {
        val today = now.toLocalDate()
        // Nachbartage zählen mit, z. B. „Zur Nacht“ um 22:00, eingenommen um 00:30.
        return (-1L..1L).flatMap { dues(plans, today.plusDays(it)) }
            .filter { intakeFor(it, intakes) == null }
            .map { it to Duration.between(it.at, now).abs() }
            .filter { it.second <= MAX_DISTANCE }
            .minByOrNull { it.second }?.first
    }

    /** Einnahme zum Zeitpunkt [at]; [due] ist gesetzt, wenn eine bestimmte Planzeit gewählt wurde. */
    fun intake(s: Snapshot, medicineId: Long, at: LocalDateTime, due: Due? = null): Intake {
        val plans = s.plansOf(medicineId)
        val match = due ?: nearestOpen(plans, s.intakesOf(medicineId), at)
        val plan = match?.plan ?: plans.firstOrNull { it.asNeeded } ?: plans.firstOrNull()
        return Intake(
            medicineId = medicineId, takenAt = at.truncatedTo(ChronoUnit.MINUTES), planId = plan?.id,
            slot = match?.slot, slotDate = match?.date,
            amount = plan?.amount, unit = plan?.unit.orEmpty(), hint = plan?.hint.orEmpty(),
        )
    }

    /** Nächster Zeitpunkt nach [after], an dem erinnert werden muss. */
    fun nextReminder(s: Snapshot, after: LocalDateTime): LocalDateTime? {
        val plans = s.plans.filter { it.remind }
        return (0L..2L).flatMap { dues(plans, after.toLocalDate().plusDays(it)) }
            .filter { it.at > after && intakeFor(it, s.intakes) == null }
            .minOfOrNull { it.at }
    }

    /** Offene Planzeiten im Zeitraum ([from], [now]], an die jetzt erinnert werden soll. */
    fun remindersDue(s: Snapshot, from: LocalDateTime, now: LocalDateTime): List<Due> {
        val start = maxOf(from, now - MAX_LATE)
        return (-1L..0L).flatMap { dues(s.plans.filter { p -> p.remind }, now.toLocalDate().plusDays(it)) }
            .filter { it.at > start && it.at <= now && it.at >= it.plan.activeFrom && intakeFor(it, s.intakes) == null }
    }
}
