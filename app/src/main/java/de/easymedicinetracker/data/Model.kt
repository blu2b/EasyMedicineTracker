package de.easymedicinetracker.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Tageszeiten eines Medikationsplans. Die Uhrzeit dazu ist pro Plan frei wählbar. */
enum class Slot(val label: String, val defaultTime: LocalTime) {
    MORNING("Morgens", LocalTime.of(8, 0)),
    NOON("Mittags", LocalTime.of(12, 0)),
    EVENING("Abends", LocalTime.of(20, 0)),
    NIGHT("Zur Nacht", LocalTime.of(22, 0)),
}

data class SlotTime(val slot: Slot, val time: LocalTime)

@Entity
data class Medicine(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val product: String = "",
    val pzn: String = "",
    /** Dateiname im internen Fotoordner. */
    val photo: String? = null,
)

@Entity(
    foreignKeys = [ForeignKey(Medicine::class, ["id"], ["medicineId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("medicineId")],
)
data class Plan(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val medicineId: Long = 0,
    /** Leer = bei Bedarf. */
    val times: List<SlotTime> = emptyList(),
    val amount: Double = 1.0,
    val unit: String = "Tablette",
    val hint: String = "",
    val remind: Boolean = true,
    /** Für Zeitpunkte davor wird nicht erinnert (Plan existierte noch nicht oder wurde geändert). */
    val activeFrom: LocalDateTime = LocalDateTime.now(),
) {
    val asNeeded get() = times.isEmpty()
}

@Entity(
    foreignKeys = [ForeignKey(Medicine::class, ["id"], ["medicineId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("medicineId"), Index("takenAt")],
)
data class Intake(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val medicineId: Long,
    /** Minutengenau, damit CSV-Export und -Import dasselbe ergeben. */
    val takenAt: LocalDateTime,
    val planId: Long? = null,
    /** Planzeit, die mit dieser Einnahme erledigt ist (null = zusätzliche Einnahme). */
    val slot: Slot? = null,
    val slotDate: LocalDate? = null,
    val amount: Double? = null,
    val unit: String = "",
    val hint: String = "",
    val note: String = "",
)

data class Snapshot(
    val medicines: List<Medicine> = emptyList(),
    val plans: List<Plan> = emptyList(),
    val intakes: List<Intake> = emptyList(),
) {
    val isEmpty get() = medicines.isEmpty() && intakes.isEmpty()
    fun plansOf(medicineId: Long) = plans.filter { it.medicineId == medicineId }
    fun intakesOf(medicineId: Long) = intakes.filter { it.medicineId == medicineId }
}

/** ISO-Texte sortieren in der Datenbank chronologisch. */
class Converters {
    @TypeConverter fun dateTime(v: String?): LocalDateTime? = v?.let(LocalDateTime::parse)
    @TypeConverter fun dateTime(v: LocalDateTime?): String? = v?.toString()
    @TypeConverter fun date(v: String?): LocalDate? = v?.let(LocalDate::parse)
    @TypeConverter fun date(v: LocalDate?): String? = v?.toString()
    @TypeConverter fun times(v: String): List<SlotTime> =
        v.split(',').filter { it.isNotBlank() }.map { val (s, t) = it.split('='); SlotTime(Slot.valueOf(s), LocalTime.parse(t)) }
    @TypeConverter fun times(v: List<SlotTime>): String = v.joinToString(",") { "${it.slot.name}=${it.time}" }
}
