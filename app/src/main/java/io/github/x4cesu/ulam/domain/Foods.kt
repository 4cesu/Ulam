package io.github.x4cesu.ulam.domain

import java.text.Normalizer

/**
 * A food the app knows. [price] is a rough price in centavos for one [unit] in the Philippines.
 * [grams] is what one piece, bundle, pack or can weighs, and [density] what 1 ml weighs.
 */
class Food(
    val name: String, val others: List<String>, val aisle: Aisle, val price: Long, val unit: Measure,
    val grams: Double?, val density: Double?, val piece: String?, val basic: Boolean,
) {
    val key = name.lowercase()
    val english: String? get() = others.firstOrNull()
    /** The unit that [grams] belongs to. */
    val each: Measure get() = if (unit == Measure.KG || unit == Measure.L) Measure.PC else unit
}

// Name | other names, the English one first | pesos/unit | grams of one | grams of 1 ml | name of one piece. A star marks what most kitchens always have.
private val TABLE: Map<Aisle, String> = mapOf(
    Aisle.PRODUCE to """
        Sibuyas|onion|160/KG|80
        Bawang|garlic|160/KG|40||head
        Luya|ginger|180/KG|30||thumb
        Kamatis|tomato|100/KG|80
        Talong|eggplant,aubergine|100/KG|120
        Kalabasa|squash,pumpkin|60/KG|1200
        Ampalaya|bitter melon,bitter gourd|120/KG|200
        Repolyo|cabbage|90/KG|900
        Patatas|potato|120/KG|130
        Carrots|carrot,karot|110/KG|100
        Sayote|chayote|50/KG|300
        Papaya|green papaya,hilaw na papaya|50/KG|800
        Labanos|radish,daikon|80/KG|200
        Gabi|taro|100/KG|150
        Okra|lady finger|100/KG|12
        Baguio beans|green beans|140/KG|6
        Bell pepper|red pepper,green pepper,atsal|250/KG|100
        Siling haba|green chili,finger chili|200/KG|10
        Siling labuyo|chili,bird's eye chili,sili|300/KG|2
        Calamansi|calamondin,kalamansi|100/KG|12
        Saba|plantain,saging na saba|80/KG|90
        Sitaw|string beans,long beans|30/TALI|250
        Kangkong|water spinach|20/TALI|200
        Pechay|bok choy,pak choi|30/TALI|250
        Malunggay|moringa,malunggay leaves|15/TALI|60
        Dahon ng sibuyas|spring onion,green onion,onion leek,scallion|30/TALI|100
        Puso ng saging|banana blossom,banana heart|50/PC|400
    """,
    Aisle.MEAT to """
        Manok|chicken|220/KG|
        Baboy|pork,pork belly,liempo,pork shoulder,kasim|380/KG|
        Giniling|ground pork,giniling na baboy,minced pork|360/KG|
        Baka|beef|480/KG|
        Atay|liver,chicken liver,pork liver|200/KG|
        Bangus|milkfish|220/KG|400
        Tilapia|tilapia fish|160/KG|300
        Galunggong|round scad,gg|240/KG|100
        Hipon|shrimp,prawn|450/KG|15
        Pusit|squid|400/KG|80
        Tahong|mussel|120/KG|15
        Hotdog|sausage|100/PACK|500
        Tokwa|tofu|15/PC|150
    """,
    Aisle.DAIRY to """
        Itlog|egg|9/PC|55
        Itlog na maalat|salted egg,itlog na pula,red egg,salted duck egg|18/PC|60
        Gatas|milk,fresh milk|100/L||1.03
        Evap|evaporated milk,evaporada|40/CAN|370|1.07
        Keso|cheese|60/PACK|165
        Mantikilya|butter,margarine|70/PACK|200|0.95
    """,
    Aisle.DRY to """
        Bigas|rice,uncooked rice|50/KG||0.83
        Kanin|cooked rice,leftover rice|40/KG||0.8
        Malagkit|glutinous rice,sticky rice|90/KG||0.83
        Monggo|mung bean,munggo|120/KG||0.85
        Bihon|rice noodle,rice vermicelli|50/PACK|500
        Pancit canton|egg noodle,canton noodle,flour stick|50/PACK|250
        Misua|wheat vermicelli,miswa|25/PACK|160
        Macaroni|elbow macaroni|50/PACK|400
        Spaghetti|spaghetti noodle,pasta|80/PACK|900
        Harina|flour,all-purpose flour|60/KG||0.55
        Cornstarch|gawgaw,corn starch|70/KG||0.55
        Asukal|sugar,brown sugar|85/KG||0.85
        Tableya|cocoa tablet,cacao tablet,tablea|10/PC|10
        Lumpia wrapper|spring roll wrapper|40/PACK|250
        Tinapay|bread,loaf bread|80/PACK|500
        Asin|salt|30/KG||1.2||*
        Paminta|pepper,black pepper,peppercorn,ground pepper|900/KG||0.5||*
        Dahon ng laurel|bay leaf,laurel,bay leaves|2/PC|1|||*
        Chicken cube|broth cube,bouillon cube|8/PC|10
        Sinigang mix|tamarind mix,tamarind soup mix,sampalok mix|25/PACK|40
        Atsuete|annatto,annatto powder,achuete|15/PACK|10|0.6
    """,
    Aisle.SAUCES to """
        Toyo|soy sauce|60/L||1.1
        Suka|vinegar,cane vinegar|50/L||1
        Patis|fish sauce|70/L||1.2
        Mantika|cooking oil,oil,vegetable oil|120/L||0.92||*
        Oyster sauce|oyster flavored sauce|150/L||1.25
        Ketchup|banana ketchup,catsup|90/L||1.1
        Bagoong alamang|shrimp paste,bagoong,alamang|200/KG||1.1
        Tomato sauce|tomato sauce pouch|30/PACK|250|1.05
        Gata|coconut milk,coconut cream,kakang gata|60/CAN|400|1
        Liver spread|liver pate|35/CAN|85|1.05
        Peanut butter|peanut spread|300/KG||1.08
        Sardinas|sardine,canned sardine|25/CAN|155
        Corned beef|carne norte|45/CAN|175
        Tuna|canned tuna|35/CAN|155
        Tausi|salted black bean,fermented black bean|35/CAN|180|1
        Pinya|pineapple,pineapple chunk,pineapple tidbit|60/CAN|430|1
    """,
    Aisle.DRINKS to """
        Tubig|water|0/L||1||*
    """,
)

val FOODS: List<Food> = TABLE.flatMap { (aisle, text) ->
    text.trimIndent().trim().lines().map { line ->
        val part = line.split('|')
        fun at(index: Int) = part.getOrNull(index)?.ifEmpty { null }
        val (pesos, unit) = part[2].split('/')
        Food(part[0], part[1].split(','), aisle, pesos.toLong() * 100, Measure.valueOf(unit), at(3)?.toDouble(), at(4)?.toDouble(), at(5)?.takeIf { it != "*" }, part.last() == "*")
    }
}

/** Words that do not change which food is meant. */
private val EXTRA_WORDS = setOf(
    "fresh", "large", "medium", "small", "big", "native", "ripe", "chopped", "sliced", "minced", "diced", "whole", "red", "white", "frozen",
    "na", "pula", "pulang", "puti", "puting", "malaki", "malaking", "maliit", "sariwa", "sariwang", "hiwa",
)
private val MARKS = Regex("\\p{M}+")
private val NOT_WORDS = Regex("[^\\p{L}\\p{N}'-]+")

private fun plain(name: String) = Normalizer.normalize(name.substringBefore('('), Normalizer.Form.NFD).replace(MARKS, "").lowercase().replace(NOT_WORDS, " ").trim()
private fun single(text: String) = when {
    text.length < 4 || text.endsWith("ss") || text.endsWith("us") -> text
    text.endsWith("oes") -> text.dropLast(2)
    text.endsWith("ies") -> text.dropLast(3) + "y"
    else -> text.removeSuffix("s")
}

private val BY_NAME: Map<String, Food> = FOODS.flatMap { food -> (food.others + food.name).flatMap { listOf(plain(it), single(plain(it))) }.map { it to food } }.toMap()
private val BY_KEY = FOODS.associateBy { it.key }

fun foodAt(key: String): Food? = BY_KEY[key]

/** The same for "Sibuyas", "onions" and "red onion". An unknown food gets a key of its own. */
fun keyOf(name: String): String {
    val full = plain(name).ifEmpty { name.trim().lowercase() }
    val short = full.split(' ').filter { it !in EXTRA_WORDS }.joinToString(" ").ifEmpty { full }
    return (listOf(full, single(full), short, single(short)).firstNotNullOfOrNull(BY_NAME::get))?.key ?: single(short)
}

/** Lets a page be opened for a food, whose key is text. */
fun idOf(key: String): Long = key.fold(7L) { sum, letter -> (sum * 31 + letter.code) and 0xFFFFFFFFFFFFL } + 1

private const val TRAY_PIECES = 30
/** Cut vegetables or meat in a cup, roughly. */
private const val CUT_DENSITY = 0.6

private fun grams(quantity: Long, unit: Measure, food: Food): Double? = when (unit.kind) {
    "weight" -> quantity.toDouble() * unit.factor
    "volume" -> quantity * unit.factor * (food.density ?: CUT_DENSITY)
    else -> when {
        unit == food.each -> food.grams?.let { quantity * it }
        unit == Measure.TRAY && food.each == Measure.PC -> food.grams?.let { quantity * it * TRAY_PIECES }
        else -> null
    }
}

/** Null when the units cannot be compared, such as a bottle and a cup. */
fun convert(quantity: Long, from: Measure, to: Measure, food: Food?): Long? {
    if (from == to) return quantity
    val result = if (from.kind == to.kind) quantity.toDouble() * from.factor / to.factor else {
        if (food == null) return null
        (grams(quantity, from, food) ?: return null) / (grams(1, to, food) ?: return null)
    }
    return Math.round(result).takeIf { it <= MAX_QUANTITY * 1000 }
}

/** "½ head" for garlic, "2 pcs" for others. Null means that the amount is not known. */
fun amountOf(quantity: Long?, unit: Measure, key: String): String? {
    if (quantity == null) return null
    val piece = foodAt(key)?.piece
    val text = amountText(quantity, unit)
    if (unit != Measure.PC || piece == null) return text
    return text.substringBeforeLast(' ') + " " + if (quantity <= 1000) piece else piece + "s"
}
