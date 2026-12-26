package io.github.x4cesu.ulam.domain

import java.time.LocalDate

/** Something at home. [quantity] null means that there is some, but not how much. */
class Stock(val quantity: Long?, val unit: Measure, val expires: LocalDate?)

/** What [quantity] of a food costs. */
class Price(val amount: Long, val quantity: Long, val unit: Measure, val estimated: Boolean)

/** What the kitchen knows about foods, by key. */
class Kitchen(val stock: Map<String, Stock>, val always: (String) -> Boolean, val price: (String) -> Price?, val avoided: Set<String>)

enum class Stand { ENOUGH, SOME, SHORT, NONE }

/** [missing] is what has to be bought, in the unit of the recipe. Null when that cannot be told. */
class LineNow(val ingredient: Ingredient, val quantity: Long?, val state: Stand, val always: Boolean, val missing: Long?, val cost: Long?) {
    val key = ingredient.key
    val isMissing get() = state == Stand.SHORT || state == Stand.NONE
}

class DishNow(val dish: Dish, val servings: Int, val lines: List<LineNow>, val soon: List<LineNow>, val past: List<LineNow>, val avoided: List<LineNow>) {
    /** Things like water and salt would make every plate look half full. */
    val pieces = lines.filter { !it.ingredient.optional && !it.always }
    val missing = pieces.filter { it.isMissing }
    val unsure = pieces.filter { it.state == Stand.SOME }
    val atHand = pieces.size - missing.size
    private val needed = lines.filter { !it.ingredient.optional && it.quantity != null }
    val cost = needed.sumOf { it.cost ?: 0 }
    /** Their price is not known, so [cost] is too low. */
    val unpriced = needed.filter { it.cost == null }
}

const val SOON_DAYS = 3L

private fun stateOf(key: String, quantity: Long?, unit: Measure, kitchen: Kitchen, stock: Stock? = kitchen.stock[key]): Pair<Stand, Long?> {
    if (kitchen.always(key)) return Stand.ENOUGH to null
    if (stock == null) return Stand.NONE to quantity
    if (quantity == null) return Stand.ENOUGH to null
    val there = stock.quantity?.let { convert(it, stock.unit, unit, foodAt(key)) } ?: return Stand.SOME to null
    return if (there >= quantity) Stand.ENOUGH to null else Stand.SHORT to quantity - there
}

fun dishNow(dish: Dish, servings: Int, kitchen: Kitchen, today: LocalDate): DishNow {
    // A food can be on two lines, such as egg for the filling and for the coating.
    val left = HashMap<String, Stock?>()
    val lines = dish.ingredients.map { item ->
        val quantity = item.quantity?.let { scaled(it, item.unit, dish.servings, servings) }
        val stock = left.getOrPut(item.key) { kitchen.stock[item.key] }
        val (state, missing) = stateOf(item.key, quantity, item.unit, kitchen, stock)
        if (stock?.quantity != null && quantity != null && !item.optional) {
            convert(quantity, item.unit, stock.unit, foodAt(item.key))?.let { left[item.key] = Stock((stock.quantity - it).coerceAtLeast(0), stock.unit, stock.expires) }
        }
        val price = kitchen.price(item.key)
        val cost = if (quantity == null || price == null) null else costOf(price.amount, price.quantity, price.unit, quantity, item.unit, foodAt(item.key))
        LineNow(item, quantity, state, kitchen.always(item.key), missing, cost)
    }
    val (past, dated) = lines.distinctBy { it.key }.filter { kitchen.stock[it.key]?.expires != null }.partition { checkNotNull(kitchen.stock[it.key]?.expires) < today }
    val soon = dated.filter { checkNotNull(kitchen.stock[it.key]?.expires) <= today.plusDays(SOON_DAYS) }
    return DishNow(dish, servings, lines, soon, past, lines.filter { it.key in kitchen.avoided })
}

/** Food that spoils soon first, but nothing that is past its date, then what needs the least shopping. */
val COOK_ORDER: Comparator<DishNow> = compareBy<DishNow>({ it.past.size }, { -it.soon.size }, { it.missing.size }, { it.unsure.size }, { !it.dish.favourite }).thenBy(String.CASE_INSENSITIVE_ORDER) { it.dish.name }

/** [quantity] null means that the amount is not known. [check] means that there is some at home already. */
data class Buy(val key: String, val name: String, val quantity: Long?, val unit: Measure, val cost: Long?, val check: Boolean)

/** Nobody sells a part of these. */
private val WHOLE = setOf(Measure.PACK, Measure.CAN, Measure.BOTTLE, Measure.TALI)

/** Amounts as a market sells them: no spoons, and no half onions. */
private fun forMarket(key: String, quantity: Long, unit: Measure): Pair<Long, Measure> {
    val food = foodAt(key)
    if (unit in setOf(Measure.CUP, Measure.TBSP, Measure.TSP)) {
        val better = if (food != null && food.unit.kind == Measure.G.kind) Measure.G else Measure.ML
        return convert(quantity, unit, better, food)?.let { forMarket(key, it, better) } ?: forMarket(key, checkNotNull(convert(quantity, unit, Measure.ML, food)), Measure.ML)
    }
    if (food != null && food.unit in WHOLE && unit != food.unit) convert(quantity, unit, food.unit, food)?.let { return forMarket(key, it, food.unit) }
    if (unit == Measure.G || unit == Measure.ML) {
        val whole = (quantity + 999) / 1000 * 1000
        return if (whole >= 1_000_000) (whole / 1000) to (if (unit == Measure.G) Measure.KG else Measure.L) else whole to unit
    }
    return if (unit == Measure.KG || unit == Measure.L) quantity to unit else (quantity + 999) / 1000 * 1000 to unit
}

/** One list for several dishes. The same food is added up before looking at what is at home. */
fun shoppingFor(dishes: List<Pair<Dish, Int>>, kitchen: Kitchen): List<Buy> {
    val wanted = dishes.flatMap { (dish, servings) ->
        dish.ingredients.filter { !it.optional }.map { item -> item.copy(quantity = item.quantity?.let { scaled(it, item.unit, dish.servings, servings) }) }
    }
    return wanted.groupBy { it.key }.flatMap { (key, items) ->
        val food = foodAt(key)
        val sums = LinkedHashMap<Measure, Long>()
        items.filter { it.quantity != null }.forEach { item ->
            val quantity = checkNotNull(item.quantity)
            val into = sums.keys.firstOrNull { convert(quantity, item.unit, it, food) != null } ?: item.unit
            sums[into] = (sums[into] ?: 0) + checkNotNull(convert(quantity, item.unit, into, food))
        }
        val amounts: List<Pair<Long?, Measure>> = if (sums.isEmpty()) listOf(null to items.first().unit) else sums.map { it.value to it.key }
        amounts.mapNotNull { (quantity, unit) ->
            val (state, missing) = stateOf(key, quantity, unit, kitchen)
            if (state == Stand.ENOUGH) return@mapNotNull null
            val (amount, soldIn) = (missing ?: quantity)?.let { forMarket(key, it, unit) } ?: (null to unit)
            val price = kitchen.price(key)
            val cost = if (amount == null || price == null) null else costOf(price.amount, price.quantity, price.unit, amount, soldIn, food)
            Buy(key, food?.name ?: items.first().name, amount?.coerceAtMost(MAX_QUANTITY), soldIn, cost, check = state == Stand.SOME)
        }
    }.sortedWith(compareBy({ it.check }, { foodAt(it.key)?.aisle ?: Aisle.OTHER }, { it.name }))
}
