package io.github.x4cesu.alaga

import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.test.platform.app.InstrumentationRegistry
import io.github.x4cesu.alaga.data.ServiceRow
import io.github.x4cesu.alaga.data.TaskRow
import io.github.x4cesu.alaga.data.ThingRow
import io.github.x4cesu.alaga.domain.Kind
import io.github.x4cesu.alaga.domain.Period
import io.github.x4cesu.alaga.kit.Page
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
abstract class ScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    protected val care get() = rule.activity.container.care
    protected fun data() = runBlocking { care.read() }

    protected fun waitFor(text: String) = try {
        rule.waitUntilAtLeastOneExists(hasText(text, substring = true), 10_000)
    } catch (e: ComposeTimeoutException) {
        val shown = rule.onAllNodes(hasText("", substring = true)).fetchSemanticsNodes().map { node -> node.config.filter { it.key.name in setOf("Text", "EditableText") }.map { it.value } }
        throw AssertionError("\"$text\" is missing. Shown: $shown", e)
    }

    protected fun tap(text: String) {
        val button = (hasText(text) or hasContentDescription(text)) and hasClickAction()
        rule.waitUntilAtLeastOneExists(button, 10_000)
        rule.onAllNodes(button).onFirst().apply { runCatching { performScrollTo() } }.performClick()
    }

    /** The button in the form, not the title or the tab behind it. */
    protected fun tapLast(text: String) {
        rule.onAllNodes(hasText(text) and hasClickAction()).onLast().performScrollTo().performClick()
        rule.waitForIdle()
    }

    protected fun type(label: String, text: String) {
        val field = hasSetTextAction() and hasText(label, substring = true)
        rule.waitUntilAtLeastOneExists(field, 10_000)
        rule.onAllNodes(field).onFirst().performScrollTo().performTextInput(text)
        rule.waitForIdle()
    }

    protected fun start() {
        tap("Start")
        waitFor("Add your car")
    }

    protected fun turn(qualifiers: String) {
        RuntimeEnvironment.setQualifiers(qualifiers)
        rule.activityRule.scenario.onActivity { it.onConfigurationChanged(it.applicationContext.resources.configuration) }
        rule.waitForIdle()
    }

    protected fun addCar() = runBlocking {
        val today = LocalDate.now()
        val car = care.saveThing(ThingRow(kind = Kind.CAR, name = "Family car"), 40_000).first
        care.saveTask(TaskRow(thingId = car, name = "Oil change", every = 6, period = Period.MONTH, distance = 5_000, start = "$today", startOdometer = 40_000))
        care.saveTask(TaskRow(thingId = car, name = "Car wash", every = 2, period = Period.WEEK, start = "${today.minusDays(18)}"))
        care.saveService(ServiceRow(thingId = car, name = "New tires", date = "$today", cost = 1_200_000, shop = "Mang Jun"))
        car
    }
}

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36], qualifiers = "w360dp-h700dp")
class PhoneTest : ScreenTest() {
    @Test
    fun `a notification does not throw away what is being typed`() {
        start()
        tap("Add a thing")
        type("Name, such as", "Half typed")
        val link = shadowOf(MainActivity.pageIntent(rule.activity, Page("due"))).savedIntent
        rule.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(rule.activity, link) }
        waitFor("Save or leave this page first.")
        waitFor("Half typed")
    }

    @Test
    fun `a car gets a task from the examples, and it is marked as done with its cost`() {
        start()
        tap("Add a thing")
        tapLast("Save")
        waitFor("Give it a name")
        type("Name, such as", "Family car")
        type("Odometer now", "48680")
        tapLast("Save")
        waitFor("48,680 km on")
        tap("Add a task")
        tap("Oil change")
        tapLast("Save task")
        waitFor("Family car")
        rule.waitUntil(10_000) { data().tasks.size == 1 }
        assertEquals(5_000 to 48_680, data().tasks.single().let { it.distance to it.startOdometer })
        tap("Oil change, 5,000 km left".takeIf { shows(it) } ?: "Oil change, 6 months left")
        tapLast("Mark as done")
        waitFor("Enter the odometer")
        type("Odometer, km", "53,000")
        type("Cost", "1850.50")
        type("Shop", "Mang Jun")
        tapLast("Mark as done")
        rule.waitUntil(10_000) { data().services.size == 1 }
        assertEquals(185_050L to 53_000, data().services.single().let { it.cost to it.odometer })
        waitFor("Spent so far")
        tap("Back")
        tap("Costs")
        waitFor("By kind of care")
        waitFor("1,850.50")
        tap("More")
        waitFor("Ask for the odometer")
    }

    private fun shows(label: String): Boolean {
        waitForButton("Oil change, ")
        return rule.onAllNodes(hasContentDescription(label)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitForButton(start: String) = rule.waitUntilAtLeastOneExists(hasContentDescription(start, substring = true), 10_000)

    @Test
    fun `an odometer that goes back is asked about first`() {
        start()
        val car = addCar()
        runBlocking { care.saveReading(car, LocalDate.now().minusDays(1), 39_900) }
        waitFor("1 due now")
        tap("Things")
        tap("Family car")
        tap("Update")
        type("What does it show", "39000")
        tapLast("Save")
        waitFor("Is the odometer right?")
        assertEquals(40_000, data().readings.last().odometer)
        tap("Save anyway")
        rule.waitUntil(10_000) { data().readings.last().odometer == 39_000 }
    }

    @Test
    fun `renaming a task on a fixed date keeps the end of the month`() {
        start()
        runBlocking {
            val home = care.saveThing(ThingRow(kind = Kind.HOME, name = "Our home")).first
            care.saveTask(TaskRow(thingId = home, name = "Rent", every = 1, period = Period.MONTH, fixed = true, start = "2024-01-31"))
            care.saveService(ServiceRow(thingId = home, taskId = data().tasks.single().id, name = "Rent", date = "2024-01-31"))
        }
        rule.waitUntilAtLeastOneExists(hasContentDescription("Rent, ", substring = true), 10_000)
        rule.onAllNodes(hasContentDescription("Rent, ", substring = true)).onFirst().performClick()
        tap("Change this task")
        type("What needs to be done", "House ")
        tapLast("Save task")
        rule.waitUntil(10_000) { data().tasks.single().name.contains("House") }
        assertEquals("2024-01-31" to 0L, data().tasks.single().let { it.start to it.countedUntil })
    }

    @Test
    fun `a distance added to a task that was done asks for the odometer`() {
        start()
        addCar()
        val wash = data().tasks.first { it.name == "Car wash" }
        runBlocking { care.saveService(ServiceRow(thingId = wash.thingId, taskId = wash.id, name = wash.name, date = LocalDate.now().toString())) }
        rule.waitUntilAtLeastOneExists(hasContentDescription("Car wash, ", substring = true), 10_000)
        waitFor("Due next")
        rule.onAllNodes(hasContentDescription("Car wash, ", substring = true)).onFirst().performClick()
        tap("Change this task")
        type("Or every so many km", "1000")
        waitFor("without an odometer number")
        tapLast("Save task")
        rule.waitUntil(10_000) { data().task(wash.id)?.distance == 1_000 }
        assertEquals(41_000, data().let { it.statusOf(checkNotNull(it.task(wash.id)), LocalDate.now()) }.due.odometer)
    }

    @Test
    fun `turning the device keeps one bar and what was typed`() {
        start()
        addCar()
        waitFor("1 due now")
        repeat(2) {
            turn("w900dp-h400dp-land")
            turn("w360dp-h700dp-port")
        }
        rule.onAllNodes(hasText("More") and hasClickAction()).assertCountEquals(1)
        tap("Add a thing")
        type("Name, such as", "Aircon")
        turn("w900dp-h400dp-land")
        waitFor("Aircon")
        tapLast("Save")
        rule.waitUntil(10_000) { data().things.size == 2 }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1000dp-h700dp")
class TabletTest : ScreenTest() {
    @Test
    fun `a tablet shows the list and the thing side by side`() {
        start()
        addCar()
        runBlocking { care.saveThing(ThingRow(kind = Kind.HOME, name = "Our home")) }
        waitFor("1 due now")
        tap("Things")
        waitFor("Spent so far")
        tap("Our home")
        waitFor("What care does it need?")
        tap("Costs")
        waitFor("New tires")
    }
}
