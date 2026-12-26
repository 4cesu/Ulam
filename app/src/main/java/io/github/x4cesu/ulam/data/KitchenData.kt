package io.github.x4cesu.ulam.data

import io.github.x4cesu.ulam.domain.*
import java.time.LocalDate
import kotlinx.serialization.Serializable

/** Everything the app knows at one moment. */
@Serializable
data class KitchenData(
    val foods: List<FoodRow> = emptyList(), val haves: List<HaveRow> = emptyList(), val recipes: List<RecipeRow> = emptyList(),
    val marks: List<MarkRow> = emptyList(), val meals: List<MealRow> = emptyList(),
) {
    val files: Set<String> get() = recipes.map { it.photo }.filter { it.isNotEmpty() }.toSet()

    private val foodByKey by lazy { foods.associateBy { it.key } }

    /** The app's recipes and the user's own, also the hidden ones. */
    val dishes: List<Dish> by lazy {
        val marked = marks.associateBy { it.id }
        (recipes.map { Dish(it.id, it.name, it.servings, it.minutes, it.ingredients, it.steps, it.photo) } + STARTERS).map { dish ->
            marked[dish.id]?.let { dish.copy(favourite = it.favourite, hidden = it.hidden, chosenServings = it.servings) } ?: dish
        }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }
    private val dishById by lazy { dishes.associateBy { it.id } }

    fun dish(id: Long): Dish? = dishById[id]
    fun meal(id: Long) = meals.firstOrNull { it.id == id }
    fun food(key: String): FoodRow? = foodByKey[key]
    fun have(key: String): HaveRow? = haves.firstOrNull { it.key == key }

    /** Every food that has a page, with its name. */
    private val names: Map<Long, Pair<String, String>> by lazy {
        val used = dishes.flatMap { it.ingredients }.map { it.key to it.name }
        (used + haves.map { it.key to it.name } + foods.map { it.key to it.name } + FOODS.map { it.key to it.name }).associateBy { idOf(it.first) }
    }

    /** The key and the name of the food behind a page. */
    fun foodBehind(id: Long): Pair<String, String>? = names[id]

    /** The app's prices are pesos, so they mean nothing with another currency. */
    fun kitchen(estimates: Boolean): Kitchen = Kitchen(
        haves.associate { it.key to Stock(it.quantity, it.unit, it.expires?.let(LocalDate::parse)) },
        always = { key -> food(key)?.always ?: (foodAt(key)?.basic == true) },
        price = { key ->
            val own = food(key)
            if (own?.price != null) Price(own.price, own.quantity, own.unit, estimated = false)
            else foodAt(key)?.takeIf { estimates }?.let { Price(it.price, 1000, it.unit, estimated = true) }
        },
        avoided = foods.filter { it.avoid }.map { it.key }.toSet(),
    )

    /** Rows without their recipe mean nothing. */
    fun clean(): KitchenData {
        val known = (recipes.map { it.id } + STARTERS.map { it.id }).toSet()
        return copy(marks = marks.filter { it.id in known }, meals = meals.filter { it.recipeId in known })
    }
}
