package io.github.x4cesu.alaga.data

import io.github.x4cesu.alaga.domain.Done
import io.github.x4cesu.alaga.domain.Rule
import io.github.x4cesu.alaga.domain.Status
import io.github.x4cesu.alaga.domain.nextDue
import io.github.x4cesu.alaga.domain.statusOf
import java.time.LocalDate
import kotlinx.serialization.Serializable

/** A task with how it stands today. */
class TaskNow(val task: TaskRow, val status: Status)

/** Things with the most urgent first. */
class ThingNow(val thing: ThingRow, val tasks: List<TaskNow>)

@Serializable
data class CareData(
    val things: List<ThingRow> = emptyList(), val tasks: List<TaskRow> = emptyList(),
    /** Both in order of time. */
    val services: List<ServiceRow> = emptyList(), val readings: List<ReadingRow> = emptyList(),
) {
    val active get() = things.filter { !it.archived }
    val archived get() = things.filter { it.archived }
    val files: Set<String> get() = (things.map { it.photo } + services.map { it.photo }).filter { it.isNotEmpty() }.toSet()

    fun thing(id: Long) = things.firstOrNull { it.id == id }
    fun task(id: Long) = tasks.firstOrNull { it.id == id }
    fun service(id: Long) = services.firstOrNull { it.id == id }
    fun tasksOf(thingId: Long) = tasks.filter { it.thingId == thingId }

    /** Newest first. */
    fun servicesOf(thingId: Long) = services.filter { it.thingId == thingId }.asReversed()

    // Sorted out once, because every bar on a page needs them.
    private val servicesByTask by lazy { services.filter { it.taskId != null }.groupBy { it.taskId } }
    private val odometersByThing by lazy {
        val read = readings.map { it.thingId to Done(LocalDate.parse(it.date), it.odometer) }
        val served = services.filter { it.odometer != null }.map { it.thingId to Done(LocalDate.parse(it.date), it.odometer) }
        // On one day the higher number is the later one.
        (read + served).groupBy({ it.first }, { it.second }).mapValues { (_, all) -> all.distinct().sortedWith(compareBy({ it.date }, { it.odometer })) }
    }

    /** Every known odometer number, oldest first. Services count too. */
    fun odometers(thingId: Long): List<Done> = odometersByThing[thingId].orEmpty()

    /** False when a distance was added later, and no odometer number says where to count from. */
    fun knowsOdometerOf(task: TaskRow) = task.startOdometer != null || servicesByTask[task.id].orEmpty().any { it.odometer != null }

    fun statusOf(task: TaskRow, today: LocalDate): Status {
        val services = servicesByTask[task.id].orEmpty().filter { it.id > task.countedUntil }.map { Done(LocalDate.parse(it.date), it.odometer) }
        return statusOf(nextDue(task.rule, Done(LocalDate.parse(task.start), task.startOdometer), services), task.warnDays, today, odometers(task.thingId))
    }

    fun tasksNow(thingId: Long, today: LocalDate) =
        tasksOf(thingId).map { TaskNow(it, statusOf(it, today)) }.sortedWith(compareBy({ it.status.level }, { -it.status.fraction }))

    fun thingsNow(today: LocalDate) =
        active.map { ThingNow(it, tasksNow(it.id, today)) }.filter { it.tasks.isNotEmpty() }
            .sortedWith(compareBy({ it.tasks.first().status.level }, { -it.tasks.first().status.fraction }))

    /** Leaves out rows that belong to nothing. */
    fun clean(): CareData {
        val known = things.map { it.id }.toSet()
        val tasks = tasks.filter { it.thingId in known }
        val owners = tasks.associate { it.id to it.thingId }
        return CareData(
            things, tasks,
            services.filter { it.thingId in known }.map { if (it.taskId == null || owners[it.taskId] == it.thingId) it else it.copy(taskId = null) },
            readings.filter { it.thingId in known },
        )
    }
}

val TaskRow.rule get() = Rule(every, period, distance, fixed)
