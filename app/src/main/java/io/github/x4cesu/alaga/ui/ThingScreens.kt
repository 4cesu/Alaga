package io.github.x4cesu.alaga.ui

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.x4cesu.alaga.currency
import io.github.x4cesu.alaga.data.CareData
import io.github.x4cesu.alaga.data.DATES
import io.github.x4cesu.alaga.data.ServiceRow
import io.github.x4cesu.alaga.data.ThingRow
import io.github.x4cesu.alaga.domain.Kind
import io.github.x4cesu.alaga.domain.distanceText
import io.github.x4cesu.alaga.domain.parseOdometer
import io.github.x4cesu.alaga.kit.*
import java.time.LocalDate
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What is typed in a form. Saved as text, so it survives rotation and a closed app. */
@Composable
fun <T> rememberDraft(serializer: KSerializer<T>, start: T): MutableState<T> {
    val saver = Saver<MutableState<T>, String>({ Json.encodeToString(serializer, it.value) }, { mutableStateOf(Json.decodeFromString(serializer, it)) })
    return rememberSaveable(saver = saver) { mutableStateOf(start) }
}

@Composable
fun ThingsScreen(data: CareData) {
    val app = LocalApp.current
    val wide = LocalWide.current
    val today = rememberToday()
    var picked by rememberSaveable { mutableLongStateOf(0) }
    val shown = data.thing(picked)?.takeIf { !it.archived } ?: data.active.firstOrNull()
    TabPage("Things") {
        if (data.things.isEmpty()) EmptyText("Nothing here yet. Add your home, car, motorcycle or an appliance.")
        TwoColumns({
            data.active.forEach { thing ->
                val next = remember(data, today) { data.tasksNow(thing.id, today).firstOrNull() }
                val detail = next?.let { "${it.task.name}: ${it.status.text}" } ?: "No tasks yet"
                ItemRow(thing.name, detail, titleColor = if (wide && thing == shown) colors.main else colors.ink, onClick = { if (wide) picked = thing.id else app.open("thing", thing.id) }) {
                    ThingPicture(thing)
                    if (!wide) Icon(AppIcons.Next, null, tint = colors.soft)
                }
                Line()
            }
            if (data.archived.isNotEmpty()) {
                Section("Archived") {
                    data.archived.forEach { thing ->
                        ItemRow(thing.name, "Its history is kept", onClick = { app.open("thing", thing.id) }) {
                            QuietButton("Bring back") { app.edit { app.container.care.archive(thing.id, away = false) } }
                        }
                        Line()
                    }
                }
            }
        }, { if (wide && shown != null) key(shown.id) { ThingDetails(data, shown) } })
    }
}

@Composable
fun ThingPage(data: CareData, id: Long) {
    val app = LocalApp.current
    SubPage("", app::back) {
        val thing = data.thing(id)
        if (thing == null) EmptyText("This was deleted.") else ThingDetails(data, thing)
    }
}

private const val SHORT_HISTORY = 8

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThingDetails(data: CareData, thing: ThingRow) {
    val app = LocalApp.current
    val today = rememberToday()
    val tasks = remember(data, thing.id, today) { data.tasksNow(thing.id, today) }
    val services = remember(data, thing.id) { data.servicesOf(thing.id) }
    val picture by rememberPicture(thing.photo, 900)
    picture?.let { Image(it, "Photo of ${thing.name}", Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop) }
    Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(thing.name, style = type.headlineMedium)
            Hint(listOf(thing.kind.label, thing.model).filter { it.isNotEmpty() }.joinToString(", "))
        }
        RoundIcon(AppIcons.Edit, "Change ${thing.name}") { app.open("edit", thing.id) }
    }
    if (thing.kind.moves) {
        val last = data.odometers(thing.id).lastOrNull()
        ItemRow("Odometer", last?.let { "${distanceText(it.odometer ?: 0)} on ${longDate(it.date)}" } ?: "Not read yet") { QuietButton("Update") { app.open("reading", thing.id) } }
    }
    if (!thing.archived) {
        if (tasks.isEmpty()) EmptyText("What care does it need? Pick from the examples or write your own.")
        tasks.forEach { WearBar(it) { app.open("done", it.task.id) } }
        FlowRow(Modifier.padding(top = 14.dp), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(10.dp)) {
            if (tasks.isEmpty()) MainButton("Add a task") { app.open("add-task", thing.id) } else QuietButton("Add a task") { app.open("add-task", thing.id) }
            QuietButton("Record a repair") { app.open("repair", thing.id) }
        }
    }
    thing.bought?.let { Spacer(Modifier.height(14.dp)); FactRow("Bought", longDate(LocalDate.parse(it))) }
    if (thing.note.isNotEmpty()) FactRow("Note", thing.note)
    History(data, thing, services, today)
}

@Composable
private fun History(data: CareData, thing: ThingRow, services: List<ServiceRow>, today: LocalDate) {
    if (services.isEmpty()) return
    val app = LocalApp.current
    val context = LocalContext.current
    val currency = LocalSettings.current.currency
    Section("History") {
        FactRow("Spent so far", money(services.sumOf { it.cost }))
        ServiceLines(services, SHORT_HISTORY) { null }
        QuietButton("Share history as PDF", Modifier.padding(top = 14.dp)) {
            app.change {
                val uri = app.container.reports.historyToShare(data, thing, today, currency)
                val send = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(Intent.createChooser(send, "Share"))
            }
        }
    }
}

private const val MORE_ROWS = 50

/** Shows a few first, because a page with thousands of rows would be slow. */
@Composable
fun ServiceLines(services: List<ServiceRow>, first: Int, nameOf: (ServiceRow) -> String?) {
    var count by rememberSaveable { mutableIntStateOf(first) }
    services.take(count).forEach { ServiceLine(it, nameOf(it)) }
    if (services.size > count) QuietButton("Show more, ${services.size - count} left", Modifier.padding(top = 10.dp)) { count += MORE_ROWS }
}

/** [thing] is named where several things are listed together. */
@Composable
private fun ServiceLine(service: ServiceRow, thing: String?) {
    val app = LocalApp.current
    val detail = listOfNotNull(thing, longDate(LocalDate.parse(service.date)), service.odometer?.let(::distanceText), service.shop.ifEmpty { null }, "receipt".takeIf { service.photo.isNotEmpty() })
    Line()
    ItemRow(service.name, detail.joinToString(", "), onClick = { app.open("service", service.id) }) { if (service.cost > 0) Text(money(service.cost), style = type.titleMedium) }
}

@Serializable
private data class ThingDraft(
    val kind: Kind = Kind.CAR, val name: String = "", val model: String = "", val note: String = "", val photo: String = "", val bought: String? = null, val odometer: String = "",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditThingPage(data: CareData, id: Long) {
    val app = LocalApp.current
    val old = data.thing(id)
    val start = remember { old?.let { ThingDraft(it.kind, it.name, it.model, it.note, it.photo, it.bought) } ?: ThingDraft() }
    var draft by rememberDraft(ThingDraft.serializer(), start)
    var tried by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    FormPage(if (id == 0L) "Add a thing" else "Change it", changed = draft != start) {
        if (id != 0L && old == null) {
            EmptyText("This was deleted.")
            return@FormPage
        }
        FlowRow(Modifier.padding(vertical = 10.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
            Kind.entries.forEach { kind -> Chip(kind.label, draft.kind == kind, icon = iconOf(kind)) { draft = draft.copy(kind = kind) } }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextInput("Name, such as Family car", draft.name) { draft = draft.copy(name = it) }
            TextInput("Brand and model (optional)", draft.model) { draft = draft.copy(model = it) }
            if (id == 0L && draft.kind.moves) NumberInput("Odometer now, km (optional)", draft.odometer) { draft = draft.copy(odometer = it) }
        }
        DateRow("Bought (optional)", draft.bought?.let(LocalDate::parse), DATES.start..app.container.time.today(), app.container.time.today()) { draft = draft.copy(bought = it.toString()) }
        if (draft.bought != null) QuietButton("Remove date") { draft = draft.copy(bought = null) }
        Section("Photo") { PhotoInput(draft.photo, "Photo") { draft = draft.copy(photo = it) } }
        NoteInput(draft.note) { draft = draft.copy(note = it) }
        val asked = id == 0L && draft.kind.moves && draft.odometer.isNotBlank()
        val problem = when {
            draft.name.isBlank() -> "Give it a name."
            asked && parseOdometer(draft.odometer) == null -> "Enter the odometer as a whole number, such as 48680."
            else -> null
        }
        Problem(problem.takeIf { tried })
        MainButton("Save", Modifier.fillMaxWidth().padding(top = 12.dp)) {
            tried = true
            if (problem != null) return@MainButton
            val row = (old ?: ThingRow(kind = draft.kind, name = "")).copy(kind = draft.kind, name = draft.name, model = draft.model, note = draft.note, photo = draft.photo, bought = draft.bought)
            var saved = id
            app.edit({ app.back(); if (id == 0L) app.open("thing", saved) }) {
                val (new, undo) = app.container.care.saveThing(row, if (asked) parseOdometer(draft.odometer) else null)
                saved = new
                undo
            }
        }
        if (old != null) {
            Row(Modifier.padding(top = 24.dp), Arrangement.spacedBy(10.dp)) {
                if (!old.archived) QuietButton("Archive") { app.edit(app::home) { app.container.care.archive(id, away = true) } }
                QuietButton("Delete", danger = true) { deleting = true }
            }
        }
    }
    if (deleting && old != null) {
        ConfirmDialog("Delete ${old.name}?", "Its tasks, history, costs and pictures are deleted too. Archive keeps them.", "Delete", true, { deleting = false }) {
            app.edit(app::home) { app.container.care.deleteThing(id) }
        }
    }
}
