package io.github.x4cesu.alaga.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil

/** How an interval in time is counted. */
enum class Period(val one: String, val many: String) {
    DAY("day", "days"), WEEK("week", "weeks"), MONTH("month", "months"), YEAR("year", "years");

    /** Always counted from [start], so the 31st stays the 31st after a short month. */
    fun after(start: LocalDate, count: Long): LocalDate = when (this) {
        DAY -> start.plusDays(count)
        WEEK -> start.plusWeeks(count)
        MONTH -> start.plusMonths(count)
        YEAR -> start.plusYears(count)
    }
}

/** When something needs care again. Zero turns [every] or [distance] off. A [fixed] rule keeps its calendar date, like a registration. */
data class Rule(val every: Int, val period: Period, val distance: Int = 0, val fixed: Boolean = false)

/** One time it was done, or one look at the odometer. */
data class Done(val date: LocalDate, val odometer: Int? = null)

/** The stretch from the last time to the next. Dates and odometer numbers are null when the rule does not use them. */
data class Due(val from: LocalDate, val date: LocalDate?, val fromOdometer: Int?, val odometer: Int?)

/** For a fixed rule [start] is the first due date. For others it is the last time it was done. */
fun nextDue(rule: Rule, start: Done, services: List<Done>): Due {
    if (rule.fixed) return nextFixed(rule, start.date, services)
    // On the same day, a service comes after the start.
    val all = (listOf(start) + services).sortedBy { it.date }
    val last = all.last().date
    val odometer = all.lastOrNull { it.odometer != null }?.odometer
    val measured = rule.distance > 0 && odometer != null
    return Due(
        last, if (rule.every > 0) rule.period.after(last, rule.every.toLong()) else null,
        odometer.takeIf { measured }, if (measured) odometer!! + rule.distance else null,
    )
}

private fun nextFixed(rule: Rule, first: LocalDate, services: List<Done>): Due {
    fun date(turn: Long) = rule.period.after(first, turn * rule.every)
    var turn = 0L
    services.map { it.date }.sorted().forEach { done ->
        // A service from before the last turn belongs to the past, and changes nothing.
        if (done > date(turn - 1)) {
            turn++
            while (date(turn) <= done) turn++
        }
    }
    return Due(date(turn - 1), date(turn), null, null)
}

enum class Level { LATE, SOON, FINE }

/** How a task stands today. [fraction] fills its bar. */
data class Status(val due: Due, val level: Level, val fraction: Float, val text: String, val expected: LocalDate?) {
    /** The day to remind about, whichever comes first. */
    val day: LocalDate? get() = listOfNotNull(due.date, expected).minOrNull()
}

private const val ALMOST = 0.97f
private const val SOON_PART = 10

/** After the odometer was replaced, the distance that was left goes on from the new number. */
private fun Due.onNewOdometer(readings: List<Done>): Due {
    val now = readings.lastOrNull()?.odometer
    if (odometer == null || fromOdometer == null || now == null || now >= fromOdometer) return this
    val cut = readings.replacedAt()
    if (cut == 0) return this
    val shift = readings[cut - 1].odometer!! - readings[cut].odometer!!
    return copy(fromOdometer = fromOdometer - shift, odometer = odometer - shift)
}

/** Whichever of date and distance comes first decides. */
fun statusOf(planned: Due, warnDays: Int, today: LocalDate, readings: List<Done>): Status {
    val due = planned.onNewOdometer(readings)
    val now = readings.lastOrNull()?.odometer
    val days = due.date?.let { ChronoUnit.DAYS.between(today, it) }
    val away = if (due.odometer != null && now != null) due.odometer - now else null
    val byDate = days?.let { part(it, ChronoUnit.DAYS.between(due.from, due.date)) }
    val byDistance = away?.let { part(it.toLong(), (due.odometer!! - due.fromOdometer!!).toLong()) }
    val late = (days != null && days <= 0) || (away != null && away <= 0)
    val soon = (days != null && days <= warnDays) || (away != null && away <= (due.odometer!! - due.fromOdometer!!) / SOON_PART)
    val distanceFirst = away != null && (byDate == null || (byDistance ?: 0f) > byDate)
    val text = when {
        distanceFirst -> if (away!! < 0) "${distanceText(-away)} over" else if (away == 0) "Now" else distanceText(away)
        days == null -> ""
        days < 0 -> "${span(due.date, today)} late"
        days == 0L -> "Today"
        days == 1L -> "Tomorrow"
        else -> span(today, due.date)
    }
    return Status(
        due, if (late) Level.LATE else if (soon) Level.SOON else Level.FINE,
        if (late) 1f else maxOf(byDate ?: 0f, byDistance ?: 0f).coerceIn(0f, ALMOST), text,
        due.odometer?.let { expectedDay(it, readings) },
    )
}

private fun part(left: Long, whole: Long): Float = if (left <= 0) 1f + -left / whole.coerceAtLeast(1).toFloat() else 1f - left / whole.coerceAtLeast(1).toFloat()

fun counted(number: Long, one: String, many: String) = if (number == 1L) "1 $one" else "$number $many"

fun distanceText(kilometers: Int) = "%,d km".format(java.util.Locale.US, kilometers)

/** Such as "5 days", "6 weeks" or "3 years". Rounded down, so it never promises more time than there is. */
fun span(from: LocalDate, to: LocalDate): String {
    val days = ChronoUnit.DAYS.between(from, to)
    val months = ChronoUnit.MONTHS.between(from, to)
    val (number, period) = when {
        days < 28 -> days to Period.DAY
        months < 3 -> days / 7 to Period.WEEK
        months < 24 -> months to Period.MONTH
        else -> ChronoUnit.YEARS.between(from, to) to Period.YEAR
    }
    return counted(number, period.one, period.many)
}

/** The first reading of the newest odometer. A falling number means that it was replaced. */
private fun List<Done>.replacedAt(): Int = indices.lastOrNull { it > 0 && get(it).odometer!! < get(it - 1).odometer!! } ?: 0

private const val MIN_DAYS_TO_GUESS = 14L
private const val MAX_DAYS_AHEAD = 3650.0

/** Guesses the day from how far it usually goes. Null when there is too little to go on. [readings] are in order of time. */
fun expectedDay(odometer: Int, readings: List<Done>): LocalDate? {
    val useful = readings.drop(readings.replacedAt())
    val last = useful.lastOrNull() ?: return null
    val left = odometer - last.odometer!!
    // Whoever typed the number has just seen that it is due, so the reminder can wait for the next morning.
    if (left <= 0) return last.date.plusDays(1)
    val first = useful.first { it.date >= last.date.minusYears(1) }
    val days = ChronoUnit.DAYS.between(first.date, last.date)
    val gone = last.odometer - first.odometer!!
    if (days < MIN_DAYS_TO_GUESS || gone <= 0) return null
    return last.date.plusDays(ceil(left.toDouble() * days / gone).coerceAtMost(MAX_DAYS_AHEAD).toLong())
}

/** Why [odometer] looks wrong, or null. A replaced odometer can still be saved after asking. */
fun readingDoubt(odometer: Int, date: LocalDate, readings: List<Done>): Done? =
    readings.lastOrNull { it.date <= date }?.takeIf { it.odometer!! > odometer }
        ?: readings.firstOrNull { it.date > date }?.takeIf { it.odometer!! < odometer }

private const val DAYS_BETWEEN_NAGS = 7L

/** The first day on or after [from] to remind: [warnDays] before, on the day, and then once a week while it is late. */
fun reminderDay(due: LocalDate, warnDays: Int, from: LocalDate, again: Long = DAYS_BETWEEN_NAGS): LocalDate = when {
    from <= due.minusDays(warnDays.toLong()) -> due.minusDays(warnDays.toLong())
    from <= due -> due
    else -> due.plusDays((ChronoUnit.DAYS.between(due, from) + again - 1) / again * again)
}
