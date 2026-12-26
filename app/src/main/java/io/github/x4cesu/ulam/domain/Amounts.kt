package io.github.x4cesu.ulam.domain

import java.math.BigDecimal
import java.math.RoundingMode

/** Units with the same [kind] can be converted. Every other unit only matches itself. */
enum class Measure(val one: String, val many: String, private val group: String? = null, val factor: Long = 1) {
    PC("pc", "pcs"), KG("kg", "kg", "weight", 1000), G("g", "g", "weight"), L("L", "L", "volume", 1000), ML("ml", "ml", "volume"),
    PACK("pack", "packs"), BOTTLE("bottle", "bottles"), CAN("can", "cans"), TRAY("tray", "trays"), TALI("tali", "tali"), SACK("sack", "sacks"),
    CUP("cup", "cups", "volume", 240), TBSP("tbsp", "tbsp", "volume", 15), TSP("tsp", "tsp", "volume", 5);

    val kind: String get() = group ?: name

    /** Prices are shown per this unit, so 250 g and 1 kg can be compared. */
    val compareIn: Measure get() = when (this) { G -> KG; ML -> L; else -> this }

    /** A sensible first amount, in thousandths. */
    val usual: Long get() = if (this == G || this == ML) 500_000 else 1_000
}

enum class Aisle(val label: String) {
    PRODUCE("Vegetables and fruit"), MEAT("Meat and fish"), DAIRY("Eggs and dairy"), DRY("Rice and dry goods"),
    SAUCES("Sauces and cans"), BREAD("Bread and snacks"), DRINKS("Drinks"), HOME("Cleaning and home"), OTHER("Other"),
}

/** Quantities are whole thousandths and money is whole centavos, so nothing is lost to rounding. */
const val MAX_QUANTITY = 10_000_000L
const val MAX_MONEY = 1_000_000_000L

private val NUMBER = Regex("""\d{1,9}([.,]\d{1,3})?""")
private val FRACTION = Regex("""(?:(\d{1,4}) )?(\d{1,3})/(\d{1,3})""")
private val MONEY = Regex("""\d{1,9}(\.\d{1,2})?""")

/** 1,000 and 12,500.50, but not 0,250 or 85,50. */
private val THOUSANDS = Regex("""[1-9]\d{0,2}(,\d{3})+(\.\d+)?""")

private fun withoutThousands(text: String) = if (THOUSANDS.matches(text)) text.replace(",", "") else text

/** Reads 2, 0.5, 1/2 and 1 1/2. Null when it is not a usable amount. */
fun parseQuantity(text: String): Long? {
    val clean = withoutThousands(text.trim())
    val value = if (NUMBER.matches(clean)) {
        BigDecimal(clean.replace(',', '.'))
    } else {
        val (whole, top, bottom) = FRACTION.matchEntire(clean)?.destructured ?: return null
        if (bottom.toInt() == 0) return null
        BigDecimal(whole.ifEmpty { "0" }) + BigDecimal(top).divide(BigDecimal(bottom), 3, RoundingMode.HALF_UP)
    }
    return value.movePointRight(3).toLong().takeIf { it in 1..MAX_QUANTITY }
}

fun parseMoney(text: String): Long? {
    val clean = withoutThousands(text.trim())
    if (!MONEY.matches(clean)) return null
    return BigDecimal(clean).movePointRight(2).toLong().takeIf { it <= MAX_MONEY }
}

fun numberText(quantity: Long): String = BigDecimal(quantity).movePointLeft(3).stripTrailingZeros().toPlainString()

fun amountText(quantity: Long, unit: Measure): String {
    val part = when (quantity % 1000) { 250L -> "¼"; 500L -> "½"; 750L -> "¾"; else -> null }
    val number = if (part == null) numberText(quantity) else (quantity / 1000).takeIf { it > 0 }?.toString().orEmpty() + part
    return "$number ${if (quantity <= 1000) unit.one else unit.many}"
}

fun moneyText(centavos: Long, symbol: String): String =
    symbol + "%,d".format(java.util.Locale.US, centavos / 100) + if (centavos % 100 == 0L) "" else ".%02d".format(java.util.Locale.US, centavos % 100)

/** For a text field: no symbol and no commas. */
fun plainMoney(centavos: Long): String = moneyText(centavos, "").replace(",", "")
