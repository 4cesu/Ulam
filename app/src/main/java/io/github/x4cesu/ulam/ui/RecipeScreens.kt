package io.github.x4cesu.ulam.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.x4cesu.ulam.data.*
import io.github.x4cesu.ulam.domain.*
import io.github.x4cesu.ulam.kit.*
import io.github.x4cesu.ulam.people
import kotlinx.serialization.Serializable

private enum class Which(val label: String) { ALL("All"), FAVOURITES("Favorites"), OWN("Yours"), HIDDEN("Hidden") }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecipesScreen(data: KitchenData) {
    val app = LocalApp.current
    val wide = LocalWide.current
    val kitchen = rememberKitchen(data)
    val today = rememberToday()
    var text by rememberText()
    var which by rememberSaveable { mutableStateOf(Which.ALL) }
    var picked by rememberSaveable { mutableLongStateOf(0) }
    val typedKey = keyOf(text)
    val shown = data.dishes.filter { dish ->
        val fits = when (which) {
            Which.ALL -> !dish.hidden
            Which.FAVOURITES -> dish.favourite
            Which.OWN -> dish.isOwn
            Which.HIDDEN -> dish.hidden
        }
        fits && (text.isBlank() || dish.name.contains(text.trim(), true) || dish.ingredients.any { it.key == typedKey || it.name.contains(text.trim(), true) })
    }
    val chosen = data.dish(picked) ?: shown.firstOrNull()
    TabPage("Recipes", action = { RoundIcon(AppIcons.Sparkle, "Ask AI for a recipe") { app.open("ai") } }) {
        TwoColumns({
            TextInput("Search a dish or ingredient", text) { text = it }
            FlowRow(Modifier.padding(vertical = 10.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { Which.entries.forEach { Chip(it.label, which == it) { which = it } } }
            if (shown.isEmpty()) {
                EmptyText(
                    when {
                        text.isNotBlank() -> "Nothing found."
                        which == Which.OWN -> "Add your own recipe, or copy one and change it."
                        which == Which.FAVOURITES -> "Tap the heart on a recipe to find it here."
                        else -> "No hidden recipes."
                    },
                )
            }
            shown.forEach { dish ->
                key(dish.id) { DishRow(dishNow(dish, servingsOf(dish), kitchen, today), wide && dish.id == chosen?.id) { if (wide) picked = dish.id else app.open("recipe", dish.id) } }
            }
        }, { if (wide && chosen != null) key(chosen.id) { RecipeDetails(data, chosen) } })
    }
}

@Composable
fun RecipePage(data: KitchenData, id: Long) {
    val app = LocalApp.current
    val dish = data.dish(id)
    SubPage("", app::back) { if (dish == null) EmptyText("This recipe was deleted.") else RecipeDetails(data, dish) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecipeDetails(data: KitchenData, dish: Dish) {
    val app = LocalApp.current
    val store = app.container.kitchen
    val kitchen = rememberKitchen(data)
    val today = rememberToday()
    val now = dishNow(dish, servingsOf(dish), kitchen, today)
    val picture by rememberPicture(dish.photo, 900)
    picture?.let { Image(it, "Photo of ${dish.name}", Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop) }
    Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Plate(now, 84.dp)
        Column(Modifier.weight(1f)) {
            Text(dish.name, style = type.headlineMedium)
            Hint("${dish.minutes} min. ${costText(now)}")
        }
        RoundIcon(if (dish.favourite) AppIcons.HeartFull else AppIcons.Heart, if (dish.favourite) "Remove from favorites" else "Add to favorites") { app.inTurn { store.setFavourite(dish.id, !dish.favourite) } }
    }
    if (now.past.isNotEmpty()) Hint("${now.past.joinToString(", ", transform = ::nameOf)}: past the date you set. Check it before you cook.", Modifier.padding(top = 8.dp), colors.bad)
    if (now.avoided.isNotEmpty()) Hint("Has ${now.avoided.joinToString(", ", transform = ::nameOf)}, which you avoid.", Modifier.padding(top = 8.dp), colors.bad)
    if (now.unpriced.isNotEmpty()) Hint("The price of ${now.unpriced.joinToString(", ", transform = ::nameOf)} is not known.", Modifier.padding(top = 8.dp))
    FlowRow(Modifier.padding(top = 14.dp), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(10.dp)) {
        MainButton("Cook now") { app.open("cooking", dish.id) }
        QuietButton("Plan it") { app.open("plan", dish.id) }
    }
    Section("Ingredients") {
        ServingsRow(now.servings) { count -> app.inTurn { store.setServings(dish.id, count); null } }
        Line()
        now.lines.forEach { line -> IngredientRow(line); Line() }
        Hint("Tap an ingredient to set its price or amount. Costs are estimates.", Modifier.padding(top = 8.dp))
        val list = shoppingFor(listOf(dish to now.servings), kitchen)
        if (list.any { !it.check }) ShopButtons(dish.name, list)
    }
    Section("Steps") { dish.steps.forEachIndexed { index, step -> Step(index, step, type.bodyLarge) } }
    if (dish.steps.isEmpty()) Hint("No steps written.")
    FlowRow(Modifier.padding(top = 20.dp), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(10.dp)) {
        if (dish.isOwn) QuietButton("Change recipe") { app.open("edit", dish.id) }
        QuietButton("Copy and change") { app.open("copy", dish.id) }
        QuietButton(if (dish.hidden) "Show again" else "Hide") { app.act { store.setHidden(dish.id, !dish.hidden) } }
    }
}

@Composable
private fun IngredientRow(line: LineNow) {
    val app = LocalApp.current
    val name = nameOf(line) + (foodAt(line.key)?.english?.let { " ($it)" }.orEmpty()) + if (line.ingredient.optional) ", optional" else ""
    val status = when {
        line.always -> "Always at home"
        line.state == Stand.ENOUGH -> "You have it"
        line.state == Stand.SOME -> "You have some. Check if it is enough"
        line.state == Stand.SHORT -> "You need ${amountOf(line.missing, line.ingredient.unit, line.key)} more"
        else -> "Not at home"
    }
    ItemRow(name, status, onClick = { app.open("food", idOf(line.key)) }) { Text(amountOf(line.quantity, line.ingredient.unit, line.key) ?: "to taste", color = if (line.isMissing && !line.ingredient.optional) colors.bad else colors.ink, style = type.titleMedium) }
}

/** The steps come in order, so they are numbered. */
@Composable
private fun Step(index: Int, text: String, style: androidx.compose.ui.text.TextStyle, modifier: Modifier = Modifier, done: Boolean = false) =
    Row(modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
        Text("${index + 1}", color = if (done) colors.soft else colors.main, style = type.titleLarge)
        Text(text, Modifier.weight(1f), if (done) colors.soft else colors.ink, textDecoration = if (done) TextDecoration.LineThrough else null, style = style)
    }

/** Large text, and the screen stays on. */
@Composable
fun CookingPage(data: KitchenData, id: Long) {
    val app = LocalApp.current
    val view = LocalView.current
    val dish = data.dish(id)
    val done = rememberSaveable(saver = listSaver({ it.toList() }, { mutableStateListOf<Int>().apply { addAll(it) } })) { mutableStateListOf<Int>() }
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    SubPage(dish?.name.orEmpty(), app::back) {
        if (dish == null) {
            EmptyText("This recipe was deleted.")
            return@SubPage
        }
        val now = dishNow(dish, servingsOf(dish), rememberKitchen(data), rememberToday())
        Hint("For ${people(now.servings)}. The screen stays on. Tap a step when it is done.")
        TwoColumns({
            Section("Prepare") { now.lines.forEach { FactRow(nameOf(it) + if (it.ingredient.optional) ", optional" else "", amountOf(it.quantity, it.ingredient.unit, it.key) ?: "to taste") } }
        }, {
            Section("Cook") {
                dish.steps.forEachIndexed { index, step ->
                    val ticked = index in done
                    Step(
                        index, step, type.titleLarge,
                        Modifier.clickable(role = Role.Checkbox) { if (ticked) done -= index else done += index }.heightIn(min = 56.dp).semantics { stateDescription = if (ticked) "Done" else "Not done" }, ticked,
                    )
                    Line()
                }
            }
            MainButton("I cooked this", Modifier.fillMaxWidth().padding(top = 20.dp)) { app.act(app::home) { app.container.kitchen.cooked(dish.id, now.servings) } }
            Hint("This takes the ingredients out of your kitchen. You can undo it.", Modifier.padding(top = 6.dp))
        })
    }
}

/** Whole texts, because typing or pasting a list is quicker than filling in a row for each ingredient. */
@Serializable
data class RecipeDraft(val name: String = "", val servings: Int, val minutes: String = "30", val ingredients: String = "", val steps: String = "", val photo: String = "")

@Composable
fun EditRecipePage(data: KitchenData, id: Long, copy: Boolean, given: RecipeDraft? = null, onAskAgain: () -> Unit = {}) {
    val app = LocalApp.current
    val people = LocalSettings.current.people
    val old = data.dish(id)
    val start = remember {
        old?.let { RecipeDraft(if (copy) "${it.name.take(MAX_NAME - 5)} (my)" else it.name, it.servings, "${it.minutes}", it.ingredients.joinToString("\n", transform = ::lineOf), it.steps.joinToString("\n"), if (copy) "" else it.photo) }
            ?: given ?: RecipeDraft(servings = people)
    }
    var draft by rememberDraft(RecipeDraft.serializer(), start)
    var tried by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    FormPage(if (id == 0L || copy) "Add a recipe" else "Change recipe", changed = draft != start || copy || given != null) {
        if (id != 0L && old == null) {
            EmptyText("This recipe was deleted.")
            return@FormPage
        }
        if (given != null) {
            Hint("An AI wrote this. Check the amounts and steps before you save, and always cook meat, fish and eggs through.", Modifier.padding(bottom = 10.dp))
            val avoided = draft.ingredients.lines().mapNotNull(::parseIngredient).filter { data.food(it.key)?.avoid == true }
            if (avoided.isNotEmpty()) Problem("You avoid ${avoided.joinToString(", ") { it.name }}.")
        }
        TextInput("Name of the dish", draft.name) { draft = draft.copy(name = it) }
        ServingsRow(draft.servings) { draft = draft.copy(servings = it) }
        NumberInput("Minutes to cook", draft.minutes) { draft = draft.copy(minutes = it) }
        val typed = draft.ingredients.lines().filter { it.isNotBlank() }
        val read = typed.mapNotNull(::parseIngredient)
        Section("Ingredients") {
            LinesInput("One ingredient on each line, such as 500 g manok", draft.ingredients) { draft = draft.copy(ingredients = it) }
            read.forEach { item ->
                val food = foodAt(item.key)
                FactRow((food?.name ?: item.name) + if (item.optional) ", optional" else "", (amountOf(item.quantity, item.unit, item.key) ?: "to taste") + if (food == null) ", new food" else "")
            }
        }
        Section("Steps") { LinesInput("One step on each line", draft.steps) { draft = draft.copy(steps = it) } }
        Section("Photo") { PhotoInput(draft.photo, "Photo") { draft = draft.copy(photo = it) } }
        val minutes = draft.minutes.trim().toIntOrNull()
        val unread = typed.firstOrNull { parseIngredient(it) == null }
        val problem = when {
            draft.name.isBlank() -> "Give the dish a name."
            minutes == null || minutes !in 1..MAX_MINUTES -> "Enter the minutes as a whole number."
            read.isEmpty() -> "Add at least one ingredient."
            unread != null -> "\"${unread.trim()}\" has no food in it."
            read.size > MAX_LINES -> "A recipe can have up to $MAX_LINES ingredients."
            read.any { it.name.length > MAX_NAME } -> "An ingredient name can have up to $MAX_NAME letters. Write details in the steps."
            draft.steps.lines().count { it.isNotBlank() } > MAX_LINES -> "A recipe can have up to $MAX_LINES steps."
            draft.steps.lines().any { it.trim().length > MAX_STEP } -> "One step is too long. Split it into two lines."
            else -> null
        }
        Problem(problem.takeIf { tried })
        MainButton("Save recipe", Modifier.fillMaxWidth().padding(top = 16.dp)) {
            tried = true
            if (problem != null) return@MainButton
            val row = RecipeRow(if (copy) 0 else id, draft.name, draft.servings, minutes ?: 0, read, draft.steps.lines().filter { it.isNotBlank() }, draft.photo)
            var saved = id
            app.act({ app.back(); if (row.id == 0L) app.open("recipe", saved) }) {
                val (new, undo) = app.container.kitchen.saveRecipe(row)
                saved = new
                undo
            }
        }
        if (given != null) QuietButton("Ask again", Modifier.fillMaxWidth().padding(top = 10.dp), onClick = onAskAgain)
        if (old != null && !copy) QuietButton("Delete recipe", Modifier.padding(top = 24.dp), danger = true) { deleting = true }
    }
    if (deleting && old != null) {
        ConfirmDialog("Delete ${old.name}?", "It is also taken out of your week plan.", "Delete", true, { deleting = false }) { app.act(app::home) { app.container.kitchen.deleteRecipe(id) } }
    }
}

@Composable
fun LinesInput(label: String, value: String, max: Int = MAX_LINES * MAX_STEP, onChange: (String) -> Unit) = OutlinedTextField(
    value, { onChange(it.take(max)) }, Modifier.fillMaxWidth().padding(bottom = 8.dp), label = { Text(label) }, minLines = 5, shape = RoundedCornerShape(12.dp),
)
