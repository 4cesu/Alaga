package io.github.x4cesu.alaga.data

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.x4cesu.alaga.FakeSecrets
import io.github.x4cesu.alaga.domain.Kind
import io.github.x4cesu.alaga.domain.Level
import io.github.x4cesu.alaga.domain.Period
import io.github.x4cesu.alaga.kit.AppException
import io.github.x4cesu.alaga.kit.Backups
import io.github.x4cesu.alaga.kit.PlainVault
import io.github.x4cesu.alaga.kit.SettingsRepository
import io.github.x4cesu.alaga.kit.TimeSource
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CareTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clock = object : TimeSource {
        var date: Instant = at("2026-12-01T08:00")
        override fun now() = date
        override fun zone(): ZoneId = ZoneId.of("Asia/Manila")
    }
    private val database = Room.inMemoryDatabaseBuilder(context, CareDatabase::class.java).allowMainThreadQueries().build()
    private val settings by lazy { SettingsRepository(PreferenceDataStoreFactory.create { File(folder.root, "s.preferences_pb") }) }
    private val vault by lazy { PlainVault(File(folder.root, "files")) }
    private val care by lazy { Care(database, vault, clock) }
    private val reminders by lazy { CareReminders(care, settings, clock) }

    @After
    fun close() = database.close()

    private fun at(text: String): Instant = LocalDateTime.parse(text).atZone(ZoneId.of("Asia/Manila")).toInstant()
    private val today get() = clock.today()
    private suspend fun car(odometer: Int? = 40_000) = care.saveThing(ThingRow(kind = Kind.CAR, name = "Car"), odometer).first
    private suspend fun task(row: TaskRow): TaskRow = care.saveTask(row).let { care.read().tasks.maxBy { it.id } }
    private suspend fun oil(car: Long) = task(TaskRow(thingId = car, name = "Oil", every = 6, period = Period.MONTH, distance = 5_000, start = "2026-12-01", startOdometer = 40_000))
    private suspend fun registration(car: Long, first: String) = task(TaskRow(thingId = car, name = "Registration", every = 1, period = Period.YEAR, fixed = true, start = first))
    private suspend fun status(id: Long) = care.read().let { it.statusOf(checkNotNull(it.task(id)), today) }
    private fun done(task: TaskRow, date: String, odometer: Int? = null, cost: Long = 0) =
        ServiceRow(thingId = task.thingId, taskId = task.id, name = task.name, date = date, odometer = odometer, cost = cost)

    private suspend fun refused(block: suspend () -> Unit): String {
        try {
            block()
        } catch (e: AppException) {
            return e.message.orEmpty()
        }
        fail("Should be refused")
        return ""
    }

    @Test
    fun `marking oil as done sets the next date and distance, and undo takes it back`() = runBlocking {
        val oil = oil(car())
        clock.date = at("2027-03-01T08:00")
        val undo = care.saveService(done(oil, "2027-03-01", 44_000, 185_000))
        assertEquals(LocalDate.parse("2027-09-01") to 49_000, status(oil.id).due.let { it.date to it.odometer })
        undo.run()
        assertEquals(LocalDate.parse("2027-06-01") to 45_000, status(oil.id).due.let { it.date to it.odometer })
        assertTrue(care.read().services.isEmpty())
    }

    @Test
    fun `a changed fixed date starts again, also when it was done before`() = runBlocking {
        val task = registration(car(), "2026-12-10")
        care.saveService(done(task, "2026-11-20"))
        assertEquals(LocalDate.parse("2027-12-10"), status(task.id).due.date)
        // A new name or reminder keeps the date.
        care.saveTask(care.read().tasks.single().copy(name = "LTO", warnDays = 30))
        assertEquals(LocalDate.parse("2027-12-10"), status(task.id).due.date)
        assertEquals("LTO", care.read().services.single().name)
        care.saveTask(care.read().tasks.single().copy(start = "2026-12-05"))
        assertEquals(LocalDate.parse("2026-12-05"), status(task.id).due.date)
        care.saveService(done(task, "2026-12-01"))
        assertEquals(LocalDate.parse("2027-12-05"), status(task.id).due.date)
    }

    @Test
    fun `a deleted task keeps its history, and a deleted thing takes everything with it`() = runBlocking {
        val car = car()
        val oil = oil(car)
        care.saveService(done(oil, "2026-12-01", 40_000, 100))
        val undo = care.deleteTask(oil.id)
        assertEquals(listOf<Long?>(null), care.read().services.map { it.taskId })
        undo.run()
        assertEquals(oil.id, care.read().services.single().taskId)
        val before = care.read()
        val back = care.deleteThing(car)
        assertEquals(CareData(), care.read())
        back.run()
        assertEquals(before, care.read())
    }

    @Test
    fun `a car that becomes something else has no kilometers left to wait for`() = runBlocking {
        val car = car()
        val oil = oil(car)
        val row = care.read().things.single()
        care.saveThing(row.copy(kind = Kind.OTHER))
        assertEquals(0, care.read().tasks.single().distance)
        care.saveThing(row)
        care.saveTask(oil.copy(every = 0))
        assertTrue(refused { care.saveThing(row.copy(kind = Kind.HOME)) }.contains("only kilometers"))
        assertEquals(Kind.CAR, care.read().things.single().kind)
    }

    @Test
    fun `after a restore on a new phone, the next service still counts`() = runBlocking {
        val task = registration(car(), "2026-12-10")
        care.saveService(done(task, "2026-11-20"))
        care.saveTask(care.read().tasks.single().copy(start = "2026-12-05"))
        care.deleteService(care.read().services.single().id)
        val saved = care.snapshot().data
        val fresh = Room.inMemoryDatabaseBuilder(context, CareDatabase::class.java).allowMainThreadQueries().build()
        val other = Care(fresh, vault, clock)
        other.replaceAll(other.check(saved, 1), emptyMap())
        other.saveService(done(other.read().tasks.single(), "2026-12-01"))
        assertEquals(LocalDate.parse("2027-12-05"), other.read().let { it.statusOf(it.tasks.single(), today) }.due.date)
        fresh.close()
    }

    @Test
    fun `a car found over its distance in the evening is reminded the next morning`() = runBlocking {
        val car = car()
        oil(car)
        clock.date = at("2026-12-15T18:00")
        care.saveReading(car, today, 45_200)
        assertEquals(at("2026-12-16T09:00"), reminders.nextAfter(clock.date))
        assertEquals("It is 200 km over.", reminders.between(clock.date, at("2026-12-16T09:00")).single().text)
    }

    @Test
    fun `what makes no sense is refused`() = runBlocking {
        val car = car()
        val home = care.saveThing(ThingRow(kind = Kind.HOME, name = "Home")).first
        assertTrue(refused { care.saveThing(ThingRow(kind = Kind.CAR, name = " ")) }.contains("name"))
        assertTrue(refused { care.saveTask(TaskRow(thingId = car, name = "X", every = 0, period = Period.DAY, start = "2026-12-01")) }.contains("how often"))
        assertTrue("a home has no odometer", refused { care.saveTask(TaskRow(thingId = home, name = "X", every = 0, period = Period.DAY, distance = 5, start = "2026-12-01")) }.contains("how often"))
        assertTrue(refused { care.saveService(ServiceRow(thingId = car, name = "X", date = "2026-12-02")) }.contains("still to come"))
        assertTrue(refused { care.saveReading(99, today, 5) }.contains("deleted"))
    }

    @Test
    fun `one reading a day, and undoing a second one brings back the first`() = runBlocking {
        val car = car()
        val undo = care.saveReading(car, today, 40_100)
        assertEquals(listOf(40_100), care.read().readings.map { it.odometer })
        undo.run()
        assertEquals(listOf(40_000), care.read().readings.map { it.odometer })
    }

    @Test
    fun `reminders come before, on the day and weekly, and stop when it is done`() = runBlocking {
        val task = registration(car(null), "2026-12-20")
        assertEquals(at("2026-12-13T09:00"), reminders.nextAfter(at("2026-12-01T08:00")))
        assertEquals(at("2026-12-20T09:00"), reminders.nextAfter(at("2026-12-13T09:00")))
        assertEquals(at("2026-12-27T09:00"), reminders.nextAfter(at("2026-12-20T09:00")))
        val notice = reminders.between(at("2026-12-13T08:59"), at("2026-12-13T09:00")).single()
        assertEquals("Car: Registration" to "Due in 7 days.", notice.title to notice.text)
        assertTrue(reminders.between(at("2026-12-13T09:00"), at("2026-12-14T09:00")).isEmpty())
        assertEquals("It is due today.", reminders.between(at("2026-12-20T08:00"), at("2026-12-20T09:00")).single().text)
        assertEquals("It is 1 week late.".replace("1 week", "7 days"), reminders.between(at("2026-12-26T08:00"), at("2026-12-27T09:00")).single().text)
        assertEquals("the phone was off, one notice is enough", 1, reminders.between(at("2026-12-12T08:00"), at("2026-12-21T09:00")).size)
        clock.date = at("2026-12-20T10:00")
        assertEquals(setOf(notice.tag), reminders.stillTrue(setOf(notice.tag)))
        care.saveService(done(task, "2026-12-20"))
        assertTrue(reminders.stillTrue(setOf(notice.tag)).isEmpty())
        assertEquals(at("2027-12-13T09:00"), reminders.nextAfter(clock.date))
        settings.update { it.with(REMIND, false) }
        assertNull(reminders.nextAfter(clock.date))
    }

    @Test
    fun `the odometer is asked for once a month, but only when a task needs it`() = runBlocking {
        val car = car()
        registration(car, "2028-01-01")
        assertEquals(at("2027-12-25T09:00"), reminders.nextAfter(clock.date))
        oil(car)
        assertEquals(at("2026-12-31T09:00"), reminders.nextAfter(clock.date))
        val notice = reminders.between(at("2026-12-31T08:00"), at("2026-12-31T09:00")).single()
        assertEquals("How far has Car gone?", notice.title)
        care.saveReading(car, LocalDate.parse("2026-12-31"), 40_900)
        assertTrue(reminders.stillTrue(setOf(notice.tag)).isEmpty())
        // 30 km a day: 45,000 is reached after another 137 days, before the six months are over.
        assertEquals(LocalDate.parse("2027-05-17"), status(care.read().tasks.last().id).expected)
    }

    @Test
    fun `an archived thing is quiet and keeps its history`() = runBlocking {
        val car = car()
        val oil = oil(car)
        care.saveService(done(oil, "2026-12-01", 40_000))
        care.archive(car, away = true)
        assertNull(reminders.nextAfter(clock.date))
        assertTrue(care.read().thingsNow(today).isEmpty())
        assertEquals(1, care.read().servicesOf(car).size)
    }

    @Test
    fun `the most urgent comes first`() = runBlocking {
        val car = car()
        oil(car)
        registration(car, "2026-12-03")
        val aircon = care.saveThing(ThingRow(kind = Kind.APPLIANCE, name = "Aircon")).first
        care.saveTask(TaskRow(thingId = aircon, name = "Cleaning", every = 3, period = Period.MONTH, start = "2026-08-25"))
        val now = care.read().thingsNow(today)
        assertEquals(listOf("Aircon", "Car"), now.map { it.thing.name })
        assertEquals(listOf(Level.SOON, Level.FINE), now.last().tasks.map { it.status.level })
        assertEquals("6 days late", now.first().tasks.single().status.text)
    }

    @Test
    fun `a backup with pictures comes back the same`() = runBlocking {
        val photo = vault.add(byteArrayOf(1, 2, 3))
        val car = care.saveThing(ThingRow(kind = Kind.CAR, name = "Car", photo = photo, bought = "2020-02-29"), 40_000).first
        val oil = oil(car)
        care.saveService(done(oil, "2026-12-01", 40_000, 185_050).copy(photo = vault.add(byteArrayOf(9))))
        settings.update { it.copy(started = true) }
        val backups = Backups(context, care, settings, clock, FakeSecrets())
        val file = File(folder.root, "x.alaga")
        backups.save(Uri.fromFile(file), "secret")
        val before = care.read()
        care.deleteAll()
        assertTrue(vault.names().isEmpty())
        assertTrue(backups.pick(Uri.fromFile(file)))
        backups.restore(backups.openPicked("secret"))
        val after = care.read()
        assertEquals(before.services.map { it.copy(photo = "") }, after.services.map { it.copy(photo = "") })
        assertEquals(before.tasks to before.readings, after.tasks to after.readings)
        assertArrayEquals(byteArrayOf(1, 2, 3), vault.read(after.things.single().photo))
        assertEquals(after.files, vault.names())
    }

    @Test
    fun `a backup with impossible data is refused`() = runBlocking {
        val car = car()
        registration(car, "2026-12-10")
        val good = care.read()
        fun check(data: CareData) = care.check(Json.encodeToJsonElement(CareData.serializer(), data), 1)
        check(good)
        val task = good.tasks.single()
        val service = ServiceRow(1, car, task.id, "X", "2026-12-01")
        listOf(
            good.copy(things = good.things.map { it.copy(photo = "../../databases/care.db") }),
            good.copy(things = good.things + good.things),
            good.copy(tasks = listOf(task.copy(every = 0))),
            good.copy(tasks = listOf(task.copy(distance = 10))),
            good.copy(tasks = listOf(task.copy(thingId = 99))),
            good.copy(services = listOf(service.copy(cost = -1))),
            good.copy(services = listOf(service.copy(taskId = 99))),
            good.copy(services = listOf(service.copy(date = "+12026-12-01"))),
            good.copy(readings = good.readings + ReadingRow(77, car, today.toString(), 5)),
        ).forEach { bad -> assertThrows(bad.toString(), IllegalArgumentException::class.java) { check(bad) } }
    }

    @Test
    fun `the CSV is safe to open in a spreadsheet`() = runBlocking {
        val car = car()
        care.saveService(ServiceRow(thingId = car, name = "=HYPERLINK(\"x\")", date = "2026-12-01", cost = 123_450, shop = "A, B", odometer = 40_000))
        assertEquals(
            "\uFEFFDate,Thing,What,Cost,Odometer (km),Shop,Note\r\n2026-12-01,\"Car\",\"'=HYPERLINK(\"\"x\"\")\",1234.50,40000,\"A, B\",\"\"\r\n", csvOf(care.read()),
        )
    }
}
