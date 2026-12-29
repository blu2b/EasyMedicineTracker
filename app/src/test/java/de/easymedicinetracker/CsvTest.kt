package de.easymedicinetracker

import de.easymedicinetracker.backup.Csv
import de.easymedicinetracker.backup.CsvException
import de.easymedicinetracker.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class CsvTest {
    private val now = LocalDateTime.of(2026, 12, 29, 20, 0)
    private val s = Snapshot(
        listOf(Medicine(3, "Nasenspray; \"stark\"", "Mometason 50 µg", "01234567", "ab-12.jpg"), Medicine(4, "Ibuprofen, 400")),
        listOf(
            Plan(7, 3, listOf(SlotTime(Slot.MORNING, LocalTime.of(7, 30)), SlotTime(Slot.NIGHT, LocalTime.of(22, 0))), 2.0, "Sprühstoß", "pro Nasenloch", true, now),
            Plan(8, 4, emptyList(), 0.5, "Tablette", "", false, now),
        ),
        listOf(
            Intake(12, 3, LocalDateTime.of(2026, 12, 29, 0, 14), 7, Slot.NIGHT, LocalDate.of(2026, 12, 28), 2.0, "Sprühstoß", "pro Nasenloch", "Zeile 1\nZeile 2"),
            Intake(11, 4, LocalDateTime.of(2026, 12, 27, 21, 30)),
        ),
    )

    @Test fun `Export und Import ergeben dasselbe`() = assertEquals(s, Csv.parse(Csv.build(s), now))

    @Test fun `liest auch Komma und kurze Uhrzeiten`() {
        val text = "Art,Datum,Uhrzeit,Medikament,Menge,ID,Medikament-ID,Planzeit,Plantag\n" +
            "Einnahme,1.2.2026,8:05,A,\"0,5\",1,9,Zur Nacht,31.1.2026\nMedikament,,,A,,9,,,\n"
        val i = Csv.parse(text, now).intakes.single()
        assertEquals(LocalDateTime.of(2026, 2, 1, 8, 5), i.takenAt)
        assertEquals(0.5, i.amount!!, 0.0); assertEquals(Slot.NIGHT, i.slot)
    }

    @Test fun `lehnt fremde und kaputte Dateien ab`() {
        val good = Csv.build(s)
        listOf("", "a;b\n1;2", good.replace("27.12.2026", "kaputt"), good.replace("Medikament;;;", "Quatsch;;;"), good.lines().filterNot { it.startsWith("Medikament") }.joinToString("\n"))
            .forEach { assertThrows(it.take(30), CsvException::class.java) { Csv.parse(it, now) } }
    }
}
