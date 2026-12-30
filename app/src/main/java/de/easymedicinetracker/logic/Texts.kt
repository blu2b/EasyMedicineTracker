package de.easymedicinetracker.logic

import de.easymedicinetracker.data.Plan
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Einheit in Einzahl und Mehrzahl. Gespeichert wird immer die Einzahl. */
val UNITS = listOf(
    "Tablette" to "Tabletten", "Kapsel" to "Kapseln", "Sprühstoß" to "Sprühstöße", "Tropfen" to "Tropfen",
    "ml" to "ml", "Hub" to "Hübe", "Beutel" to "Beutel", "Anwendung" to "Anwendungen", "I.E." to "I.E.",
)

object Texts {
    private val de = Locale.GERMANY
    private val timeF = DateTimeFormatter.ofPattern("HH:mm", de)
    private val dayF = DateTimeFormatter.ofPattern("EEEE, d. MMMM", de)
    private val dayYearF = DateTimeFormatter.ofPattern("EEEE, d. MMMM yyyy", de)
    private val shortF = DateTimeFormatter.ofPattern("EEE, d. MMM", de)

    fun time(t: LocalTime): String = timeF.format(t)
    fun time(t: LocalDateTime): String = timeF.format(t)
    fun day(d: LocalDate): String = dayF.format(d)
    fun shortDay(d: LocalDate): String = shortF.format(d)

    fun relativeDay(d: LocalDate, today: LocalDate): String = when {
        d == today -> "Heute"
        d == today.minusDays(1) -> "Gestern"
        d.year == today.year -> dayF.format(d)
        else -> dayYearF.format(d)
    }

    /** „heute, 14:30“, „gestern, 14:30“, „vor 5 Tagen“ */
    fun ago(t: LocalDateTime, today: LocalDate): String = when (val days = ChronoUnit.DAYS.between(t.toLocalDate(), today)) {
        0L -> "heute, ${time(t)}"
        1L -> "gestern, ${time(t)}"
        in 2L..Long.MAX_VALUE -> "vor $days Tagen"
        // Liegt nur bei verstellter Uhr in der Zukunft.
        else -> "${shortDay(t.toLocalDate())}, ${time(t)}"
    }

    fun amount(a: Double): String = BigDecimal.valueOf(a).stripTrailingZeros().toPlainString().replace('.', ',')

    fun unit(unit: String, amount: Double): String =
        if (amount <= 1.0) unit else UNITS.firstOrNull { it.first == unit }?.second ?: unit

    fun dose(amount: Double?, unit: String, hint: String): String =
        listOfNotNull(amount?.let { "${amount(it)} ${unit(unit, it)}".trim() }, hint.trim().ifEmpty { null }).joinToString(" ")

    fun dose(p: Plan) = dose(p.amount, p.unit, p.hint)

    /** Ohne Plan gilt dasselbe wie „Bei Bedarf“: keine Zeiten, keine Erinnerung. */
    fun times(plans: List<Plan>): String = plans.joinToString(" · ") { times(it) }.ifEmpty { "Bei Bedarf" }

    /** „Morgens und abends“, „Morgens, mittags und abends“ */
    fun times(p: Plan): String {
        if (p.asNeeded) return "Bei Bedarf"
        val l = p.times.sortedBy { it.slot }.mapIndexed { i, t -> if (i == 0) t.slot.label else t.slot.label.replaceFirstChar(Char::lowercase) }
        return if (l.size == 1) l[0] else l.dropLast(1).joinToString(", ") + " und " + l.last()
    }
}
