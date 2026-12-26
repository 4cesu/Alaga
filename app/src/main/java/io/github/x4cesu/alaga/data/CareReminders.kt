package io.github.x4cesu.alaga.data

import io.github.x4cesu.alaga.domain.Level
import io.github.x4cesu.alaga.domain.distanceText
import io.github.x4cesu.alaga.domain.reminderDay
import io.github.x4cesu.alaga.domain.span
import io.github.x4cesu.alaga.kit.Notice
import io.github.x4cesu.alaga.kit.Page
import io.github.x4cesu.alaga.kit.ReminderSource
import io.github.x4cesu.alaga.kit.SettingsRepository
import io.github.x4cesu.alaga.kit.TimeSource
import java.time.Instant
import java.time.LocalDate

const val REMIND = "remind"
const val ASK_ODOMETER = "ask_odometer"
private const val DAYS_BETWEEN_READINGS = 30L

/** Reminds of tasks before and on their day, weekly while late, and asks for the odometer once a month. */
class CareReminders(private val care: Care, private val settings: SettingsRepository, private val time: TimeSource) : ReminderSource {
    private class Plan(val tag: String, val due: LocalDate, val warnDays: Int, val again: Long, val notice: (LocalDate) -> Notice)

    private suspend fun plans(today: LocalDate): List<Plan> {
        val saved = settings.current()
        val data = care.read()
        val tasks = if (!saved.isOn(REMIND, true)) emptyList() else data.active.flatMap { thing ->
            data.tasksNow(thing.id, today).mapNotNull { now ->
                val day = now.status.day ?: return@mapNotNull null
                val tag = "task:${now.task.id}:${now.status.due.date}:${now.status.due.odometer}"
                Plan(tag, day, now.task.warnDays, 7) { Notice(tag, "${thing.name}: ${now.task.name}", textOf(now, it), "Something needs care", Page("done", now.task.id)) }
            }
        }
        val readings = if (!saved.isOn(ASK_ODOMETER, true)) emptyList() else data.active.filter { thing -> data.tasksOf(thing.id).any { it.distance > 0 } }.mapNotNull { thing ->
            val last = data.odometers(thing.id).lastOrNull() ?: return@mapNotNull null
            val tag = "reading:${thing.id}:${last.date}"
            Plan(tag, last.date.plusDays(DAYS_BETWEEN_READINGS), 0, DAYS_BETWEEN_READINGS) {
                Notice(tag, "How far has ${thing.name} gone?", "The last number was ${distanceText(last.odometer ?: 0)}. A new one keeps its reminders right.", "An odometer to check", Page("reading", thing.id))
            }
        }
        return tasks + readings
    }

    private fun textOf(now: TaskNow, today: LocalDate): String {
        val status = now.status
        return when {
            status.level == Level.LATE -> when (status.text) {
                "Today" -> "It is due today."
                "Now" -> "It is due now."
                else -> "It is ${status.text}."
            }
            status.due.date == status.day -> if (status.due.date == today.plusDays(1)) "It is due tomorrow." else "Due in ${span(today, status.due.date ?: today)}."
            else -> "It is probably due soon, at ${distanceText(status.due.odometer ?: 0)}. Check the odometer."
        }
    }

    private suspend fun momentOf(day: LocalDate): Instant = day.atTime(settings.current().reminderTime).atZone(time.zone()).toInstant()

    override suspend fun between(from: Instant, to: Instant): List<Notice> {
        val today = to.atZone(time.zone()).toLocalDate()
        val first = from.atZone(time.zone()).toLocalDate()
        val days = generateSequence(first) { it.plusDays(1) }.takeWhile { it <= today }.toList().filter { momentOf(it).let { at -> at > from && at <= to } }
        return plans(today).filter { plan -> days.any { reminderDay(plan.due, plan.warnDays, it, plan.again) == it } }.map { it.notice(today) }
    }

    override suspend fun nextAfter(time: Instant): Instant? {
        val today = time.atZone(this.time.zone()).toLocalDate()
        val first = if (momentOf(today) > time) today else today.plusDays(1)
        return plans(today).minOfOrNull { reminderDay(it.due, it.warnDays, first, it.again) }?.let { momentOf(it) }
    }

    /** A task that was done gets a new due date, so its old notice goes away. */
    override suspend fun stillTrue(tags: Set<String>): Set<String> = plans(time.today()).map { it.tag }.toSet() intersect tags
}
