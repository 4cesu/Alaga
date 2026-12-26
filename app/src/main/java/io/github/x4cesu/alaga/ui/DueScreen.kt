package io.github.x4cesu.alaga.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.x4cesu.alaga.Brand
import io.github.x4cesu.alaga.data.CareData
import io.github.x4cesu.alaga.data.ThingNow
import io.github.x4cesu.alaga.domain.Level
import io.github.x4cesu.alaga.domain.distanceText
import io.github.x4cesu.alaga.kit.*

@Composable
fun DueScreen(data: CareData) {
    val today = rememberToday()
    val things = remember(data, today) { data.thingsNow(today) }
    val levels = things.flatMap { it.tasks }.map { it.status.level }
    TabPage("Due next") {
        if (levels.isNotEmpty()) {
            val late = levels.count { it == Level.LATE }
            val soon = levels.count { it == Level.SOON }
            Hint(listOfNotNull("$late due now".takeIf { late > 0 }, "$soon due soon".takeIf { soon > 0 }).joinToString(", ").ifEmpty { "Nothing needs care right now." })
            NotificationHint("Reminders are blocked, so ${Brand.NAME} cannot tell you when care is due.")
        }
        BackupHint(data.services.isNotEmpty())
        when {
            data.active.isEmpty() -> EmptyText("Add your car, aircon or anything else that needs regular care. ${Brand.NAME} suggests the tasks.")
            things.isEmpty() -> {
                EmptyText("Nothing to look after yet. Choose what care your things need.")
                val app = LocalApp.current
                data.active.forEach { thing -> LinkRow(thing.name, "Add a task", iconOf(thing.kind)) { app.open("add-task", thing.id) }; Line() }
            }
        }
        // The most urgent things stay at the top of both columns.
        val left = if (LocalWide.current) things.filterIndexed { index, _ -> index % 2 == 0 } else things
        TwoColumns({ left.forEach { Wear(data, it) } }, { (things - left.toSet()).forEach { Wear(data, it) } })
    }
}

@Composable
private fun Wear(data: CareData, now: ThingNow) {
    val app = LocalApp.current
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Open ${now.thing.name}") { app.open("thing", now.thing.id) }.heightIn(min = 48.dp).padding(top = 10.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Text(now.thing.name, Modifier.weight(1f), style = type.titleLarge)
        Hint(data.odometers(now.thing.id).lastOrNull()?.odometer?.let(::distanceText) ?: now.thing.model)
    }
    now.tasks.forEach { task -> WearBar(task) { app.open("done", task.task.id) } }
    Spacer(Modifier.height(16.dp))
    Line()
}
