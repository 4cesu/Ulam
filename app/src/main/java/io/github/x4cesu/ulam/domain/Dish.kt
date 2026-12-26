package io.github.x4cesu.ulam.domain

import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.serialization.Serializable

const val MAX_SERVINGS = 50
const val MAX_LINES = 40

/** [quantity] is in thousandths. Null means "to taste". */
@Serializable
data class Ingredient(val name: String, val quantity: Long?, val unit: Measure, val optional: Boolean = false) {
    val key: String by lazy { keyOf(name) }
}

/** A recipe from the app has an [id] below zero. */
data class Dish(
    val id: Long, val name: String, val servings: Int, val minutes: Int, val ingredients: List<Ingredient>, val steps: List<String>, val photo: String = "",
    val favourite: Boolean = false, val hidden: Boolean = false, val chosenServings: Int? = null,
) {
    val isOwn get() = id > 0
}

/** For another number of people, rounded to amounts a kitchen can measure. */
fun scaled(quantity: Long, unit: Measure, from: Int, to: Int): Long {
    if (from == to) return quantity
    val exact = quantity * to / from.toDouble()
    val step = when (unit) {
        Measure.G, Measure.ML -> if (exact >= 50_000) 5_000L else 1_000L
        Measure.KG, Measure.L -> 50L
        else -> 250L
    }
    return (Math.round(exact / step) * step).coerceIn(step, MAX_QUANTITY)
}

/** What [wanted] costs when [quantity] costs [amount]. */
fun costOf(amount: Long, quantity: Long, unit: Measure, wanted: Long, wantedUnit: Measure, food: Food?): Long? {
    val inUnit = convert(wanted, wantedUnit, unit, food) ?: return null
    return BigDecimal(amount).multiply(BigDecimal(inUnit)).divide(BigDecimal(quantity), 0, RoundingMode.HALF_UP).min(BigDecimal(MAX_MONEY)).toLong()
}

private val PARTS = mapOf('¼' to ".25", '½' to ".5", '¾' to ".75", '⅓' to ".333", '⅔' to ".667")
private val AMOUNT = Regex("""^(\d+ \d+/\d+|\d+/\d+|\d+(?:[.,]\d+)*)\s*(.*)$""")
private val UNIT_WORDS: Map<String, Measure> = Measure.entries.flatMap { listOf(it.one.lowercase() to it, it.many.lowercase() to it) }.toMap() + mapOf(
    "kilo" to Measure.KG, "kilos" to Measure.KG, "gram" to Measure.G, "grams" to Measure.G, "liter" to Measure.L, "liters" to Measure.L, "litre" to Measure.L,
    "piece" to Measure.PC, "pieces" to Measure.PC, "pirasong" to Measure.PC, "head" to Measure.PC, "heads" to Measure.PC, "thumb" to Measure.PC, "thumbs" to Measure.PC,
    "tablespoon" to Measure.TBSP, "tablespoons" to Measure.TBSP, "kutsara" to Measure.TBSP, "kutsarang" to Measure.TBSP,
    "teaspoon" to Measure.TSP, "teaspoons" to Measure.TSP, "kutsarita" to Measure.TSP, "kutsaritang" to Measure.TSP,
    "tasa" to Measure.CUP, "tasang" to Measure.CUP, "lata" to Measure.CAN, "latang" to Measure.CAN, "bundle" to Measure.TALI, "bundles" to Measure.TALI, "bunch" to Measure.TALI,
)
private val TO_TASTE = Regex("""\s*\(?\b(to taste|as needed)\)?\s*$""", RegexOption.IGNORE_CASE)
private val CLOVES = Regex("""^cloves? (?:of )?(.+)$|^(.+) cloves?$""", RegexOption.IGNORE_CASE)
private const val CLOVES_IN_HEAD = 10

/** "chicken, cut into pieces" is still chicken. */
private fun foodIn(text: String) = text.substringBefore(',').replace(TO_TASTE, "").trim()

private val OPTIONAL = Regex("""[(,]?\s*optional\s*\)?\s*$""", RegexOption.IGNORE_CASE)

/** Reads one line such as "500 g manok", "1 1/2 cups bigas", "2 itlog" or "asin". Null when there is no name. */
fun parseIngredient(line: String): Ingredient? {
    val optional = OPTIONAL.containsMatchIn(line)
    var text = line.replace(OPTIONAL, "").trim().trimStart('-', '•', '*').trim().replace(Regex("\\s+"), " ")
    PARTS.forEach { (sign, part) -> text = text.replace(Regex("""(\d*) ?$sign""")) { it.groupValues[1].ifEmpty { "0" } + part + " " } }
    val match = AMOUNT.find(text.replace(Regex("\\s+"), " "))
    val quantity = match?.let { parseQuantity(it.groupValues[1]) }
    if (match == null || quantity == null) return foodIn(text).takeIf { it.isNotEmpty() }?.let { Ingredient(it, null, foodAt(keyOf(it))?.unit ?: Measure.PC, optional) }
    val rest = match.groupValues[2]
    val unit = UNIT_WORDS[rest.substringBefore(' ').trimEnd('.').lowercase()]
    val name = (if (unit == null) rest else rest.substringAfter(' ', "").removePrefix("of ")).let(::foodIn)
    val clove = CLOVES.find(name)?.takeIf { unit == null }?.let { it.groupValues[1] + it.groupValues[2] }
    // Garlic is counted in heads.
    if (clove != null && foodAt(keyOf(clove))?.piece == "head") return Ingredient(clove, (quantity / CLOVES_IN_HEAD).coerceAtLeast(1), Measure.PC, optional)
    // "2 pack" alone names nothing.
    return if (name.isEmpty()) null else Ingredient(name, quantity, unit ?: Measure.PC, optional)
}

/** The other way around, for changing a recipe. */
fun lineOf(ingredient: Ingredient): String {
    val amount = ingredient.quantity?.let { "${numberText(it)} ${if (it <= 1000) ingredient.unit.one else ingredient.unit.many} " }.orEmpty()
    return amount + ingredient.name + if (ingredient.optional) " (optional)" else ""
}
