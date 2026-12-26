package io.github.x4cesu.ulam.data

import androidx.room.withTransaction
import io.github.x4cesu.ulam.domain.*
import io.github.x4cesu.ulam.kit.*
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

const val MAX_MINUTES = 1440
const val MAX_STEP = 600
private const val MAX_ROWS = 20_000
/** A comma inside a number, such as 1,5 or 1,000, does not split. */
val BETWEEN_FOODS = Regex("""(?<!\d),|,(?!\d)|\n""")
private val FILE_NAME = Regex("[0-9a-f-]{36}")
val DATES = LocalDate.of(2000, 1, 1)..LocalDate.of(2150, 12, 31)
private val json = Json { encodeDefaults = true }

/** Every change to food, recipes and plans. Each one happens completely or not at all. */
class KitchenStore(private val database: KitchenDatabase, override val vault: FileVault, private val time: TimeSource) : BackupStore {
    private val dao = database.kitchen()

    val all: Flow<KitchenData> = combine(dao.foods(), dao.haves(), dao.recipes(), dao.marks(), dao.meals()) { foods, haves, recipes, marks, meals ->
        KitchenData(foods, haves, recipes, marks, meals).clean()
    }

    suspend fun read(): KitchenData = database.withTransaction { KitchenData(dao.readFoods(), dao.readHaves(), dao.readRecipes(), dao.readMarks(), dao.readMeals()).clean() }

    /** Undo puts back only the rows this change touched, so later changes to other rows stay. */
    private suspend fun edit(message: String, change: suspend (KitchenData) -> Unit): Undo {
        val (before, after) = database.withTransaction {
            val old = read()
            change(old)
            old to read()
        }
        return Undo(message) {
            database.withTransaction {
                takeBack(before.foods, after.foods, dao::deleteFood) { dao.put(it) }
                takeBack(before.haves, after.haves, dao::deleteHave) { dao.put(it) }
                takeBack(before.recipes, after.recipes, dao::deleteRecipe) { dao.put(it) }
                takeBack(before.marks, after.marks, dao::deleteMark) { dao.put(it) }
                takeBack(before.meals, after.meals, dao::deleteMeal) { dao.put(it) }
            }
        }
    }

    private suspend fun <T : Row> takeBack(before: List<T>, after: List<T>, delete: suspend (Long) -> Unit, put: suspend (T) -> Unit) {
        val old = before.associateBy { it.id }
        after.filter { it.id !in old }.forEach { delete(it.id) }
        (before - after.toSet()).forEach { put(it) }
    }

    private fun KitchenData.needDish(id: Long) = dish(id) ?: throw AppException("This recipe was deleted.")
    private fun tidy(name: String) = name.trim().replace(Regex("\\s+"), " ").take(MAX_NAME)

    /** A known food gets the app's name, so "onions" and "Sibuyas" do not look like two foods. */
    private fun haveRow(name: String, quantity: Long?, unit: Measure, expires: String?, fromPalengke: Boolean = false): HaveRow {
        val clean = tidy(name)
        if (clean.isEmpty()) throw AppException("Type a food.")
        val key = keyOf(clean)
        return HaveRow(idOf(key), key, foodAt(key)?.name ?: clean, quantity?.coerceIn(1, MAX_QUANTITY), unit, expires, fromPalengke)
    }

    /** New food does not get the date of old food. */
    private fun HaveRow.withoutPastDate() = if (expires != null && expires < time.today().toString()) copy(expires = null) else this

    private fun usualUnit(name: String) = foodAt(keyOf(name))?.unit ?: Measure.PC

    /** One tap: there is some of it. Several foods can be typed at once, with commas. */
    suspend fun addFoods(text: String): Undo {
        val typed = text.split(BETWEEN_FOODS).mapNotNull(::parseIngredient)
        if (typed.isEmpty()) throw AppException("Type a food.")
        return edit(if (typed.size == 1) "${tidy(typed.first().name)} added" else "${typed.size} foods added") { old ->
            typed.forEach {
                val have = old.have(it.key)?.withoutPastDate()
                // Typing only the name of something that is there says nothing new about its amount.
                dao.put(if (have != null && it.quantity == null) have else haveRow(it.name, it.quantity, if (it.quantity == null) usualUnit(it.name) else it.unit, have?.expires))
            }
        }
    }

    suspend fun removeFood(key: String): Undo = edit("${read().have(key)?.name ?: "It"} removed") { dao.deleteHave(idOf(key)) }

    suspend fun clearFoods(): Undo = edit("Your kitchen is empty") { old -> old.haves.forEach { dao.deleteHave(it.id) } }

    /** [have] null means that there is none at home. */
    suspend fun saveFood(food: FoodRow, have: HaveRow?): Undo = edit("${food.name} saved") {
        val key = food.key
        val clean = food.copy(id = idOf(key), name = tidy(food.name), price = food.price?.coerceIn(0, MAX_MONEY), quantity = food.quantity.coerceIn(1, MAX_QUANTITY))
        if (clean.always == null && !clean.avoid && clean.price == null) dao.deleteFood(clean.id) else dao.put(clean)
        if (have == null) dao.deleteHave(clean.id) else dao.put(have.copy(id = clean.id, key = key, name = clean.name, quantity = have.quantity?.coerceIn(1, MAX_QUANTITY)))
    }

    /** What came from Palengke before is replaced. Food that was typed here stays, unless Palengke knows it too. */
    suspend fun importPantry(items: List<Ingredient>, expires: List<String?>): Undo = edit("${items.size} foods copied from Palengke") { old ->
        old.haves.filter { it.fromPalengke }.forEach { dao.deleteHave(it.id) }
        items.zip(expires).groupBy { keyOf(it.first.name) }.values.forEach { same ->
            val (first) = same.first()
            val food = foodAt(first.key)
            // Two packs and 300 g cannot be added up. Then there is simply some of it.
            val amounts = same.map { (item) -> item.quantity?.let { convert(it, item.unit, first.unit, food) } }
            val total = if (null in amounts) null else amounts.filterNotNull().sum()
            dao.put(haveRow(first.name, total, first.unit, same.mapNotNull { it.second }.minOrNull(), fromPalengke = true))
        }
    }

    /** Adds what was bought to what is at home. */
    suspend fun bought(items: List<Buy>): Undo = edit("Added to your kitchen") { items.filter { !it.check }.forEach { add(it) } }

    private suspend fun add(item: Buy) {
        // Read again each time, because one food can be on the list twice.
        val have = read().have(item.key)?.withoutPastDate()
        val more = if (have == null || item.quantity == null) null else convert(item.quantity, item.unit, have.unit, foodAt(item.key))
        when {
            have == null -> dao.put(haveRow(item.name, item.quantity, item.unit, null))
            have.quantity == null || more == null -> dao.put(have.copy(quantity = null))
            else -> dao.put(have.copy(quantity = (have.quantity + more).coerceAtMost(MAX_QUANTITY)))
        }
    }

    suspend fun saveRecipe(row: RecipeRow): Pair<Long, Undo> {
        val clean = row.copy(
            name = tidy(row.name), servings = row.servings.coerceIn(1, MAX_SERVINGS), minutes = row.minutes.coerceIn(0, MAX_MINUTES),
            ingredients = row.ingredients.map { it.copy(name = tidy(it.name)) }.filter { it.name.isNotEmpty() }.take(MAX_LINES), steps = row.steps.map { it.trim().take(MAX_STEP) }.filter { it.isNotEmpty() }.take(MAX_LINES),
        )
        if (clean.name.isEmpty()) throw AppException("Give the dish a name.")
        if (clean.ingredients.isEmpty()) throw AppException("Add at least one ingredient.")
        var id = row.id
        val undo = edit("${clean.name} saved") { old ->
            if (row.id != 0L && old.recipes.none { it.id == row.id }) throw AppException("This recipe was deleted.")
            val new = dao.put(clean)
            if (row.id == 0L) id = new
        }
        return id to undo
    }

    /** Planned meals with it go too. */
    suspend fun deleteRecipe(id: Long): Undo = edit("${read().needDish(id).name} deleted") { old ->
        old.meals.filter { it.recipeId == id }.forEach { dao.deleteMeal(it.id) }
        dao.deleteMark(id)
        dao.deleteRecipe(id)
    }

    private suspend fun mark(id: Long, message: String, change: (MarkRow) -> MarkRow): Undo = edit(message) { old ->
        old.needDish(id)
        dao.put(change(old.marks.firstOrNull { it.id == id } ?: MarkRow(id)))
    }

    suspend fun setFavourite(id: Long, on: Boolean) = mark(id, if (on) "Added to favorites" else "Removed from favorites") { it.copy(favourite = on) }
    suspend fun setHidden(id: Long, on: Boolean) = mark(id, if (on) "Hidden. Find it under Recipes, Hidden" else "Shown again") { it.copy(hidden = on) }
    suspend fun setServings(id: Long, servings: Int) = mark(id, "") { it.copy(servings = servings.coerceIn(1, MAX_SERVINGS)) }

    suspend fun saveMeal(row: MealRow): Undo = edit("${read().needDish(row.recipeId).name} planned") { old ->
        old.needDish(row.recipeId)
        if (row.id != 0L && old.meal(row.id) == null) throw AppException("This meal was removed.")
        dao.put(row.copy(servings = row.servings.coerceIn(1, MAX_SERVINGS)))
    }

    suspend fun deleteMeal(id: Long): Undo = edit("Removed from the plan") { dao.deleteMeal(id) }

    /** Takes what the dish needed out of the kitchen, and ticks it off in the plan. An unknown amount stays, because nobody knows what is left. */
    suspend fun cooked(dishId: Long, servings: Int): Undo = edit("Enjoy! Your kitchen was updated") { old ->
        val dish = old.needDish(dishId)
        val used = dishNow(dish, servings, old.kitchen(estimates = false), time.today()).lines.filter { !it.always && !it.ingredient.optional && it.quantity != null }
        used.groupBy { it.key }.forEach { (key, lines) ->
            val have = old.have(key) ?: return@forEach
            val left = lines.fold(have.quantity) { rest, line -> rest?.let { r -> convert(checkNotNull(line.quantity), line.ingredient.unit, have.unit, foodAt(key))?.let { r - it } } } ?: return@forEach
            if (left <= 0) dao.deleteHave(have.id) else dao.put(have.copy(quantity = left))
        }
        old.meals.firstOrNull { it.recipeId == dishId && it.date == time.today().toString() && !it.cooked }?.let { dao.put(it.copy(cooked = true)) }
    }

    suspend fun deleteAll() {
        replace(KitchenData())
        deleteUnusedFiles(olderThanMillis = 0)
    }

    suspend fun deleteUnusedFiles(olderThanMillis: Long = FileVault.DAY_MILLIS) = vault.deleteUnused(read().files, olderThanMillis)

    private suspend fun replace(data: KitchenData) = database.withTransaction {
        dao.readFoods().forEach { dao.deleteFood(it.id) }
        dao.readHaves().forEach { dao.deleteHave(it.id) }
        dao.readRecipes().forEach { dao.deleteRecipe(it.id) }
        dao.readMarks().forEach { dao.deleteMark(it.id) }
        dao.readMeals().forEach { dao.deleteMeal(it.id) }
        data.foods.forEach { dao.put(it) }
        data.haves.forEach { dao.put(it) }
        data.recipes.forEach { dao.put(it) }
        data.marks.forEach { dao.put(it) }
        data.meals.forEach { dao.put(it) }
    }

    // Backup

    override val dataVersion = 1

    override suspend fun snapshot(): Snapshot {
        val data = read()
        return Snapshot(json.encodeToJsonElement(KitchenData.serializer(), data), data.files)
    }

    private class Checked(val data: KitchenData) : CheckedData {
        override val files = data.files
        override val summary = listOf(
            "Own recipes" to data.recipes.size.toString(), "Food at home" to data.haves.size.toString(),
            "Planned meals" to data.meals.size.toString(), "Pictures" to data.files.size.toString(),
        )
    }

    override fun check(data: JsonElement, version: Int): CheckedData {
        val saved = json.decodeFromJsonElement(KitchenData.serializer(), data)
        listOf(saved.foods, saved.haves, saved.recipes, saved.marks, saved.meals).forEach { rows ->
            require(rows.size <= MAX_ROWS && rows.distinctBy { it.id }.size == rows.size)
        }
        fun named(name: String) = name.isNotBlank() && name.length <= MAX_NAME
        fun amount(quantity: Long?) = quantity == null || quantity in 1..MAX_QUANTITY
        // The food list grows with updates, so an old key may have moved. It is worked out again.
        require(saved.foods.all { named(it.name) && it.key.length <= MAX_NAME * 2 && amount(it.quantity) && (it.price ?: 0) in 0..MAX_MONEY })
        require(saved.haves.all { named(it.name) && it.key.length <= MAX_NAME * 2 && amount(it.quantity) })
        require(saved.recipes.all { it.id > 0 && named(it.name) && it.servings in 1..MAX_SERVINGS && it.minutes in 0..MAX_MINUTES })
        require(saved.recipes.all { it.ingredients.size in 1..MAX_LINES && it.steps.size <= MAX_LINES && it.steps.all { step -> step.length <= MAX_STEP } })
        require(saved.recipes.flatMap { it.ingredients }.all { named(it.name) && amount(it.quantity) })
        require(saved.marks.all { (it.servings ?: 1) in 1..MAX_SERVINGS })
        require(saved.meals.all { it.id > 0 && it.servings in 1..MAX_SERVINGS })
        require(saved.files.all(FILE_NAME::matches))
        // Written the same way everywhere, because dates are compared as text.
        val dates = saved.haves.mapNotNull { it.expires } + saved.meals.map { it.date }
        require(dates.all { LocalDate.parse(it).let { day -> day in DATES && day.toString() == it } })
        val foods = saved.foods.map { row -> keyOf(row.name).let { row.copy(id = idOf(it), key = it) } }.distinctBy { it.id }
        val haves = saved.haves.map { row -> keyOf(row.name).let { row.copy(id = idOf(it), key = it) } }.distinctBy { it.id }
        return Checked(saved.copy(foods = foods, haves = haves).clean())
    }

    override suspend fun replaceAll(data: CheckedData, newNames: Map<String, String>) {
        val saved = (data as Checked).data
        replace(saved.copy(recipes = saved.recipes.map { it.copy(photo = if (it.photo.isEmpty()) "" else newNames.getValue(it.photo)) }))
    }
}
