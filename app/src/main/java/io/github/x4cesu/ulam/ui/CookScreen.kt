package io.github.x4cesu.ulam.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.x4cesu.ulam.data.*
import io.github.x4cesu.ulam.domain.*
import io.github.x4cesu.ulam.kit.*
import io.github.x4cesu.ulam.people
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.serialization.Serializable

private const val MAX_COST = "cook_cost"
private const val MAX_TIME = "cook_minutes"
private val TIMES = listOf(0, 15, 30, 45, 60, 90)
private const val FEW = 2
private const val CHIPS = 12

private val Settings.maxCost: Long? get() = extras[MAX_COST]?.toLongOrNull()
private val Settings.maxMinutes: Int? get() = extras[MAX_TIME]?.toIntOrNull()

/** Hidden and avoided dishes are never suggested. */
@Composable
fun rememberChoices(data: KitchenData): List<DishNow> {
    val settings = LocalSettings.current
    val kitchen = rememberKitchen(data)
    val today = rememberToday()
    return remember(data, kitchen, today, settings.people) {
        data.dishes.filter { !it.hidden }.map { dishNow(it, it.chosenServings ?: settings.people, kitchen, today) }.filter { it.avoided.isEmpty() && it.pieces.isNotEmpty() }.sortedWith(COOK_ORDER)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CookScreen(data: KitchenData) {
    val app = LocalApp.current
    val settings = LocalSettings.current
    val wide = LocalWide.current
    val today = rememberToday()
    val all = rememberChoices(data)
    val inTime = all.filter { now -> settings.maxMinutes?.let { now.dish.minutes <= it } != false }
    val shown = inTime.filter { now -> settings.maxCost?.let { now.unpriced.isEmpty() && now.cost <= it } != false }
    var picked by rememberSaveable { mutableLongStateOf(0) }
    val chosen = data.dish(picked) ?: shown.firstOrNull()?.dish
    fun show(id: Long) = if (wide) picked = id else app.open("recipe", id)
    TabPage("What can I cook?", action = {
        RoundIcon(AppIcons.Dice, "Surprise me", shown.isNotEmpty()) {
            // Something that can be cooked now, or nearly.
            val near = shown.filter { it.missing.size <= FEW }.ifEmpty { shown }
            show((near.filter { it.dish.id != picked }.ifEmpty { near }).random().dish.id)
        }
        RoundIcon(AppIcons.Sparkle, "Ask AI for a recipe") { app.open("ai") }
        RoundIcon(AppIcons.Filter, "Choose time and cost") { app.open("filters") }
    }) {
        BackupHint(data.recipes.isNotEmpty())
        TwoColumns({
            Food(data, today)
            val limits = listOfNotNull(settings.maxMinutes?.let { "up to $it min" }, settings.maxCost?.let { "up to ${money(it)}" })
            if (limits.isNotEmpty()) ItemRow("Only ${limits.joinToString(", ")}", "${all.size - shown.size} dishes are not shown") { QuietButton("Show all") { app.set { it.with(MAX_COST, "").with(MAX_TIME, "") } } }
            if (shown.isEmpty()) EmptyText("No dish fits. Allow more time or a higher cost.")
            val groups = shown.groupBy { if (it.missing.isEmpty()) 0 else if (it.missing.size <= FEW) 1 else 2 }
            listOf("Ready to cook", "Missing one or two", "Needs shopping").forEachIndexed { index, title ->
                val dishes = groups[index] ?: return@forEachIndexed
                Section(title) { dishes.forEach { now -> key(now.dish.id) { DishRow(now, wide && now.dish.id == chosen?.id) { show(now.dish.id) } } } }
            }
        }, { if (wide && chosen != null) key(chosen.id) { RecipeDetails(data, chosen) } })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Food(data: KitchenData, today: LocalDate) {
    val app = LocalApp.current
    val palengke = rememberPalengke()
    if (data.haves.isEmpty()) {
        EmptyText("Tap what you have at home, and the plates below fill up.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MainButton("Add food") { app.open("foods") }
            QuietButton("Copy from Palengke") { palengke.copyPantry() }
        }
        return
    }
    val sorted = data.haves.sortedBy { it.expires ?: "9999" }
    FlowRow(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
        sorted.take(CHIPS).forEach { have -> Chip(have.name + daysLeft(have, today)?.let { ", $it" }.orEmpty(), false) { app.open("food", have.id) } }
        Chip(if (sorted.size > CHIPS) "${sorted.size - CHIPS} more" else "All food", true) { app.open("foods") }
    }
}

/** Only said when it matters. */
fun daysLeft(have: HaveRow, today: LocalDate): String? {
    val left = ChronoUnit.DAYS.between(today, LocalDate.parse(have.expires ?: return null))
    return when {
        left < 0 -> "past its date"
        left == 0L -> "use today"
        left <= SOON_DAYS -> if (left == 1L) "1 day" else "$left days"
        else -> null
    }
}

@Composable
fun FiltersPage() {
    val app = LocalApp.current
    val settings = LocalSettings.current
    val start = settings.maxCost?.let(::plainMoney).orEmpty()
    var cost by rememberText(start)
    var minutes by rememberSaveable { mutableIntStateOf(settings.maxMinutes ?: 0) }
    var tried by rememberSaveable { mutableStateOf(false) }
    FormPage("Time and cost", changed = cost != start || minutes != (settings.maxMinutes ?: 0)) {
        PickRow("Time to cook", TIMES, minutes, { if (it == 0) "Any" else "Up to $it minutes" }) { minutes = it }
        MoneyInput("A dish costs at most", cost, Modifier.padding(top = 12.dp)) { cost = it }
        Hint("Leave it empty for any cost. Dishes with an unknown cost are left out when you set one.", Modifier.padding(top = 6.dp))
        val limit = parseMoney(cost)
        val wrong = cost.isNotBlank() && (limit == null || limit == 0L)
        Problem("Enter a cost such as 250.".takeIf { tried && wrong })
        MainButton("Save", Modifier.fillMaxWidth().padding(top = 16.dp)) {
            tried = true
            if (!wrong) app.set { it.with(MAX_COST, limit?.toString().orEmpty()).with(MAX_TIME, if (minutes == 0) "" else "$minutes") }.also { app.back() }
        }
    }
}

/** Everything at home, and common foods to add with one tap. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FoodsPage(data: KitchenData) {
    val app = LocalApp.current
    val store = app.container.kitchen
    val today = rememberToday()
    val palengke = rememberPalengke()
    var text by rememberText()
    SubPage("Food at home", app::back) {
        TextInput("Add food, such as 500 g manok, itlog", text, max = 300) { text = it }
        if (text.isNotBlank()) MainButton("Add", Modifier.fillMaxWidth().padding(top = 10.dp)) { app.act({ text = "" }) { store.addFoods(text) } }
        else QuietButton("Copy from Palengke", Modifier.fillMaxWidth().padding(top = 10.dp)) { palengke.copyPantry() }
        val parts = text.split(BETWEEN_FOODS)
        val last = parseIngredient(parts.last())
        val typed = last?.name.orEmpty()
        TwoColumns({
            if (data.haves.isNotEmpty()) {
                Section("You have") {
                    data.haves.forEach { have ->
                        val detail = listOfNotNull(amountOf(have.quantity, have.unit, have.key) ?: "Some", have.expires?.let { daysLeft(have, today) ?: "until ${longDate(LocalDate.parse(it))}" }).joinToString(", ")
                        ItemRow(have.name, detail, onClick = { app.open("food", have.id) }) { RoundIcon(AppIcons.Close, "${have.name} is used up") { app.inTurn { store.removeFood(have.key) } } }
                        Line()
                    }
                    if (data.haves.size > 1) QuietButton("Remove all", Modifier.padding(top = 12.dp)) { app.act { store.clearFoods() } }
                }
            }
        }, {
            Aisle.entries.forEach { aisle ->
                val foods = FOODS.filter { food -> food.aisle == aisle && !food.basic && data.have(food.key) == null && (typed.isEmpty() || (food.others + food.name).any { it.contains(typed, ignoreCase = true) }) }
                if (foods.isNotEmpty()) {
                    Section(aisle.label) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            foods.forEach { food -> Chip(food.name, false, icon = AppIcons.Plus) { val line = lineOf(Ingredient(food.name, last?.quantity, last?.unit ?: food.unit)); text = parts.dropLast(1).joinToString(","); app.inTurn { store.addFoods(line) } } }
                        }
                    }
                }
            }
        })
    }
}

@Serializable
private data class FoodDraft(val home: Boolean, val quantity: String, val unit: Measure, val expires: String?, val always: Boolean, val avoid: Boolean, val price: String, val perQuantity: String, val perUnit: Measure)

@Composable
fun FoodPage(data: KitchenData, id: Long) {
    val app = LocalApp.current
    val today = rememberToday()
    val (key, name) = data.foodBehind(id) ?: run {
        SubPage("", app::back) { EmptyText("This food was removed.") }
        return
    }
    val known = foodAt(key)
    val have = data.have(key)
    val row = data.food(key)
    val usual = known?.unit ?: Measure.PC
    val start = remember {
        FoodDraft(
            have != null, have?.quantity?.let(::numberText).orEmpty(), have?.unit ?: usual, have?.expires, row?.always ?: (known?.basic == true), row?.avoid == true,
            row?.price?.let(::plainMoney).orEmpty(), numberText(row?.takeIf { it.price != null }?.quantity ?: 1000), row?.takeIf { it.price != null }?.unit ?: usual,
        )
    }
    var draft by rememberDraft(FoodDraft.serializer(), start)
    var tried by rememberSaveable { mutableStateOf(false) }
    FormPage(name, changed = draft != start) {
        known?.others?.let { Hint("Also called ${it.take(3).joinToString(", ")}") }
        SwitchRow("At home now", null, draft.home) { draft = draft.copy(home = it) }
        if (draft.home) {
            AmountInput("How much (optional)", draft.quantity, draft.unit, { draft = draft.copy(quantity = it) }, { draft = draft.copy(unit = it) })
            DateRow("Best before (optional)", draft.expires?.let(LocalDate::parse), DATES, today) { draft = draft.copy(expires = it.toString()) }
            if (draft.expires != null) QuietButton("Remove date") { draft = draft.copy(expires = null) }
        }
        Section("Always") {
            SwitchRow("Always at home", "Like salt. It never counts as missing", draft.always) { draft = draft.copy(always = it) }
            Line()
            SwitchRow("Avoid it", "Dishes with it are not suggested", draft.avoid) { draft = draft.copy(avoid = it) }
            if (draft.avoid) Hint("This is no allergy check. It goes only by the names of ingredients, so always read the labels.", color = colors.bad)
        }
        Section("Price") {
            MoneyInput("Your price (optional)", draft.price) { draft = draft.copy(price = it) }
            AmountInput("For how much", draft.perQuantity, draft.perUnit, { draft = draft.copy(perQuantity = it) }, { draft = draft.copy(perUnit = it) })
            val estimate = rememberKitchen(data).price(key)?.takeIf { it.estimated }
            Hint(if (estimate == null) "Without a price, the cost of a dish is not complete." else "Without your price, the app guesses ${money(estimate.amount)} for 1 ${estimate.unit.one}.", Modifier.padding(top = 6.dp))
        }
        val quantity = parseQuantity(draft.quantity)
        val price = parseMoney(draft.price)
        val per = parseQuantity(draft.perQuantity)
        val problem = when {
            draft.home && draft.quantity.isNotBlank() && quantity == null -> "Enter an amount such as 2, 0.5 or 1/2, or leave it empty."
            draft.price.isNotBlank() && price == null -> "Enter a price such as 85 or 85.50."
            draft.price.isNotBlank() && per == null -> "Enter how much you get for the price."
            else -> null
        }
        Problem(problem.takeIf { tried })
        MainButton("Save", Modifier.fillMaxWidth().padding(top = 16.dp)) {
            tried = true
            if (problem != null) return@MainButton
            val food = FoodRow(id, key, name, draft.always.takeIf { it != (known?.basic == true) }, draft.avoid, price, if (price == null) 1000 else per ?: 1000, if (price == null) usual else draft.perUnit)
            val now = if (draft.home) HaveRow(id, key, name, quantity, draft.unit, draft.expires, have?.fromPalengke == true) else null
            app.act(app::back) { app.container.kitchen.saveFood(food, now) }
        }
    }
}
