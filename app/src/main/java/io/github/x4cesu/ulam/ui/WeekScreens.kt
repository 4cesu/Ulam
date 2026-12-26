package io.github.x4cesu.ulam.ui

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.x4cesu.ulam.data.*
import io.github.x4cesu.ulam.domain.*
import io.github.x4cesu.ulam.kit.*
import io.github.x4cesu.ulam.people
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

private const val BUDGET = "week_budget"
private const val DAYS = 7L
private val Settings.budget: Long? get() = extras[BUDGET]?.toLongOrNull()
private val DAY = DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.ENGLISH)

private fun mondayOf(day: LocalDate): LocalDate = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
private fun KitchenData.mealsIn(monday: LocalDate) = meals.filter { it.date >= "$monday" && it.date < "${monday.plusDays(DAYS)}" }

/** What is still to be cooked that week. */
private fun KitchenData.toCook(monday: LocalDate, today: LocalDate): List<Pair<Dish, Int>> =
    mealsIn(monday).filter { !it.cooked && it.date >= "$today" }.mapNotNull { meal -> dish(meal.recipeId)?.let { it to meal.servings } }

@Composable
fun WeekScreen(data: KitchenData) {
    val app = LocalApp.current
    val today = rememberToday()
    val kitchen = rememberKitchen(data)
    var shift by rememberSaveable { mutableIntStateOf(0) }
    val monday = mondayOf(today).plusWeeks(shift.toLong())
    val meals = data.mealsIn(monday)
    val toBuy = remember(data, kitchen, monday, today) { shoppingFor(data.toCook(monday, today), kitchen).count { !it.check } }
    TabPage("Week") {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            RoundIcon(AppIcons.Back, "Week before") { shift-- }
            Text(if (shift == 0) "This week" else if (shift == 1) "Next week" else "Week of ${longDate(monday)}", style = type.titleMedium)
            RoundIcon(AppIcons.Next, "Week after") { shift++ }
        }
        TwoColumns({
            if (meals.isEmpty()) EmptyText(if (monday.plusDays(DAYS) <= today) "Nothing was planned this week." else "Plan a few dishes, and the shopping list is made for you.")
            Costs(meals.mapNotNull { meal -> data.dish(meal.recipeId)?.let { dishNow(it, meal.servings, kitchen, today) } })
            if (toBuy > 0) MainButton("Shopping list, $toBuy ${if (toBuy == 1) "food" else "foods"}", Modifier.fillMaxWidth().padding(top = 14.dp)) { app.open("shop", monday.toEpochDay()) }
        }, {
            for (offset in 0 until DAYS) {
                val day = monday.plusDays(offset)
                if (day < today && meals.none { it.date == "$day" }) continue
                Section(if (day == today) "Today" else DAY.format(day)) {
                    meals.filter { it.date == "$day" }.sortedBy { it.meal }.forEach { meal ->
                        val dish = data.dish(meal.recipeId) ?: return@forEach
                        ItemRow(dish.name, "${meal.meal.label}, for ${meal.servings}" + if (meal.cooked) ", cooked" else "", onClick = { app.open("meal", meal.id) })
                        Line()
                    }
                    if (day >= today) QuietButton("Add a dish", Modifier.padding(top = 8.dp)) { app.open("pick", day.toEpochDay()) }
                }
            }
        })
    }
}

@Composable
private fun Costs(dishes: List<DishNow>) {
    val app = LocalApp.current
    val budget = LocalSettings.current.budget
    val cost = dishes.sumOf { it.cost }
    val unknown = dishes.any { it.unpriced.isNotEmpty() }
    if (dishes.isNotEmpty()) {
        Hint(if (unknown) "Planned dishes cost more than" else "Planned dishes cost about", Modifier.padding(top = 10.dp))
        BigAmount(about(cost))
    }
    if (budget != null) {
        Meter((cost.toFloat() / budget).coerceIn(0f, 1f), if (cost > budget) colors.bad else colors.main, Modifier.padding(vertical = 8.dp))
        Hint(if (cost > budget) "${about(cost - budget)} over your budget of ${money(budget)}" else "${about(budget - cost)} left of your budget of ${money(budget)}", color = if (cost > budget) colors.bad else colors.soft)
    }
    QuietButton(if (budget == null) "Set a weekly budget" else "Change budget", Modifier.padding(top = 10.dp)) { app.open("budget") }
}

@Composable
fun BudgetPage() {
    val app = LocalApp.current
    val start = LocalSettings.current.budget?.let(::plainMoney).orEmpty()
    var text by rememberText(start)
    var tried by rememberSaveable { mutableStateOf(false) }
    val amount = parseMoney(text)
    val wrong = text.isNotBlank() && (amount == null || amount == 0L)
    FormPage("Weekly budget", changed = text != start) {
        MoneyInput("Food for a week", text) { text = it }
        Hint("Leave it empty for no budget.", Modifier.padding(top = 6.dp))
        Problem("Enter an amount such as 2000.".takeIf { tried && wrong })
        MainButton("Save", Modifier.fillMaxWidth().padding(top = 16.dp)) {
            tried = true
            if (!wrong) app.set { it.with(BUDGET, amount?.toString().orEmpty()) }.also { app.back() }
        }
    }
}

/** Chooses a dish for one day. */
@Composable
fun PickPage(data: KitchenData, epochDay: Long) {
    val app = LocalApp.current
    val day = LocalDate.ofEpochDay(epochDay)
    val planned = data.meals.filter { it.date == "$day" }.map { it.meal }
    var meal by rememberSaveable { mutableStateOf(listOf(Meal.DINNER, Meal.LUNCH, Meal.BREAKFAST, Meal.SNACK).firstOrNull { it !in planned } ?: Meal.SNACK) }
    var text by rememberText()
    SubPage(DAY.format(day), app::back) {
        Segments(Meal.entries, meal, { it.label }) { meal = it }
        TextInput("Search a dish", text, Modifier.padding(top = 12.dp)) { text = it }
        val shown = rememberChoices(data).filter { it.dish.name.contains(text.trim(), true) }
        if (shown.isEmpty()) EmptyText("Nothing found.")
        shown.forEach { now ->
            key(now.dish.id) { DishRow(now) { app.act(app::back) { app.container.kitchen.saveMeal(MealRow(date = "$day", meal = meal, recipeId = now.dish.id, servings = now.servings)) } } }
        }
    }
}

@Composable
fun PlanPage(data: KitchenData, dishId: Long) {
    val dish = data.dish(dishId)
    if (dish == null) Gone("This recipe was deleted.") else MealForm(dish, MealRow(date = "${rememberToday()}", meal = Meal.DINNER, recipeId = dishId, servings = servingsOf(dish)))
}

@Composable
fun MealPage(data: KitchenData, id: Long) {
    val meal = data.meal(id)
    val dish = meal?.let { data.dish(it.recipeId) }
    if (meal == null || dish == null) Gone("This meal was removed.") else MealForm(dish, meal)
}

@Composable
private fun Gone(text: String) = SubPage("", LocalApp.current::back) { EmptyText(text) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MealForm(dish: Dish, start: MealRow) {
    val app = LocalApp.current
    var date by rememberText(start.date)
    var meal by rememberSaveable { mutableStateOf(start.meal) }
    var servings by rememberSaveable { mutableIntStateOf(start.servings) }
    val row = start.copy(date = date, meal = meal, servings = servings)
    FormPage(dish.name, changed = row != start) {
        DateRow("Day", LocalDate.parse(date), DATES, rememberToday()) { date = "$it" }
        Segments(Meal.entries, meal, { it.label }, Modifier.padding(vertical = 10.dp)) { meal = it }
        ServingsRow(servings) { servings = it }
        MainButton(if (start.id == 0L) "Add to plan" else "Save", Modifier.fillMaxWidth().padding(top = 16.dp)) { app.act(app::back) { app.container.kitchen.saveMeal(row) } }
        if (start.id != 0L) {
            FlowRow(Modifier.padding(top = 20.dp), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(10.dp)) {
                QuietButton("Open recipe") {
                    // The recipe then shows the amounts for this meal.
                    app.inTurn { app.container.kitchen.setServings(dish.id, servings); null }
                    app.open("recipe", dish.id)
                }
                QuietButton("Take out of plan", danger = true) { app.act(app::back) { app.container.kitchen.deleteMeal(start.id) } }
            }
        }
    }
}

@Composable
fun ShopPage(data: KitchenData, epochDay: Long) {
    val app = LocalApp.current
    val monday = LocalDate.ofEpochDay(epochDay)
    val list = shoppingFor(data.toCook(monday, rememberToday()), rememberKitchen(data))
    val (check, buy) = list.partition { it.check }
    SubPage("Shopping list", app::back) {
        if (list.isEmpty()) EmptyText("Nothing to buy. You have everything for the planned dishes.")
        if (buy.isNotEmpty()) {
            Hint("For the dishes still to cook in the week of ${longDate(monday)}")
            BigAmount(about(buy.sumOf { it.cost ?: 0 }))
            if (buy.any { it.cost == null }) Hint("Some prices are not known, so it will be more.")
            Rows(buy)
            ShopButtons("Week of ${longDate(monday)}", list)
        }
        if (check.isNotEmpty()) Section("Check at home if this is enough") { Rows(check) }
    }
}

@Composable
private fun Rows(items: List<Buy>) {
    val app = LocalApp.current
    items.forEach { item ->
        ItemRow(item.name, listOfNotNull(foodAt(item.key)?.english, item.cost?.let { "about ${about(it)}" }).joinToString(", ").ifEmpty { null }, onClick = { app.open("food", idOf(item.key)) }) {
            Text(amountOf(item.quantity, item.unit, item.key) ?: "some", style = type.titleMedium)
        }
        Line()
    }
}

/** What to do with missing ingredients. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShopButtons(title: String, list: List<Buy>) {
    val app = LocalApp.current
    val context = LocalContext.current
    val palengke = rememberPalengke()
    val buy = list.filter { !it.check }
    FlowRow(Modifier.padding(top = 14.dp), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(10.dp)) {
        QuietButton("Send ${buy.size} missing to Palengke") { palengke.send(buy) }
        QuietButton("Share list") {
            val text = "$title\n" + buy.joinToString("\n") { "- ${it.name} ${amountOf(it.quantity, it.unit, it.key).orEmpty()}".trim() }
            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share"))
        }
        QuietButton("I bought these") { app.act { app.container.kitchen.bought(buy) } }
    }
}
