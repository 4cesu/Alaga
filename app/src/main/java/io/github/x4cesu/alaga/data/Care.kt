package io.github.x4cesu.alaga.data

import androidx.room.withTransaction
import io.github.x4cesu.alaga.domain.MAX_MONEY
import io.github.x4cesu.alaga.domain.MAX_ODOMETER
import io.github.x4cesu.alaga.domain.moneyText
import io.github.x4cesu.alaga.kit.AppException
import io.github.x4cesu.alaga.kit.BackupStore
import io.github.x4cesu.alaga.kit.CheckedData
import io.github.x4cesu.alaga.kit.FileVault
import io.github.x4cesu.alaga.kit.MAX_NAME
import io.github.x4cesu.alaga.kit.MAX_NOTE
import io.github.x4cesu.alaga.kit.Snapshot
import io.github.x4cesu.alaga.kit.TimeSource
import io.github.x4cesu.alaga.kit.Undo
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

const val MAX_EVERY = 999
const val MAX_YEARS = 50
const val MAX_DISTANCE = 999_999
private const val MAX_THINGS = 500
private const val MAX_ROWS = 100_000
private val FILE_NAME = Regex("[0-9a-f-]{36}")
val DATES = LocalDate.of(1950, 1, 1)..LocalDate.of(2150, 12, 31)
private val json = Json { encodeDefaults = true }

/** Every change to things, tasks and services. Each one happens completely or not at all. */
class Care(private val database: CareDatabase, override val vault: FileVault, private val time: TimeSource) : BackupStore {
    private val dao = database.care()

    val all: Flow<CareData> = combine(dao.things(), dao.tasks(), dao.services(), dao.readings()) { things, tasks, services, readings ->
        CareData(things, tasks, services, readings).clean()
    }

    suspend fun read(): CareData = database.withTransaction { CareData(dao.readThings(), dao.readTasks(), dao.readServices(), dao.readReadings()).clean() }

    /** Undo puts back only the rows this change touched, so later changes to other rows stay. */
    private suspend fun edit(message: String, change: suspend (CareData) -> Unit): Undo {
        val (before, after) = database.withTransaction {
            val old = read()
            change(old)
            old to read()
        }
        return Undo(message) {
            database.withTransaction {
                takeBack(before.things, after.things, dao::deleteThing) { dao.put(it) }
                takeBack(before.tasks, after.tasks, dao::deleteTask) { dao.put(it) }
                takeBack(before.services, after.services, dao::deleteService) { dao.put(it) }
                takeBack(before.readings, after.readings, dao::deleteReading) { row ->
                    dao.readingOn(row.thingId, row.date)?.takeIf { it.id != row.id }?.let { dao.deleteReading(it.id) }
                    dao.put(row)
                }
            }
        }
    }

    private suspend fun <T : Row> takeBack(before: List<T>, after: List<T>, delete: suspend (Long) -> Unit, put: suspend (T) -> Unit) {
        val old = before.associateBy { it.id }
        after.filter { it.id !in old }.forEach { delete(it.id) }
        (before - after.toSet()).forEach { put(it) }
    }

    private fun CareData.needThing(id: Long) = thing(id) ?: throw AppException("This was deleted.")
    private fun CareData.needTask(id: Long) = task(id) ?: throw AppException("This task was deleted.")

    /** [odometer] is what it shows today, and only asked for a new one. */
    suspend fun saveThing(row: ThingRow, odometer: Int? = null): Pair<Long, Undo> {
        val clean = row.copy(name = row.name.trim().take(MAX_NAME), model = row.model.trim().take(MAX_NAME), note = row.note.trim().take(MAX_NOTE))
        var id = row.id
        val undo = edit("${clean.name} ${if (row.id == 0L) "added" else "saved"}") { old ->
            if (clean.name.isEmpty()) throw AppException("Give it a name.")
            if (row.id == 0L && old.things.size >= MAX_THINGS) throw AppException("$MAX_THINGS is the most Alaga can keep.")
            if (row.id != 0L) old.needThing(row.id)
            if (!row.kind.moves) old.tasksOf(row.id).filter { it.distance > 0 }.forEach { task ->
                // Without an odometer nobody could ever finish it.
                if (task.every == 0) throw AppException("${task.name} counts only kilometers. Give it a time or delete it first.")
                dao.put(task.copy(distance = 0))
            }
            val new = dao.put(clean)
            if (row.id == 0L) id = new
            if (odometer != null) putReading(id, time.today(), odometer)
        }
        return id to undo
    }

    suspend fun archive(id: Long, away: Boolean): Undo {
        val name = read().needThing(id).name
        return edit(if (away) "$name archived" else "$name is back") { dao.put(it.needThing(id).copy(archived = away)) }
    }

    suspend fun deleteThing(id: Long): Undo = edit("${read().needThing(id).name} deleted") { old ->
        old.tasksOf(id).forEach { dao.deleteTask(it.id) }
        old.servicesOf(id).forEach { dao.deleteService(it.id) }
        old.readings.filter { it.thingId == id }.forEach { dao.deleteReading(it.id) }
        dao.deleteThing(id)
    }

    suspend fun saveTask(row: TaskRow): Undo = edit("${row.name.trim()} saved") { old ->
        val name = row.name.trim().take(MAX_NAME)
        if (name.isEmpty()) throw AppException("Give this task a name.")
        val distance = if (row.fixed || !old.needThing(row.thingId).kind.moves) 0 else row.distance
        if (row.every == 0 && distance == 0) throw AppException("Choose how often.")
        val was = if (row.id == 0L) null else old.needTask(row.id)
        val newDate = row.fixed && (was == null || !was.fixed || was.start != row.start || was.rule != row.rule)
        val counted = when {
            !row.fixed -> 0
            newDate -> old.services.filter { it.taskId == row.id }.maxOfOrNull { it.id } ?: 0
            else -> was?.countedUntil ?: 0
        }
        dao.put(row.copy(name = name, distance = distance, countedUntil = counted))
        if (was != null && was.name != name) old.services.filter { it.taskId == row.id }.forEach { dao.put(it.copy(name = name)) }
        val odometer = row.startOdometer
        if (odometer != null && distance > 0 && old.odometers(row.thingId).isEmpty()) putReading(row.thingId, LocalDate.parse(row.start), odometer)
    }

    /** What was done stays in the history. */
    suspend fun deleteTask(id: Long): Undo = edit("${read().needTask(id).name} deleted") { old ->
        old.services.filter { it.taskId == id }.forEach { dao.put(it.copy(taskId = null)) }
        dao.deleteTask(id)
    }

    suspend fun saveService(row: ServiceRow): Undo = edit(if (row.id == 0L) "${row.name.trim()} done" else "${row.name.trim()} saved") { old ->
        old.needThing(row.thingId)
        val name = row.name.trim().take(MAX_NAME)
        if (name.isEmpty()) throw AppException("Type what was done.")
        if (LocalDate.parse(row.date) > time.today()) throw AppException("This day is still to come.")
        val task = row.taskId?.let { old.needTask(it) }
        dao.put(row.copy(name = task?.name ?: name, shop = row.shop.trim().take(MAX_NAME), note = row.note.trim().take(MAX_NOTE), cost = row.cost.coerceIn(0, MAX_MONEY)))
    }

    suspend fun deleteService(id: Long): Undo = edit("${read().service(id)?.name ?: "It"} deleted") { dao.deleteService(id) }

    suspend fun saveReading(thingId: Long, date: LocalDate, odometer: Int): Undo = edit("Odometer saved") { old ->
        old.needThing(thingId)
        putReading(thingId, date, odometer)
    }

    private suspend fun putReading(thingId: Long, date: LocalDate, odometer: Int) {
        dao.put(ReadingRow(dao.readingOn(thingId, date.toString())?.id ?: 0, thingId, date.toString(), odometer.coerceIn(0, MAX_ODOMETER)))
    }

    suspend fun deleteAll() {
        replace(CareData())
        deleteUnusedFiles(olderThanMillis = 0)
    }

    suspend fun deleteUnusedFiles(olderThanMillis: Long = FileVault.DAY_MILLIS) = vault.deleteUnused(read().files, olderThanMillis)

    private suspend fun replace(data: CareData) = database.withTransaction {
        dao.readThings().forEach { dao.deleteThing(it.id) }
        dao.readTasks().forEach { dao.deleteTask(it.id) }
        dao.readServices().forEach { dao.deleteService(it.id) }
        dao.readReadings().forEach { dao.deleteReading(it.id) }
        data.things.forEach { dao.put(it) }
        data.tasks.forEach { dao.put(it) }
        data.services.forEach { dao.put(it) }
        data.readings.forEach { dao.put(it) }
    }

    // Backup

    override val dataVersion = 1

    override suspend fun snapshot(): Snapshot {
        val data = read()
        return Snapshot(json.encodeToJsonElement(CareData.serializer(), data), data.files)
    }

    private class Checked(val data: CareData) : CheckedData {
        override val files = data.files
        override val summary = listOf(
            "Things" to data.things.size.toString(), "Tasks" to data.tasks.size.toString(),
            "Services" to data.services.size.toString(), "Pictures" to data.files.size.toString(),
        )
    }

    override fun check(data: JsonElement, version: Int): CheckedData {
        val saved = json.decodeFromJsonElement(CareData.serializer(), data)
        listOf(saved.things, saved.tasks, saved.services, saved.readings).forEach { rows ->
            require(rows.size <= MAX_ROWS && rows.all { it.id > 0 } && rows.distinctBy { it.id }.size == rows.size)
        }
        require(saved.things.size <= MAX_THINGS && saved.clean() == saved)
        require(saved.things.all { it.name.isNotBlank() && it.name.length <= MAX_NAME && it.model.length <= MAX_NAME && it.note.length <= MAX_NOTE })
        require(saved.tasks.all { it.name.isNotBlank() && it.name.length <= MAX_NAME && it.every in 0..MAX_EVERY && it.distance in 0..MAX_DISTANCE && it.warnDays in 0..365 })
        require(saved.tasks.all { (it.every > 0 || it.distance > 0) && (!it.fixed || (it.every > 0 && it.distance == 0)) && (it.startOdometer ?: 0) in 0..MAX_ODOMETER })
        require(saved.services.all { it.name.isNotBlank() && it.name.length <= MAX_NAME && it.shop.length <= MAX_NAME && it.note.length <= MAX_NOTE })
        require(saved.services.all { it.cost in 0..MAX_MONEY && (it.odometer ?: 0) in 0..MAX_ODOMETER })
        require(saved.readings.all { it.odometer in 0..MAX_ODOMETER } && saved.readings.distinctBy { it.thingId to it.date }.size == saved.readings.size)
        require(saved.files.all(FILE_NAME::matches))
        // Written the same way everywhere, because dates are compared as text.
        val dates = saved.things.mapNotNull { it.bought } + saved.tasks.map { it.start } + saved.services.map { it.date } + saved.readings.map { it.date }
        require(dates.all { LocalDate.parse(it).let { day -> day in DATES && day.toString() == it } })
        return Checked(saved)
    }

    override suspend fun replaceAll(data: CheckedData, newNames: Map<String, String>) {
        val saved = (data as Checked).data
        fun renamed(photo: String) = if (photo.isEmpty()) "" else newNames.getValue(photo)
        // New services get the numbers after the highest one, and must count.
        val highest = saved.services.maxOfOrNull { it.id } ?: 0
        val tasks = saved.tasks.map { it.copy(countedUntil = minOf(it.countedUntil, highest)) }
        replace(saved.copy(tasks = tasks, things = saved.things.map { it.copy(photo = renamed(it.photo)) }, services = saved.services.map { it.copy(photo = renamed(it.photo)) }))
    }
}

/** One line for each service. Opens in any spreadsheet app. */
fun csvOf(data: CareData): String {
    fun cell(text: String): String {
        // A spreadsheet would run a text that starts like a formula.
        val safe = if (text.firstOrNull() in setOf('=', '+', '-', '@', '\t', '\r')) "'$text" else text
        return "\"" + safe.replace("\"", "\"\"") + "\""
    }
    val rows = data.services.map { service ->
        listOf(
            service.date, cell(data.thing(service.thingId)?.name.orEmpty()), cell(service.name), moneyText(service.cost, "").replace(",", ""),
            service.odometer?.toString().orEmpty(), cell(service.shop), cell(service.note),
        ).joinToString(",")
    }
    // The mark at the start tells Excel that this is UTF-8.
    return "\uFEFF" + (listOf("Date,Thing,What,Cost,Odometer (km),Shop,Note") + rows).joinToString("\r\n", postfix = "\r\n")
}
