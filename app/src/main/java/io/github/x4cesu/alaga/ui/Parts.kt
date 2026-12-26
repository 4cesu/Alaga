package io.github.x4cesu.alaga.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.x4cesu.alaga.Brand
import io.github.x4cesu.alaga.currency
import io.github.x4cesu.alaga.data.TaskNow
import io.github.x4cesu.alaga.data.ThingRow
import io.github.x4cesu.alaga.domain.Kind
import io.github.x4cesu.alaga.domain.Level
import io.github.x4cesu.alaga.domain.moneyText
import io.github.x4cesu.alaga.domain.parseMoney
import io.github.x4cesu.alaga.kit.*
import java.time.LocalDate
import kotlinx.coroutines.delay

/** Changes at midnight while the app stays open. */
@Composable
fun rememberToday(): LocalDate {
    val time = LocalApp.current.container.time
    val today by produceState(time.today()) {
        while (true) {
            value = time.today()
            delay(30_000)
        }
    }
    return today
}

/** A change that can be undone, and that may move the next reminder. */
fun AppModel.edit(onDone: () -> Unit = {}, block: suspend () -> Undo) = act(onDone) {
    val undo = block()
    container.refresh()
    Undo(undo.message) {
        undo.run()
        container.refresh()
    }
}

@Composable
fun money(centavos: Long): String = moneyText(centavos, LocalSettings.current.currency)

@Composable
fun NumberInput(label: String, value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) = OutlinedTextField(
    value, { onChange(it.take(12)) }, modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(12.dp),
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
)

@Composable
fun NoteInput(value: String, onChange: (String) -> Unit) = OutlinedTextField(
    value, { onChange(it.take(MAX_NOTE)) }, Modifier.fillMaxWidth().padding(top = 12.dp), label = { Text("Note (optional)") }, minLines = 2, shape = RoundedCornerShape(12.dp),
)

/** An empty cost is fine. */
fun moneyProblem(text: String): String? = if (text.isNotBlank() && parseMoney(text) == null) "Enter a cost such as 850 or 850.50." else null

fun iconOf(kind: Kind) = when (kind) {
    Kind.CAR -> AppIcons.Car
    Kind.MOTORCYCLE -> AppIcons.Motorcycle
    Kind.BICYCLE -> AppIcons.Bicycle
    Kind.HOME -> AppIcons.Home
    Kind.APPLIANCE -> AppIcons.Plug
    Kind.OTHER -> AppIcons.Box
}

private val DARK_WEAR = Color(0xFF6B5312)

/** Fills as care gets closer. A full bar changes its color and says how late it is. */
@Composable
fun WearBar(now: TaskNow, onClick: () -> Unit) {
    val status = now.status
    val late = status.level == Level.LATE
    val fill = if (late) colors.bad else if (colors == Brand.dark) DARK_WEAR else colors.highlight
    val ink = if (late) colors.background else colors.ink
    val spoken = "${now.task.name}, ${status.text}${if (late || status.text in setOf("Today", "Tomorrow")) "" else " left"}"
    Row(
        Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(colors.bar)
            .drawBehind { drawRect(fill, size = Size(size.width * status.fraction, size.height)) }
            .clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp)
            .clearAndSetSemantics { contentDescription = spoken; role = Role.Button; onClick { onClick(); true } },
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Text(now.task.name, Modifier.weight(1f), ink, style = type.titleMedium)
        Text(status.text, color = ink, style = type.titleMedium)
    }
}

/** Read from storage only while it is on screen. */
@Composable
fun rememberPicture(name: String, maxSide: Int): State<ImageBitmap?> {
    val pictures = LocalApp.current.container.pictures
    return produceState<ImageBitmap?>(null, name, maxSide) { value = if (name.isEmpty()) null else pictures.load(name, maxSide)?.asImageBitmap() }
}

/** The photo of a thing, or the sign of its kind. */
@Composable
fun ThingPicture(thing: ThingRow, size: Dp = 52.dp) {
    val picture by rememberPicture(thing.photo, 200)
    Box(Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(colors.bar), Alignment.Center) {
        val shown = picture
        if (shown == null) Icon(iconOf(thing.kind), null, tint = colors.ink) else Image(shown, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/** Takes or picks one picture. [onChange] gets the name of the file, or an empty text. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PhotoInput(photo: String, label: String, onChange: (String) -> Unit) {
    val app = LocalApp.current
    val pictures = app.container.pictures
    var waiting by rememberSaveable { mutableStateOf<String?>(null) }
    val change by rememberUpdatedState(onChange)
    fun add(uri: Uri) = app.change { val file = pictures.addPhoto(uri); change(file) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val uri = waiting
        waiting = null
        if (taken && uri != null) add(Uri.parse(uri)) else pictures.deletePhotos()
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) add(uri) }
    val picture by rememberPicture(photo, 900)
    picture?.let { Image(it, label, Modifier.padding(bottom = 10.dp).heightIn(max = 220.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Fit) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        QuietButton("Take photo") {
            val uri = pictures.newPhoto()
            waiting = uri.toString()
            try {
                camera.launch(uri)
            } catch (_: ActivityNotFoundException) {
                app.say("This device has no camera app.")
            }
        }
        QuietButton("Choose photo") { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        if (photo.isNotEmpty()) QuietButton("Remove photo") { onChange("") }
    }
}
