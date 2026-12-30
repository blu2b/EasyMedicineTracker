package de.easymedicinetracker

import de.easymedicinetracker.data.*
import de.easymedicinetracker.logic.Schedule
import de.easymedicinetracker.logic.Texts
import de.easymedicinetracker.logic.status
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class ScheduleTest {
    private val day = LocalDate.of(2026, 12, 29)
    private fun at(h: Int, m: Int = 0, d: LocalDate = day): LocalDateTime = d.atTime(h, m)
    private val plan = Plan(
        id = 1, medicineId = 1, amount = 2.0, unit = "Sprühstoß", hint = "pro Nasenloch", activeFrom = at(0, 0, day.minusDays(9)),
        times = listOf(SlotTime(Slot.MORNING, LocalTime.of(8, 0)), SlotTime(Slot.EVENING, LocalTime.of(20, 0))),
    )
    private val s = Snapshot(listOf(Medicine(1, "Nasenspray")), listOf(plan))
    private fun Snapshot.take(t: LocalDateTime) = copy(intakes = intakes + Schedule.intake(this, 1, t))

    @Test fun `jetzt zaehlt fuer die naechste offene Planzeit`() {
        val i = Schedule.intake(s, 1, at(20, 14).plusSeconds(33))
        assertEquals(Slot.EVENING, i.slot); assertEquals(day, i.slotDate)
        assertEquals(at(20, 14), i.takenAt); assertEquals(2.0, i.amount!!, 0.0)
        assertEquals(Slot.MORNING, Schedule.intake(s, 1, at(7, 52)).slot)
    }

    @Test fun `zweites Tippen am Morgen erledigt nicht den Abend`() {
        val i = Schedule.intake(s.take(at(8, 1)), 1, at(8, 2))
        assertNull(i.slot); assertEquals(1L, i.planId)
    }

    @Test fun `nach Mitternacht zaehlt noch der Vorabend`() {
        val night = s.copy(plans = listOf(plan.copy(times = listOf(SlotTime(Slot.NIGHT, LocalTime.of(22, 0))))))
        assertEquals(day.minusDays(1), Schedule.intake(night, 1, at(0, 30)).slotDate)
    }

    @Test fun `gewaehlte Planzeit gewinnt`() {
        val due = Schedule.dues(listOf(plan), day).last()
        assertEquals(Slot.EVENING, Schedule.intake(s, 1, at(8, 0), due).slot)
    }

    @Test fun `Erinnerungen ueberspringen Erledigtes`() {
        assertEquals(at(8), Schedule.nextReminder(s, at(7)))
        assertEquals(at(20), Schedule.nextReminder(s, at(8)))
        assertEquals(at(8, 0, day.plusDays(1)), Schedule.nextReminder(s.take(at(19)), at(19)))
        assertNull(Schedule.nextReminder(s.copy(plans = listOf(plan.copy(remind = false))), at(7)))
        assertEquals(1, Schedule.remindersDue(s, at(7), at(8)).size)
        assertEquals(0, Schedule.remindersDue(s.take(at(7, 30)), at(7), at(8)).size)
        assertEquals("schon gezeigt", 0, Schedule.remindersDue(s, at(8), at(8, 30)).size)
        assertEquals("zu lange her", 0, Schedule.remindersDue(s, at(7), at(11, 1)).size)
        assertEquals("Plan ist juenger", 0, Schedule.remindersDue(s.copy(plans = listOf(plan.copy(activeFrom = at(9)))), at(7), at(9, 5)).size)
    }

    @Test fun texte() {
        assertEquals("Morgens und abends", Texts.times(plan))
        assertEquals("2 Sprühstöße pro Nasenloch", Texts.dose(plan))
        assertEquals("0,5 Tablette", Texts.dose(0.5, "Tablette", ""))
        assertEquals("Bei Bedarf", Texts.times(plan.copy(times = emptyList())))
    }

    @Test fun `ohne Plan zeigt der Status den Abstand zur letzten Einnahme`() {
        val creme = Medicine(1, "Creme")
        val leer = Snapshot(listOf(creme))
        fun text(s: Snapshot) = status(s, creme, day)
        assertEquals("Noch nichts erfasst" to false, text(leer))
        assertEquals("Zuletzt heute, 14:30" to false, text(leer.take(at(14, 30))))
        assertEquals("Zuletzt gestern, 23:50" to false, text(leer.take(at(23, 50, day.minusDays(1)))))
        // Kalendertage, nicht 24-Stunden-Abstände.
        assertEquals("Zuletzt vor 2 Tagen" to false, text(leer.take(at(23, 50, day.minusDays(2)))))
        assertEquals("Zuletzt vor 5 Tagen" to false, text(leer.take(at(9, 0, day.minusDays(40))).take(at(9, 0, day.minusDays(5)))))
        assertEquals("Bei Bedarf", Texts.times(leer.plans))
        assertNull(Schedule.nextReminder(leer.take(at(14, 30)), at(15)))
    }
}
