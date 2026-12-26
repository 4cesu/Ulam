package io.github.x4cesu.ulam.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.x4cesu.ulam.currency
import io.github.x4cesu.ulam.data.*
import io.github.x4cesu.ulam.domain.*
import io.github.x4cesu.ulam.kit.*
import io.github.x4cesu.ulam.kitchen
import io.github.x4cesu.ulam.people
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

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

/** What is typed in a form. Saved as text, so it survives rotation and a closed app. */
@Composable
fun <T> rememberDraft(serializer: KSerializer<T>, start: T): MutableState<T> {
    val saver = Saver<MutableState<T>, String>({ Json.encodeToString(serializer, it.value) }, { mutableStateOf(Json.decodeFromString(serializer, it)) })
    return rememberSaveable(saver = saver) { mutableStateOf(start) }
}

@Composable
fun money(centavos: Long): String = moneyText(centavos, LocalSettings.current.currency)

/** Estimates are rounded, because centavos would look exact. */
@Composable
fun about(centavos: Long): String = money((centavos + 50) / 100 * 100)

fun people(count: Int) = if (count == 1) "1 person" else "$count people"

@Composable
fun rememberKitchen(data: KitchenData): Kitchen {
    val settings = LocalSettings.current
    return remember(data, settings.currency) { data.kitchen(settings) }
}

@Composable
fun servingsOf(dish: Dish): Int = dish.chosenServings ?: LocalSettings.current.people

@Composable
fun NumberInput(label: String, value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) = OutlinedTextField(
    value, { onChange(it.take(12)) }, modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(12.dp),
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
)

@Composable
fun MoneyInput(label: String, value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) = NumberInput("$label, ${LocalSettings.current.currency.trim()}", value, modifier, onChange)

@Composable
fun AmountInput(label: String, quantity: String, unit: Measure, onQuantity: (String) -> Unit, onUnit: (Measure) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        NumberInput(label, quantity, Modifier.weight(1f), onQuantity)
        QuietButton(unit.many, Modifier.padding(top = 6.dp)) { picking = true }
    }
    if (picking) PickDialog("Unit", Measure.entries, unit, { it.many }, { picking = false }, onUnit)
}

/** Minus and plus around the number of people. */
@Composable
fun ServingsRow(count: Int, onChange: (Int) -> Unit) = ItemRow("For ${people(count)}") {
    RoundIcon(AppIcons.Minus, "Fewer people", count > 1) { onChange(count - 1) }
    RoundIcon(AppIcons.Plus, "More people", count < MAX_SERVINGS) { onChange(count + 1) }
}

/** Every ingredient at hand fills one piece of the rim. A thin piece means that the amount is not known. */
@Composable
fun Plate(now: DishNow, size: Dp = 72.dp) {
    val ready = colors.main
    val empty = colors.line
    // What is there comes first, so the rim fills up from the top.
    val states = remember(now) { now.pieces.map { it.state }.sortedBy { if (it == Stand.ENOUGH) 0 else if (it == Stand.SOME) 1 else 2 } }
    val spoken = "${now.atHand} of ${now.pieces.size} ingredients at home"
    Box(Modifier.size(size).clearAndSetSemantics { contentDescription = spoken }, Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val width = this.size.width / 10
            val area = Size(this.size.width - width, this.size.height - width)
            val turn = 360f / states.size.coerceAtLeast(1)
            val gap = if (states.size > 1) 7f else 0f
            states.forEachIndexed { index, state ->
                val there = state == Stand.ENOUGH || state == Stand.SOME
                drawArc(if (there) ready else empty, -90 + index * turn + gap / 2, turn - gap, false, Offset(width / 2, width / 2), area, style = Stroke(if (state == Stand.SOME) width * .45f else width))
            }
        }
        Text("${now.atHand}/${now.pieces.size}", style = type.titleMedium, maxLines = 1)
    }
}

/** "45 min, about ₱190 for 4" or what is missing. */
@Composable
fun detailOf(now: DishNow): String {
    val names = now.missing.take(2).joinToString(", ") { if (it.state == Stand.SHORT) "more ${nameOf(it)}" else nameOf(it) }
    val needs = if (now.missing.isEmpty()) "${now.dish.minutes} min" else "Needs $names" + if (now.missing.size > 2) " and ${now.missing.size - 2} more" else ""
    return "$needs. ${costText(now)} for ${now.servings}"
}

@Composable
fun costText(now: DishNow): String = if (now.cost == 0L && now.unpriced.isNotEmpty()) "Cost unknown" else (if (now.unpriced.isEmpty()) "About " else "More than ") + about(now.cost)

fun nameOf(line: LineNow): String = foodAt(line.key)?.name ?: line.ingredient.name

@Composable
fun DishRow(now: DishNow, selected: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Plate(now)
        Column(Modifier.weight(1f)) {
            Text(now.dish.name + if (now.dish.favourite) " ♥\uFE0E" else "", color = if (selected) colors.main else colors.ink, style = type.titleMedium)
            Hint(detailOf(now))
            if (now.past.isNotEmpty()) Hint("${now.past.joinToString(", ", transform = ::nameOf)}: past its date", color = colors.bad)
            else if (now.soon.isNotEmpty()) Hint("Uses ${now.soon.joinToString(", ", transform = ::nameOf)} before it spoils", color = colors.bad)
            else if (now.missing.isEmpty() && now.unsure.isNotEmpty()) Hint("Check if there is enough ${now.unsure.take(2).joinToString(", ", transform = ::nameOf)}")
        }
    }
    Line()
}

/** Both ways to the grocery app. It always asks the user first. */
class Palengke(val copyPantry: () -> Unit, val send: (List<Buy>) -> Unit)

@Composable
fun rememberPalengke(): Palengke {
    val app = LocalApp.current
    val store = app.container.kitchen
    val pantry = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val items = readPantry(result.data?.getStringExtra(LINK_ITEMS))
        if (items == null) app.say("Palengke sent nothing that Ulam can use.") else app.act { store.importPantry(items.first, items.second) }
    }
    val list = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { if (it.resultCode == Activity.RESULT_OK) app.say("Added to your list in Palengke") }
    fun ask(launch: () -> Unit) = try {
        launch()
    } catch (_: ActivityNotFoundException) {
        app.say("Palengke is not installed, or it is too old. You can get it at github.com/4cesu/Palengke")
    } catch (_: SecurityException) {
        app.say("Android did not allow opening Palengke.")
    }
    return Palengke(
        copyPantry = { ask { pantry.launch(Intent(SHARE_PANTRY).setPackage(PALENGKE)) } },
        send = { items -> ask { list.launch(Intent(ADD_ITEMS).setPackage(PALENGKE).putExtra(LINK_ITEMS, writeWanted(items))) } },
    )
}

/** Read from storage only while it is on screen. */
@Composable
fun rememberPicture(name: String, maxSide: Int): State<ImageBitmap?> {
    val pictures = LocalApp.current.container.pictures
    return produceState<ImageBitmap?>(null, name, maxSide) { value = if (name.isEmpty()) null else pictures.load(name, maxSide)?.asImageBitmap() }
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
