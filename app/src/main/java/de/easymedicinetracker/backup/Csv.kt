package de.easymedicinetracker.backup

import de.easymedicinetracker.data.Intake
import de.easymedicinetracker.data.Medicine
import de.easymedicinetracker.data.Plan
import de.easymedicinetracker.data.Slot
import de.easymedicinetracker.data.SlotTime
import de.easymedicinetracker.data.Snapshot
import de.easymedicinetracker.logic.Texts
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class CsvException(message: String) : Exception(message)

/**
 * Eine Datei mit allem, lesbar in Google Tabellen und Excel (Semikolon, Dezimalkomma, UTF-8 mit BOM):
 * zuerst die Einnahmen (neueste oben), darunter Medikamente und Pläne. Die Spalte „Art“ unterscheidet sie.
 */
object Csv {
    private val header = listOf(
        "Art", "Datum", "Uhrzeit", "Medikament", "Menge", "Einheit", "Hinweis", "Planzeit", "Plantag", "Notiz",
        "Produkt", "PZN", "Zeiten", "Erinnerung", "Foto", "ID", "Medikament-ID", "Plan-ID",
    )
    private val dateF = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val dateIn = DateTimeFormatter.ofPattern("d.M.yyyy")
    private val timeIn = DateTimeFormatter.ofPattern("H:mm[:ss]")

    fun build(s: Snapshot): String {
        val names = s.medicines.associate { it.id to it.name }
        val rows = s.intakes.map { i ->
            mapOf(
                "Art" to "Einnahme", "Datum" to dateF.format(i.takenAt), "Uhrzeit" to Texts.time(i.takenAt),
                "Medikament" to names[i.medicineId].orEmpty(), "Menge" to i.amount?.let(Texts::amount).orEmpty(),
                "Einheit" to i.unit, "Hinweis" to i.hint, "Planzeit" to i.slot?.label.orEmpty(),
                "Plantag" to i.slotDate?.let(dateF::format).orEmpty(), "Notiz" to i.note, "ID" to "${i.id}",
                "Medikament-ID" to "${i.medicineId}", "Plan-ID" to i.planId?.toString().orEmpty(),
            )
        } + s.medicines.map { m ->
            mapOf("Art" to "Medikament", "Medikament" to m.name, "Produkt" to m.product, "PZN" to m.pzn, "Foto" to m.photo.orEmpty(), "ID" to "${m.id}")
        } + s.plans.map { p ->
            mapOf(
                "Art" to "Plan", "Medikament" to names[p.medicineId].orEmpty(), "Menge" to Texts.amount(p.amount), "Einheit" to p.unit,
                "Hinweis" to p.hint, "Zeiten" to p.times.joinToString(", ") { "${it.slot.label} ${Texts.time(it.time)}" }.ifEmpty { "Bei Bedarf" },
                "Erinnerung" to if (p.remind) "ja" else "nein", "ID" to "${p.id}", "Medikament-ID" to "${p.medicineId}",
            )
        }
        return buildString {
            append('\uFEFF').append(header.joinToString(";")).append("\r\n")
            rows.forEach { r -> append(header.joinToString(";") { escape(r[it].orEmpty()) }).append("\r\n") }
        }
    }

    /** Liest ein Backup, auch wenn es zwischendurch als CSV mit Komma neu gespeichert wurde (Google Tabellen). */
    fun parse(text: String, now: LocalDateTime = LocalDateTime.now()): Snapshot {
        val clean = text.removePrefix("\uFEFF")
        val sep = clean.lineSequence().first().let { l -> listOf(';', ',', '\t').maxBy { c -> l.count { it == c } } }
        val rows = split(clean, sep).filter { r -> r.any(String::isNotBlank) }
        val cols = rows.firstOrNull()?.map { it.trim() }.orEmpty()
        if (!cols.containsAll(listOf("Art", "Datum", "Uhrzeit", "Medikament", "ID", "Medikament-ID"))) {
            throw CsvException("Das ist kein Backup dieser App.")
        }
        val medicines = mutableListOf<Medicine>()
        val plans = mutableListOf<Plan>()
        val intakes = mutableListOf<Intake>()
        rows.drop(1).forEachIndexed { index, r ->
            fun f(name: String) = cols.indexOf(name).let { if (it < 0) "" else r.getOrElse(it) { "" }.trim() }
            fun num(name: String) = f(name).replace(',', '.').toDouble().also { require(it.isFinite() && it >= 0) }
            fun date(name: String) = LocalDate.parse(f(name), dateIn)
            try {
                when (f("Art")) {
                    "Einnahme" -> intakes += Intake(
                        id = f("ID").toLong(), medicineId = f("Medikament-ID").toLong(),
                        takenAt = date("Datum").atTime(LocalTime.parse(f("Uhrzeit"), timeIn)),
                        planId = f("Plan-ID").ifEmpty { null }?.toLong(), slot = f("Planzeit").ifEmpty { null }?.let(::slot),
                        slotDate = f("Plantag").ifEmpty { null }?.let { date("Plantag") },
                        amount = f("Menge").ifEmpty { null }?.let { num("Menge") }, unit = f("Einheit"), hint = f("Hinweis"), note = f("Notiz"),
                    )
                    "Medikament" -> medicines += Medicine(
                        id = f("ID").toLong(), name = f("Medikament"), product = f("Produkt"), pzn = f("PZN"),
                        // Nur ein reiner Dateiname, kein Pfad.
                        photo = f("Foto").takeIf { Regex("[A-Za-z0-9-]+\\.jpg").matches(it) },
                    )
                    "Plan" -> plans += Plan(
                        id = f("ID").toLong(), medicineId = f("Medikament-ID").toLong(), amount = num("Menge"), unit = f("Einheit"), hint = f("Hinweis"),
                        times = if (f("Zeiten") == "Bei Bedarf") emptyList() else f("Zeiten").split(',').map { t ->
                            val v = t.trim(); SlotTime(slot(v.substringBeforeLast(' ')), LocalTime.parse(v.substringAfterLast(' '), timeIn))
                        },
                        remind = f("Erinnerung") != "nein", activeFrom = now,
                    )
                    else -> throw IllegalArgumentException()
                }
            } catch (e: Exception) {
                throw CsvException("Eintrag ${index + 1} im Backup ist nicht lesbar.")
            }
        }
        val ids = medicines.map { it.id }.toSet()
        val unique = listOf(medicines.map { it.id }, plans.map { it.id }, intakes.map { it.id }).all { l -> l.all { it > 0 } && l.toSet().size == l.size }
        if (!unique || plans.any { it.medicineId !in ids } || intakes.any { it.medicineId !in ids }) {
            throw CsvException("Das Backup ist unvollständig oder enthält doppelte Einträge.")
        }
        return Snapshot(medicines, plans, intakes)
    }

    private fun slot(label: String) = Slot.entries.first { it.label == label }

    private fun escape(s: String): String =
        if (s.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    private fun split(text: String, sep: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                quoted && c == '"' -> quoted = false
                quoted -> cell.append(c)
                c == '"' && cell.isEmpty() -> quoted = true
                c == sep -> { row += cell.toString(); cell.clear() }
                c == '\n' -> { row += cell.toString().removeSuffix("\r"); cell.clear(); rows += row; row = mutableListOf() }
                else -> cell.append(c)
            }
            i++
        }
        if (quoted) throw CsvException("Das Backup ist abgeschnitten.")
        if (cell.isNotEmpty() || row.isNotEmpty()) { row += cell.toString(); rows += row }
        return rows
    }
}
