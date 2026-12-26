package io.github.x4cesu.alaga.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import io.github.x4cesu.alaga.domain.Kind
import io.github.x4cesu.alaga.domain.Period
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

// The rows are also the shape of the data in a backup. Money is centavos, distances are kilometers, dates are text such as 2026-12-31.

interface Row { val id: Long }

@Serializable
@Entity(tableName = "thing")
data class ThingRow(
    @PrimaryKey(autoGenerate = true) override val id: Long = 0, val kind: Kind, val name: String, val model: String = "", val note: String = "",
    /** The name of a file, or empty. */
    val photo: String = "", val bought: String? = null, val archived: Boolean = false,
) : Row

@Serializable
@Entity(tableName = "task", indices = [Index("thingId")])
data class TaskRow(
    @PrimaryKey(autoGenerate = true) override val id: Long = 0, val thingId: Long, val name: String,
    val every: Int, val period: Period, val distance: Int = 0, val fixed: Boolean = false,
    /** The first due date of a fixed task. For others, the last time it was done before Alaga knew. */
    val start: String, val startOdometer: Int? = null,
    /** Services up to this one were counted before the fixed date was changed. */
    val countedUntil: Long = 0, val warnDays: Int = 7,
) : Row

/** Something that was done. [taskId] is null for a repair, and after its task was deleted. */
@Serializable
@Entity(tableName = "service", indices = [Index("thingId"), Index("taskId")])
data class ServiceRow(
    @PrimaryKey(autoGenerate = true) override val id: Long = 0, val thingId: Long, val taskId: Long? = null, val name: String, val date: String,
    val odometer: Int? = null, val cost: Long = 0, val shop: String = "", val note: String = "", val photo: String = "",
) : Row

@Serializable
@Entity(tableName = "reading", indices = [Index("thingId", "date", unique = true)])
data class ReadingRow(@PrimaryKey(autoGenerate = true) override val id: Long = 0, val thingId: Long, val date: String, val odometer: Int) : Row

@Dao
interface CareDao {
    @Query("SELECT * FROM thing ORDER BY id") fun things(): Flow<List<ThingRow>>
    @Query("SELECT * FROM task ORDER BY id") fun tasks(): Flow<List<TaskRow>>
    @Query("SELECT * FROM service ORDER BY date, id") fun services(): Flow<List<ServiceRow>>
    @Query("SELECT * FROM reading ORDER BY date, id") fun readings(): Flow<List<ReadingRow>>

    @Query("SELECT * FROM thing ORDER BY id") suspend fun readThings(): List<ThingRow>
    @Query("SELECT * FROM task ORDER BY id") suspend fun readTasks(): List<TaskRow>
    @Query("SELECT * FROM service ORDER BY date, id") suspend fun readServices(): List<ServiceRow>
    @Query("SELECT * FROM reading ORDER BY date, id") suspend fun readReadings(): List<ReadingRow>

    @Upsert suspend fun put(row: ThingRow): Long
    @Upsert suspend fun put(row: TaskRow): Long
    @Upsert suspend fun put(row: ServiceRow): Long
    @Upsert suspend fun put(row: ReadingRow): Long

    @Query("DELETE FROM thing WHERE id = :id") suspend fun deleteThing(id: Long)
    @Query("DELETE FROM task WHERE id = :id") suspend fun deleteTask(id: Long)
    @Query("DELETE FROM service WHERE id = :id") suspend fun deleteService(id: Long)
    @Query("DELETE FROM reading WHERE id = :id") suspend fun deleteReading(id: Long)

    @Query("SELECT * FROM reading WHERE thingId = :thingId AND date = :date") suspend fun readingOn(thingId: Long, date: String): ReadingRow?
}

@Database([ThingRow::class, TaskRow::class, ServiceRow::class, ReadingRow::class], version = 1)
abstract class CareDatabase : RoomDatabase() {
    abstract fun care(): CareDao

    companion object {
        fun create(context: Context) = Room.databaseBuilder(context, CareDatabase::class.java, "care.db").build()
    }
}
