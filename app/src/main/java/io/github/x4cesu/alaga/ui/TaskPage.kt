package io.github.x4cesu.alaga.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.x4cesu.alaga.Brand
import io.github.x4cesu.alaga.data.CareData
import io.github.x4cesu.alaga.data.DATES
import io.github.x4cesu.alaga.data.MAX_DISTANCE
import io.github.x4cesu.alaga.data.MAX_EVERY
import io.github.x4cesu.alaga.data.MAX_YEARS
import io.github.x4cesu.alaga.data.TaskRow
import io.github.x4cesu.alaga.domain.Period
import io.github.x4cesu.alaga.domain.Rule
import io.github.x4cesu.alaga.domain.parseOdometer
import io.github.x4cesu.alaga.domain.startersFor
import io.github.x4cesu.alaga.kit.*
import java.time.LocalDate
import kotlinx.serialization.Serializable

private val WARN_DAYS = listOf(0, 1, 3, 7, 14, 30, 60)

/** Texts stay as typed. [last] and [next] are both kept, so switching the kind of schedule back and forth loses nothing. */
@Serializable
private data class TaskDraft(
    val name: String = "", val fixed: Boolean = false, val every: String = "6", val period: Period = Period.MONTH, val distance: String = "",
    val last: String, val next: String? = null, val odometer: String = "", val warnDays: Int = 7,
) {
    fun with(rule: Rule) = copy(fixed = rule.fixed, every = "${rule.every}", period = rule.period, distance = if (rule.distance > 0) "${rule.distance}" else "")
}

private fun draftOf(data: CareData, thingId: Long, task: TaskRow?, today: LocalDate): TaskDraft {
    val known = data.odometers(thingId).lastOrNull()?.odometer?.toString().orEmpty()
    if (task == null) return TaskDraft(last = today.toString(), odometer = known)
    val due = data.statusOf(task, today).due
    return TaskDraft(
        task.name, task.fixed, if (task.every > 0) "${task.every}" else "", task.period, if (task.distance > 0) "${task.distance}" else "",
        minOf(due.from, today).coerceIn(DATES).toString(), due.date?.coerceIn(DATES)?.toString(), task.startOdometer?.toString() ?: known, task.warnDays,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskPage(data: CareData, thingId: Long, id: Long) {
    val app = LocalApp.current
    val today = rememberToday()
    val thing = data.thing(thingId)
    val task = data.task(id)
    val start = remember { draftOf(data, thingId, task, today) }
    var draft by rememberDraft(TaskDraft.serializer(), start)
    var tried by rememberSaveable { mutableStateOf(false) }
    FormPage(if (id == 0L) "Add a task" else "Change task", changed = draft != start) {
        if (thing == null || (id != 0L && task == null)) {
            EmptyText("This task was deleted.")
            return@FormPage
        }
        Hint(thing.name, Modifier.padding(bottom = 10.dp))
        val moves = thing.kind.moves
        val counts = moves && !draft.fixed
        if (id == 0L) {
            val taken = data.tasksOf(thingId).map { it.name.lowercase() }
            FlowRow(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                startersFor(thing.kind).filter { it.name.lowercase() !in taken }.forEach { starter ->
                    Chip(starter.name, draft.name == starter.name) { draft = draft.with(starter.rule).copy(name = starter.name, warnDays = starter.warnDays) }
                }
            }
        }
        TextInput("What needs to be done?", draft.name) { draft = draft.copy(name = it) }
        Section("How often") {
            Segments(listOf(false, true), draft.fixed, { if (it) "On a fixed date" else "After the last time" }) { draft = draft.copy(fixed = it) }
            Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                NumberInput("Every", draft.every, Modifier.weight(1f)) { draft = draft.copy(every = it) }
                Box(Modifier.weight(1.4f)) { PickRow("Counted in", Period.entries, draft.period, { it.many }) { draft = draft.copy(period = it) } }
            }
            if (counts) {
                NumberInput("Or every so many km (optional)", draft.distance, Modifier.padding(top = 12.dp)) { draft = draft.copy(distance = it) }
                Hint("Whichever comes first. Leave one of them empty if you do not need it.", Modifier.padding(top = 6.dp))
            }
            Hint(if (draft.fixed) "For things like a registration. Doing it early or late does not move the date." else "The examples are only a start. Follow the owner's manual.", Modifier.padding(top = 6.dp))
        }
        val serviced = task != null && !task.fixed && data.services.any { it.taskId == id }
        val distance = parseOdometer(draft.distance) ?: 0
        val asksOdometer = counts && distance > 0 && (!serviced || !data.knowsOdometerOf(checkNotNull(task)))
        if (draft.fixed) {
            Section("Next date") { DateRow("Next due", draft.next?.let(LocalDate::parse), DATES, today) { draft = draft.copy(next = it.toString()) } }
        } else if (!serviced) {
            Section("Last time") {
                DateRow("Last done", LocalDate.parse(draft.last), DATES.start..today, today) { draft = draft.copy(last = it.toString()) }
                Hint("Not sure? Leave it on today, and ${Brand.NAME} counts from now.")
                if (asksOdometer) NumberInput("Odometer at that time, km", draft.odometer, Modifier.padding(top = 12.dp)) { draft = draft.copy(odometer = it) }
            }
        } else if (asksOdometer) {
            Section("Last time") {
                NumberInput("Odometer at that time, km", draft.odometer) { draft = draft.copy(odometer = it) }
                Hint("It was last done on ${longDate(LocalDate.parse(draft.last))}, without an odometer number.", Modifier.padding(top = 6.dp))
            }
        }
        Section("Reminder") {
            PickRow("Remind me", WARN_DAYS, draft.warnDays, { if (it == 0) "Only on the day" else if (it == 1) "1 day before, and on the day" else "$it days before, and on the day" }) { draft = draft.copy(warnDays = it) }
        }
        val every = if (draft.every.isBlank()) 0 else draft.every.trim().toIntOrNull() ?: -1
        val problem = when {
            draft.name.isBlank() -> "Type what needs to be done."
            every !in 0..MAX_EVERY -> "Enter how often as a whole number up to $MAX_EVERY."
            draft.period == Period.YEAR && every > MAX_YEARS -> "Enter $MAX_YEARS years or less."
            counts && draft.distance.isNotBlank() && distance !in 1..MAX_DISTANCE -> "Enter the distance as a whole number, such as 5000."
            every == 0 && (!counts || distance == 0) -> "Enter how often."
            draft.fixed && draft.next == null -> "Choose the next date."
            asksOdometer && parseOdometer(draft.odometer) == null -> "Enter the odometer, such as 48680."
            else -> null
        }
        Problem(problem.takeIf { tried })
        MainButton("Save task", Modifier.fillMaxWidth().padding(top = 12.dp)) {
            tried = true
            if (problem != null) return@MainButton
            // The next date shown is worked out from the first one. Saving it back would turn the 31st into the 28th for good.
            val sameDates = task != null && task.fixed && draft.fixed && draft.next == start.next && every == task.every && draft.period == task.period
            val keepsStart = sameDates || (serviced && !draft.fixed)
            val row = TaskRow(
                id, thingId, draft.name, every, draft.period, if (counts) distance else 0, draft.fixed,
                if (keepsStart) checkNotNull(task).start else if (draft.fixed) checkNotNull(draft.next) else draft.last,
                if (asksOdometer) parseOdometer(draft.odometer) else if (keepsStart) checkNotNull(task).startOdometer else null, 0, draft.warnDays,
            )
            app.edit(app::back) { app.container.care.saveTask(row) }
        }
        if (id != 0L) {
            // The page to mark it as done lies below this one, and closes too.
            QuietButton("Delete task", Modifier.padding(top = 24.dp), danger = true) { app.edit({ app.back(); app.close("done", id) }) { app.container.care.deleteTask(id) } }
            Hint("What was done stays in the history.", Modifier.padding(top = 6.dp))
        }
    }
}
