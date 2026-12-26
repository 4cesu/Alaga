package io.github.x4cesu.alaga.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.x4cesu.alaga.data.CareData
import io.github.x4cesu.alaga.data.csvOf
import io.github.x4cesu.alaga.kit.*

private const val ALL_YEARS = 0
private const val FIRST_ROWS = 30
private const val MAX_SHARES = 7

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CostsScreen(data: CareData) {
    val app = LocalApp.current
    val today = rememberToday()
    val years = remember(data) { data.services.map { it.date.take(4).toInt() }.distinct().sortedDescending() }
    var chosen by rememberSaveable { mutableIntStateOf(today.year) }
    val year = if (chosen == ALL_YEARS || chosen in years) chosen else years.firstOrNull() ?: ALL_YEARS
    val shown = remember(data, year) { data.services.filter { year == ALL_YEARS || it.date.startsWith("$year") }.asReversed() }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { target ->
        if (target != null) app.change({ app.say("Costs exported") }) { app.container.backups.writeTo(target) { it.write(csvOf(app.container.care.read()).encodeToByteArray()) } }
    }
    TabPage("Costs") {
        if (data.services.isEmpty()) {
            EmptyText("When you mark a task as done, its cost shows up here.")
            return@TabPage
        }
        FlowRow(Modifier.padding(top = 8.dp, bottom = 16.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
            years.take(6).forEach { Chip("$it", year == it) { chosen = it } }
            Chip("All", year == ALL_YEARS) { chosen = ALL_YEARS }
        }
        Hint(if (year == ALL_YEARS) "Spent in all years" else "Spent in $year")
        BigAmount(money(shown.sumOf { it.cost }))
        TwoColumns({
            Shares("By thing", shown.groupBy { it.thingId }.map { (id, rows) -> data.thing(id)?.name.orEmpty() to rows.sumOf { it.cost } })
            Shares("By kind of care", shown.groupBy { it.name.lowercase() }.map { (_, rows) -> rows.first().name to rows.sumOf { it.cost } })
        }, {
            Section("What was done") {
                key(year) { ServiceLines(shown, FIRST_ROWS) { data.thing(it.thingId)?.name } }
                QuietButton("Export everything as CSV", Modifier.padding(top = 14.dp)) { csv.launch(app.container.backups.fileName("csv")) }
            }
        })
    }
}

@Composable
private fun Shares(title: String, amounts: List<Pair<String, Long>>) {
    val sorted = amounts.filter { it.second > 0 }.sortedByDescending { it.second }
    val rest = sorted.drop(MAX_SHARES)
    // One left over is shown by its own name.
    val shown = if (rest.size < 2) sorted else sorted.take(MAX_SHARES) + ("${rest.size} others" to rest.sumOf { it.second })
    val most = shown.maxOfOrNull { it.second } ?: return
    Section(title) {
        shown.forEach { (name, amount) ->
            Column(Modifier.padding(vertical = 8.dp).semantics(mergeDescendants = true) {}) {
                Row(Modifier.padding(bottom = 6.dp), Arrangement.spacedBy(12.dp)) {
                    Text(name, Modifier.weight(1f))
                    Text(money(amount), style = type.titleMedium)
                }
                Meter(amount.toFloat() / most, colors.main)
            }
        }
    }
}
