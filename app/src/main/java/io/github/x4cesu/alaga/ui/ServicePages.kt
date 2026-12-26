package io.github.x4cesu.alaga.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import io.github.x4cesu.alaga.currency
import io.github.x4cesu.alaga.data.CareData
import io.github.x4cesu.alaga.data.DATES
import io.github.x4cesu.alaga.data.ServiceRow
import io.github.x4cesu.alaga.data.TaskRow
import io.github.x4cesu.alaga.data.ThingRow
import io.github.x4cesu.alaga.domain.Done
import io.github.x4cesu.alaga.domain.Level
import io.github.x4cesu.alaga.domain.distanceText
import io.github.x4cesu.alaga.domain.parseMoney
import io.github.x4cesu.alaga.domain.parseOdometer
import io.github.x4cesu.alaga.domain.plainMoney
import io.github.x4cesu.alaga.domain.readingDoubt
import io.github.x4cesu.alaga.kit.*
import java.time.LocalDate
import kotlinx.serialization.Serializable

@Serializable
private data class ServiceDraft(val name: String = "", val date: String, val odometer: String = "", val cost: String = "", val shop: String = "", val note: String = "", val photo: String = "")

/** Marks a task as done. */
@Composable
fun DonePage(data: CareData, taskId: Long) {
    val task = data.task(taskId)
    val thing = task?.let { data.thing(it.thingId) }
    if (task == null || thing == null) Gone("This task was deleted.") else ServiceForm(data, thing, task, null)
}

/** Something that was fixed, without a task. */
@Composable
fun RepairPage(data: CareData, thingId: Long) {
    val thing = data.thing(thingId)
    if (thing == null) Gone("This was deleted.") else ServiceForm(data, thing, null, null)
}

/** Changes something that was done before. */
@Composable
fun ServicePage(data: CareData, id: Long) {
    val service = data.service(id)
    val thing = service?.let { data.thing(it.thingId) }
    if (service == null || thing == null) Gone("This was deleted.") else ServiceForm(data, thing, service.taskId?.let(data::task), service)
}

@Composable
private fun Gone(text: String) = SubPage("", LocalApp.current::back) { EmptyText(text) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ServiceForm(data: CareData, thing: ThingRow, task: TaskRow?, old: ServiceRow?) {
    val app = LocalApp.current
    val today = rememberToday()
    val start = remember {
        old?.let { ServiceDraft(it.name, it.date, it.odometer?.toString().orEmpty(), if (it.cost > 0) plainMoney(it.cost) else "", it.shop, it.note, it.photo) }
            ?: ServiceDraft(task?.name.orEmpty(), today.toString())
    }
    var draft by rememberDraft(ServiceDraft.serializer(), start)
    var tried by rememberSaveable { mutableStateOf(false) }
    var doubt by remember { mutableStateOf<Done?>(null) }
    val date = LocalDate.parse(draft.date)
    val odometer = if (thing.kind.moves) parseOdometer(draft.odometer) else old?.odometer
    fun save() {
        val row = (old ?: ServiceRow(thingId = thing.id, taskId = task?.id, name = "", date = ""))
            .copy(name = draft.name, date = draft.date, odometer = odometer, cost = parseMoney(draft.cost) ?: 0, shop = draft.shop, note = draft.note, photo = draft.photo)
        app.edit(app::back) { app.container.care.saveService(row) }
    }
    FormPage(draft.name.takeIf { task != null } ?: if (old == null) "Record a repair" else "Change it", changed = draft != start) {
        Hint(thing.name)
        if (task != null && old == null) TaskState(data, task, today)
        Column(Modifier.padding(top = 10.dp), Arrangement.spacedBy(12.dp)) {
            if (task == null) TextInput("What was done?", draft.name) { draft = draft.copy(name = it) }
            DateRow("Done on", date, DATES.start..today, today) { draft = draft.copy(date = it.toString()) }
            if (thing.kind.moves) {
                val last = data.odometers(thing.id).lastOrNull()?.odometer
                NumberInput("Odometer, km" + if (task != null && task.distance > 0) "" else " (optional)", draft.odometer) { draft = draft.copy(odometer = it) }
                if (last != null && old == null) Hint("The last number was ${distanceText(last)}.")
            }
            NumberInput("Cost, ${LocalSettings.current.currency.trim()} (optional)", draft.cost) { draft = draft.copy(cost = it) }
            TextInput("Shop or person (optional)", draft.shop) { draft = draft.copy(shop = it) }
            val known = remember(data) { data.services.asReversed().map { it.shop }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(5) }
            val shops = known.filter { !it.equals(draft.shop.trim(), ignoreCase = true) }.take(4)
            if (shops.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { shops.forEach { Chip(it, false) { draft = draft.copy(shop = it) } } }
        }
        NoteInput(draft.note) { draft = draft.copy(note = it) }
        Section("Receipt") {
            PhotoInput(draft.photo, "Receipt") { draft = draft.copy(photo = it) }
            if (old != null && old.photo.isNotEmpty() && draft.photo == old.photo) QuietButton("Open receipt", Modifier.padding(top = 10.dp)) { app.open("receipt", old.id) }
        }
        val needsOdometer = task != null && task.distance > 0 && old == null
        val problem = when {
            draft.name.isBlank() -> "Type what was done."
            thing.kind.moves && odometer == null && (needsOdometer || draft.odometer.isNotBlank()) -> "Enter the odometer as a whole number, such as 48680."
            else -> moneyProblem(draft.cost)
        }
        Problem(problem.takeIf { tried })
        MainButton(if (old != null) "Save" else if (task != null) "Mark as done" else "Save repair", Modifier.fillMaxWidth().padding(top = 12.dp)) {
            tried = true
            if (problem != null) return@MainButton
            val others = data.odometers(thing.id).filter { old == null || it != Done(LocalDate.parse(old.date), old.odometer) }
            doubt = odometer?.takeIf { thing.kind.moves }?.let { readingDoubt(it, date, others) }
            if (doubt == null) save()
        }
        if (old != null) QuietButton("Delete", Modifier.padding(top = 24.dp), danger = true) { app.edit(app::back) { app.container.care.deleteService(old.id) } }
    }
    doubt?.let { DoubtDialog(it, { doubt = null }, ::save) }
}

/** An odometer normally only goes up. A replaced one starts again, so it is asked and not refused. */
@Composable
private fun DoubtDialog(other: Done, onDismiss: () -> Unit, onSave: () -> Unit) = ConfirmDialog(
    "Is the odometer right?", "On ${longDate(other.date)} it was ${distanceText(other.odometer ?: 0)}, which does not fit. Save it anyway if the odometer was replaced.",
    "Save anyway", onDismiss = onDismiss, onConfirm = onSave,
)

@Composable
private fun TaskState(data: CareData, task: TaskRow, today: LocalDate) {
    val app = LocalApp.current
    val status = remember(data, today) { data.statusOf(task, today) }
    val due = listOfNotNull(status.due.date?.let(::longDate), status.due.odometer?.let(::distanceText)).joinToString(" or ")
    Text("Due: $due", Modifier.padding(top = 8.dp), if (status.level == Level.LATE) colors.bad else colors.ink, style = type.titleMedium)
    if (status.expected != null && status.due.date != status.day && status.level != Level.LATE) Hint("At your usual distance, around ${longDate(status.expected)}.")
    QuietButton("Change this task", Modifier.padding(top = 10.dp)) { app.open("task", task.id) }
}

@Composable
fun ReadingPage(data: CareData, thingId: Long) {
    val app = LocalApp.current
    val today = rememberToday()
    val thing = data.thing(thingId)
    var text by rememberText()
    var day by rememberText(today.toString())
    var tried by rememberSaveable { mutableStateOf(false) }
    var doubt by remember { mutableStateOf<Done?>(null) }
    val odometer = parseOdometer(text)
    fun save() = app.edit(app::back) { app.container.care.saveReading(thingId, LocalDate.parse(day), odometer ?: 0) }
    FormPage("Odometer", changed = text.isNotEmpty()) {
        if (thing == null) {
            EmptyText("This was deleted.")
            return@FormPage
        }
        val last = data.odometers(thingId).lastOrNull()
        Hint(thing.name + (last?.let { ", ${distanceText(it.odometer ?: 0)} on ${longDate(it.date)}" } ?: ""), Modifier.padding(bottom = 12.dp))
        NumberInput("What does it show, km?", text) { text = it }
        DateRow("Read on", LocalDate.parse(day), DATES.start..today, today) { day = it.toString() }
        Problem("Enter a whole number, such as 48680.".takeIf { tried && odometer == null })
        MainButton("Save", Modifier.fillMaxWidth().padding(top = 12.dp)) {
            tried = true
            if (odometer == null) return@MainButton
            // A second look on the same day replaces the first.
            doubt = readingDoubt(odometer, LocalDate.parse(day), data.odometers(thingId).filter { it.date.toString() != day })
            if (doubt == null) save()
        }
    }
    doubt?.let { DoubtDialog(it, { doubt = null }, { save() }) }
}

@Composable
fun ReceiptPage(data: CareData, id: Long) {
    val app = LocalApp.current
    val service = data.service(id)
    if (service == null || service.photo.isEmpty()) {
        Gone("This receipt was deleted.")
        return
    }
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        ScreenTitle(service.name, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), onBack = app::back)
        ZoomPicture(service.photo, "Receipt for ${service.name}", Modifier.weight(1f))
        Hint("Pinch or tap twice to zoom.", Modifier.align(Alignment.CenterHorizontally).padding(14.dp))
    }
}

@Composable
private fun ZoomPicture(file: String, label: String, modifier: Modifier) {
    val picture by rememberPicture(file, 2400)
    var scale by remember { mutableFloatStateOf(1f) }
    var shift by remember { mutableStateOf(Offset.Zero) }
    fun zoom(to: Float) {
        scale = to.coerceIn(1f, 6f)
        if (scale == 1f) shift = Offset.Zero
    }
    val gestures = rememberTransformableState { change, pan, _ ->
        zoom(scale * change)
        if (scale > 1f) shift += pan
    }
    Box(
        modifier.fillMaxWidth().clipToBounds().transformable(gestures).pointerInput(Unit) { detectTapGestures(onDoubleTap = { zoom(if (scale > 1f) 1f else 2.5f) }) },
        Alignment.Center,
    ) {
        picture?.let {
            Image(
                it, label,
                Modifier.fillMaxSize().graphicsLayer {
                    val x = size.width * (scale - 1) / 2
                    val y = size.height * (scale - 1) / 2
                    scaleX = scale
                    scaleY = scale
                    translationX = shift.x.coerceIn(-x, x)
                    translationY = shift.y.coerceIn(-y, y)
                },
                contentScale = ContentScale.Fit,
            )
        }
    }
}
