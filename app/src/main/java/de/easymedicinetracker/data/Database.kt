package de.easymedicinetracker.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverters
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface MedDao {
    @Query("SELECT * FROM Medicine ORDER BY id") fun medicinesFlow(): Flow<List<Medicine>>
    @Query("SELECT * FROM `Plan` ORDER BY id") fun plansFlow(): Flow<List<Plan>>
    @Query("SELECT * FROM Intake ORDER BY takenAt DESC, id DESC") fun intakesFlow(): Flow<List<Intake>>
    @Query("SELECT * FROM Medicine ORDER BY id") suspend fun medicines(): List<Medicine>
    @Query("SELECT * FROM `Plan` ORDER BY id") suspend fun plans(): List<Plan>
    @Query("SELECT * FROM Intake ORDER BY takenAt DESC, id DESC") suspend fun intakes(): List<Intake>

    @Transaction
    suspend fun snapshot() = Snapshot(medicines(), plans(), intakes())

    /** Liefert die neue ID oder -1, wenn ein vorhandener Eintrag geändert wurde. */
    @Upsert suspend fun upsert(m: Medicine): Long
    @Upsert suspend fun upsert(plans: List<Plan>)
    @Upsert suspend fun upsert(i: Intake): Long
    @Insert suspend fun insertMedicines(l: List<Medicine>)
    @Insert suspend fun insertPlans(l: List<Plan>)
    @Insert suspend fun insertIntakes(l: List<Intake>)

    @Query("DELETE FROM Intake WHERE id = :id") suspend fun deleteIntake(id: Long)
    @Query("DELETE FROM Medicine WHERE id = :id") suspend fun deleteMedicine(id: Long)
    @Query("DELETE FROM `Plan` WHERE medicineId = :medicineId AND id NOT IN (:keep)") suspend fun deletePlansExcept(medicineId: Long, keep: List<Long>)
    @Query("DELETE FROM Medicine") suspend fun deleteAll()

    @Transaction
    suspend fun saveMedicine(m: Medicine, plans: List<Plan>): Long {
        val id = upsert(m).let { if (it > 0) it else m.id }
        deletePlansExcept(id, plans.map { it.id }.filter { it != 0L })
        upsert(plans.map { it.copy(medicineId = id) })
        return id
    }

    @Transaction
    suspend fun replaceAll(s: Snapshot) {
        deleteAll() // Pläne und Einnahmen hängen per CASCADE daran.
        insertMedicines(s.medicines)
        insertPlans(s.plans)
        insertIntakes(s.intakes)
    }
}

@Database(entities = [Medicine::class, Plan::class, Intake::class], version = 1, exportSchema = true)
@TypeConverters(Converters::class)
abstract class MedDatabase : RoomDatabase() {
    abstract fun dao(): MedDao

    companion object {
        fun create(context: Context): MedDatabase = Room.databaseBuilder(context, MedDatabase::class.java, "medicine.db").build()
    }
}
