package io.github.x4cesu.alaga

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.x4cesu.alaga.data.ASK_ODOMETER
import io.github.x4cesu.alaga.data.REMIND
import io.github.x4cesu.alaga.kit.*
import io.github.x4cesu.alaga.ui.*

val TABS = listOf(
    Tab("due", "Due", AppIcons.Calendar, "edit", "Add a thing"),
    Tab("things", "Things", AppIcons.Home, "edit", "Add a thing"),
    Tab("costs", "Costs", AppIcons.Chart),
    Tab("more", "More", AppIcons.More),
)

/** Pages a notification may open. */
val LINKABLE = setOf("due", "done", "reading")
/** Pages without a Save button at the bottom. A message there must not cover Back. */
val MESSAGE_BELOW = setOf("thing")
const val SECURE_SCREEN = false
const val BACKUP_NEEDS_PASSWORD = false
const val DELETE_WARNING = "This removes your things, their history, costs and pictures from this device."

private const val CURRENCY = "currency"
private val CURRENCIES = listOf("₱", "$", "€", "£", "¥", "₩", "₹", "RM", "Rp", "S$", "HK$", "AED ", "SAR ")
val Settings.currency: String get() = extras[CURRENCY] ?: CURRENCIES.first()

@Composable
fun AppPage(page: Page) {
    val loaded by LocalApp.current.container.data.collectAsStateWithLifecycle()
    val data = loaded ?: return
    when (page.route) {
        "things" -> ThingsScreen(data)
        "costs" -> CostsScreen(data)
        "thing" -> ThingPage(data, page.id)
        "edit" -> EditThingPage(data, page.id)
        "add-task" -> TaskPage(data, page.id, 0)
        "task" -> TaskPage(data, data.task(page.id)?.thingId ?: 0, page.id)
        "done" -> DonePage(data, page.id)
        "repair" -> RepairPage(data, page.id)
        "service" -> ServicePage(data, page.id)
        "receipt" -> ReceiptPage(data, page.id)
        "reading" -> ReadingPage(data, page.id)
        else -> DueScreen(data)
    }
}

@Composable
fun MoreExtras() {
    val app = LocalApp.current
    val settings = LocalSettings.current
    Section("Reminders") {
        SwitchRow("Remind me of care", "Before it is due, on the day, and weekly while it is late", settings.isOn(REMIND, true)) { on -> app.set { it.with(REMIND, on) } }
        Line()
        SwitchRow("Ask for the odometer", "Once a month, for tasks that count kilometers", settings.isOn(ASK_ODOMETER, true)) { on -> app.set { it.with(ASK_ODOMETER, on) } }
        Line()
        TimeRow("Reminder time", settings.reminderTime) { time -> app.set { it.copy(reminderMinute = time.hour * 60 + time.minute) } }
    }
    Section("Money") {
        PickRow("Currency sign", CURRENCIES, settings.currency, { it.trim() }) { sign -> app.set { it.with(CURRENCY, sign) } }
    }
}
