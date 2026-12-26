package io.github.x4cesu.ulam

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.x4cesu.ulam.ai.AiSection
import io.github.x4cesu.ulam.ai.KeyPage
import io.github.x4cesu.ulam.ai.KeysPage
import io.github.x4cesu.ulam.domain.Kitchen
import io.github.x4cesu.ulam.data.KitchenData
import io.github.x4cesu.ulam.kit.*
import io.github.x4cesu.ulam.ui.*

val TABS = listOf(
    Tab("cook", "Cook", AppIcons.Pot, "foods", "Add food"),
    Tab("recipes", "Recipes", AppIcons.Book, "edit", "Add a recipe"),
    Tab("week", "Week", AppIcons.Calendar),
    Tab("more", "More", AppIcons.More),
)

/** Nothing outside the app opens its pages. */
val LINKABLE = emptySet<String>()
/** Pages without a Save button at the bottom. A message there must not cover Back. */
val MESSAGE_BELOW = setOf("ai_keys", "recipe", "foods", "shop", "pick")
const val SECURE_SCREEN = false
const val BACKUP_NEEDS_PASSWORD = false
const val DELETE_WARNING = "This removes your own recipes, food, plans, prices, pictures and AI keys from this device."

private const val PESO = "₱"
private const val CURRENCY = "currency"
private const val PEOPLE = "people"
private val CURRENCIES = listOf(PESO, "$", "€", "£", "¥", "₩", "₹", "RM", "Rp", "S$", "HK$", "AED ", "SAR ")
val Settings.currency: String get() = extras[CURRENCY] ?: PESO
/** For how many people the app counts, until a recipe says otherwise. */
val Settings.people: Int get() = extras[PEOPLE]?.toIntOrNull()?.takeIf { it in 1..12 } ?: 4

fun KitchenData.kitchen(settings: Settings): Kitchen = kitchen(estimates = settings.currency == PESO)

@Composable
fun AppPage(page: Page) {
    val loaded by LocalApp.current.container.data.collectAsStateWithLifecycle()
    val data = loaded ?: return
    when (page.route) {
        "recipes" -> RecipesScreen(data)
        "week" -> WeekScreen(data)
        "foods" -> FoodsPage(data)
        "food" -> FoodPage(data, page.id)
        "filters" -> FiltersPage()
        "recipe" -> RecipePage(data, page.id)
        "edit" -> EditRecipePage(data, page.id, copy = false)
        "copy" -> EditRecipePage(data, page.id, copy = true)
        "cooking" -> CookingPage(data, page.id)
        "plan" -> PlanPage(data, page.id)
        "meal" -> MealPage(data, page.id)
        "pick" -> PickPage(data, page.id)
        "shop" -> ShopPage(data, page.id)
        "budget" -> BudgetPage()
        "ai" -> AiPage(data)
        "ai_keys" -> KeysPage()
        "ai_key" -> KeyPage(page.id)
        else -> CookScreen(data)
    }
}

@Composable
fun MoreExtras() {
    val app = LocalApp.current
    val settings = LocalSettings.current
    AiSection()
    Section("Cooking") {
        PickRow("Cook for", (1..12).toList(), settings.people, { if (it == 1) "1 person" else "$it people" }) { count -> app.set { it.with(PEOPLE, "$count") } }
        Line()
        PickRow("Currency sign", CURRENCIES, settings.currency, { it.trim() }) { sign -> app.set { it.with(CURRENCY, sign) } }
        if (settings.currency != PESO) Hint("The app's price estimates are in pesos, so only your own prices are used.")
    }
}
