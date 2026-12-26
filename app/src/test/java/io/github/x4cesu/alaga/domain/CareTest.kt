package io.github.x4cesu.alaga.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CareTest {
    private fun day(text: String): LocalDate = LocalDate.parse(text)
    private fun done(date: String, odometer: Int? = null) = Done(day(date), odometer)
    private val monthly = Rule(1, Period.MONTH)
    private val yearly = Rule(1, Period.YEAR, fixed = true)
    private val oil = Rule(6, Period.MONTH, 5_000)

    @Test
    fun `the next date counts from the last time it was done`() {
        assertEquals(day("2026-02-10"), nextDue(monthly, done("2026-01-10"), emptyList()).date)
        assertEquals(day("2026-04-05"), nextDue(monthly, done("2026-01-10"), listOf(done("2026-03-05"), done("2026-02-01"))).date)
        // An older service that is added later changes nothing.
        assertEquals(day("2026-02-10"), nextDue(monthly, done("2026-01-10"), listOf(done("2025-06-01"))).date)
    }

    @Test
    fun `the end of a month stays the end of a month`() {
        assertEquals(day("2026-02-28"), nextDue(monthly, done("2026-01-31"), emptyList()).date)
        val end = Rule(1, Period.MONTH, fixed = true)
        assertEquals(day("2026-02-28"), nextDue(end, done("2026-01-31"), listOf(done("2026-01-30"))).date)
        assertEquals(day("2026-03-31"), nextDue(end, done("2026-01-31"), listOf(done("2026-01-30"), done("2026-02-27"))).date)
        assertEquals(day("2025-02-28"), nextDue(yearly, done("2024-02-29"), listOf(done("2024-02-20"))).date)
        assertEquals(day("2028-02-29"), nextDue(yearly, done("2024-02-29"), listOf(done("2027-03-02"))).date)
    }

    @Test
    fun `a fixed date does not move when it is done early or late`() {
        val first = done("2026-06-10")
        assertEquals(day("2026-06-10"), nextDue(yearly, first, emptyList()).date)
        assertEquals("early", day("2027-06-10"), nextDue(yearly, first, listOf(done("2026-05-20"))).date)
        assertEquals("late", day("2027-06-10"), nextDue(yearly, first, listOf(done("2026-07-01"))).date)
        assertEquals("on the day", day("2027-06-10"), nextDue(yearly, first, listOf(done("2026-06-10"))).date)
        assertEquals("very late", day("2029-06-10"), nextDue(yearly, first, listOf(done("2028-08-01"))).date)
        assertEquals("twice", day("2027-06-10"), nextDue(yearly, first, listOf(done("2026-05-20"), done("2026-05-21"))).date)
        assertEquals("history", day("2026-06-10"), nextDue(yearly, first, listOf(done("2024-06-01"))).date)
    }

    @Test
    fun `date or distance, whichever comes first`() {
        val due = nextDue(oil, done("2026-01-01", 40_000), emptyList())
        assertEquals(Due(day("2026-01-01"), day("2026-07-01"), 40_000, 45_000), due)
        val far = statusOf(due, 7, day("2026-02-01"), listOf(done("2026-02-01", 44_680)))
        assertEquals("320 km", far.text)
        assertEquals(Level.SOON, far.level)
        assertEquals(0.936f, far.fraction, 0.001f)
        val old = statusOf(due, 7, day("2026-06-26"), listOf(done("2026-06-26", 41_000)))
        assertEquals("5 days", old.text)
        assertEquals(Level.SOON, old.level)
        val fine = statusOf(due, 7, day("2026-02-01"), listOf(done("2026-02-01", 41_000)))
        assertEquals(Level.FINE, fine.level)
        val over = statusOf(due, 7, day("2026-02-01"), listOf(done("2026-02-01", 45_120)))
        assertEquals(Level.LATE to "120 km over", over.level to over.text)
        val late = statusOf(due, 7, day("2026-07-05"), listOf(done("2026-02-01", 41_000)))
        assertEquals(Level.LATE to "4 days late", late.level to late.text)
        assertEquals(1f, late.fraction)
    }

    @Test
    fun `a service without an odometer number keeps the last known one`() {
        val due = nextDue(oil, done("2026-01-01", 40_000), listOf(done("2026-03-01", 43_000), done("2026-04-01")))
        assertEquals(48_000, due.odometer)
        assertEquals(day("2026-10-01"), due.date)
        assertNull(nextDue(oil, done("2026-01-01"), emptyList()).odometer)
    }

    @Test
    fun `a service on the day the task was made counts from its own odometer number`() {
        assertEquals(53_600, nextDue(oil, done("2026-01-01", 48_000), listOf(done("2026-01-01", 48_600))).odometer)
    }

    @Test
    fun `a replaced odometer keeps the distance that was left`() {
        val due = nextDue(Rule(0, Period.MONTH, 5_000), done("2026-01-01", 78_000), emptyList())
        val before = listOf(done("2026-01-01", 78_000), done("2026-02-01", 80_000))
        assertEquals("3,000 km", statusOf(due, 7, day("2026-02-01"), before).text)
        assertEquals("3,000 km", statusOf(due, 7, day("2026-02-02"), before + done("2026-02-02", 100)).text)
        assertEquals("100 km over", statusOf(due, 7, day("2026-04-02"), before + done("2026-02-02", 100) + done("2026-04-02", 3_200)).text)
        // A number that was typed wrong and then corrected is no new odometer.
        assertEquals("2,900 km", statusOf(due, 7, day("2026-02-03"), before + done("2026-02-02", 800_000) + done("2026-02-03", 80_100)).text)
    }

    @Test
    fun `due today is full, and the time left is never rounded up`() {
        val due = nextDue(monthly, done("2026-01-10"), emptyList())
        assertEquals("Today", statusOf(due, 7, day("2026-02-10"), emptyList()).text)
        assertEquals("Tomorrow", statusOf(due, 7, day("2026-02-09"), emptyList()).text)
        assertTrue(statusOf(due, 7, day("2026-02-09"), emptyList()).fraction < 1f)
        assertEquals("1 day", span(day("2026-01-01"), day("2026-01-02")))
        assertEquals("5 weeks", span(day("2026-01-01"), day("2026-02-11")))
        assertEquals("3 months", span(day("2026-01-01"), day("2026-04-30")))
        assertEquals("2 years", span(day("2026-01-01"), day("2028-12-30")))
    }

    @Test
    fun `the day is guessed from how far it usually goes`() {
        val readings = listOf(done("2026-01-01", 40_000), done("2026-01-31", 41_500))
        assertEquals(day("2026-04-11"), expectedDay(45_000, readings))
        assertEquals("reached, so the next morning", day("2026-02-01"), expectedDay(41_000, readings))
        assertNull("one reading", expectedDay(45_000, readings.take(1)))
        assertNull("too soon", expectedDay(45_000, listOf(done("2026-01-01", 40_000), done("2026-01-05", 41_500))))
        assertNull("not moving", expectedDay(45_000, listOf(done("2026-01-01", 40_000), done("2026-03-05", 40_000))))
        // Readings from before a new odometer do not count.
        assertNull(expectedDay(3_000, listOf(done("2026-01-01", 40_000), done("2026-03-01", 100))))
    }

    @Test
    fun `an odometer that goes back is doubted`() {
        val readings = listOf(done("2026-01-01", 40_000), done("2026-03-01", 42_000))
        assertNull(readingDoubt(43_000, day("2026-04-01"), readings))
        assertEquals(readings[1], readingDoubt(41_000, day("2026-04-01"), readings))
        assertNull(readingDoubt(41_000, day("2026-02-01"), readings))
        assertEquals("higher than a later one", readings[1], readingDoubt(42_500, day("2026-02-01"), readings))
    }

    @Test
    fun `reminders come before, on the day, and weekly while late`() {
        val due = day("2026-06-10")
        assertEquals(day("2026-06-03"), reminderDay(due, 7, day("2026-01-01")))
        assertEquals(day("2026-06-03"), reminderDay(due, 7, day("2026-06-03")))
        assertEquals(due, reminderDay(due, 7, day("2026-06-04")))
        assertEquals(due, reminderDay(due, 7, due))
        assertEquals(day("2026-06-17"), reminderDay(due, 7, day("2026-06-11")))
        assertEquals(day("2026-06-17"), reminderDay(due, 7, day("2026-06-17")))
        assertEquals(day("2026-06-24"), reminderDay(due, 7, day("2026-06-18")))
    }

    @Test
    fun `money and odometer text is read strictly`() {
        assertEquals(125_050L, parseMoney("1,250.50"))
        assertNull(parseMoney("85,50"))
        assertNull(parseMoney("-5"))
        assertEquals("₱1,250.50", moneyText(125_050, "₱"))
        assertEquals("1250.50", plainMoney(125_050))
        assertEquals(48_680, parseOdometer("48,680"))
        assertNull(parseOdometer("48.5"))
        assertNull(parseOdometer("-4"))
    }

    @Test
    fun `every example can be used as it is`() {
        Kind.entries.flatMap(::startersFor).forEach { assertTrue(it.name, it.rule.every > 0 && !(it.rule.fixed && it.rule.distance > 0)) }
        listOf(Kind.HOME, Kind.APPLIANCE, Kind.BICYCLE).forEach { kind -> assertTrue(startersFor(kind).all { it.rule.distance == 0 }) }
    }
}
