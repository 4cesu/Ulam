package io.github.x4cesu.ulam.data

import io.github.x4cesu.ulam.domain.*
import io.github.x4cesu.ulam.kit.MAX_NAME
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** How the grocery app Palengke describes an item. Both apps must agree on this. */
@Serializable
data class PantryItem(val name: String, val quantity: Long, val unit: String, val expires: String? = null)

const val PALENGKE = "io.github.x4cesu.palengke"
const val SHARE_PANTRY = "io.github.x4cesu.palengke.SHARE_PANTRY"
const val ADD_ITEMS = "io.github.x4cesu.palengke.ADD_ITEMS"
const val LINK_ITEMS = "items"
private const val MAX_ITEMS = 500
private const val MAX_TEXT = 200_000
private val ITEMS = ListSerializer(PantryItem.serializer())
private val reader = Json { ignoreUnknownKeys = true }

/** Null when the answer cannot be used. It comes from another app, so nothing is trusted. */
fun readPantry(text: String?): Pair<List<Ingredient>, List<String?>>? {
    if (text == null || text.length > MAX_TEXT) return null
    val items = try {
        reader.decodeFromString(ITEMS, text)
    } catch (_: IllegalArgumentException) {
        return null
    }
    val good = items.take(MAX_ITEMS).mapNotNull { item ->
        val unit = Measure.entries.firstOrNull { it.name == item.unit }
        if (unit == null || item.name.isBlank() || item.name.length > MAX_NAME || item.quantity !in 1..MAX_QUANTITY) null else Ingredient(item.name, item.quantity, unit) to dateIn(item.expires)
    }
    return if (good.isEmpty()) null else good.map { it.first } to good.map { it.second }
}

private fun dateIn(text: String?): String? = try {
    text?.let(LocalDate::parse)?.takeIf { it in DATES }?.toString()
} catch (_: DateTimeParseException) {
    null
}

/** Palengke needs an amount, so an unknown one becomes one. */
fun writeWanted(items: List<Buy>): String = Json.encodeToString(ITEMS, items.filter { !it.check }.take(MAX_ITEMS).map { item ->
    val unit = if (item.quantity == null) foodAt(item.key)?.unit ?: Measure.PC else item.unit
    PantryItem(item.name.take(MAX_NAME), item.quantity ?: 1000, unit.name)
})
