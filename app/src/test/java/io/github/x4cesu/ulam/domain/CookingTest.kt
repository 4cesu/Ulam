package io.github.x4cesu.ulam.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CookingTest {
    private val today = LocalDate.parse("2026-12-27")
    private fun q(text: String) = checkNotNull(parseIngredient(text))
    private fun dish(vararg lines: String, servings: Int = 4) = Dish(1, "Test", servings, 30, lines.map(::q), emptyList())
    private fun kitchen(vararg have: String, days: Long? = null, avoid: Set<String> = emptySet()) = Kitchen(
        have.map(::q).associate { it.key to Stock(it.quantity, it.unit, days?.let(today::plusDays)) }, { foodAt(it)?.basic == true },
        { key -> foodAt(key)?.let { Price(it.price, 1000, it.unit, true) } }, avoid,
    )
    private fun now(dish: Dish, kitchen: Kitchen, servings: Int = dish.servings) = dishNow(dish, servings, kitchen, today)

    @Test
    fun `every recipe of the app is complete, known and priced`() {
        assertEquals((1L..STARTERS.size).map { -it }, STARTERS.map { it.id })
        assertEquals(STARTERS.size, STARTERS.distinctBy { it.name }.size)
        STARTERS.forEach { dish ->
            assertTrue(dish.name, dish.steps.size >= 4 && dish.minutes in 10..130 && dish.name.length <= 40)
            dish.ingredients.forEach { assertNotNull("${dish.name}: ${it.name}", foodAt(it.key)) }
            assertEquals(dish.name, dish.ingredients.size, dish.ingredients.distinctBy { it.key }.size)
            val now = now(dish, kitchen())
            now.lines.forEach { assertNotNull("${dish.name}: price of ${it.ingredient.name}", it.cost) }
            assertTrue("${dish.name} costs ${now.cost}", now.cost in 4_000..90_000)
        }
    }

    @Test
    fun `no two foods share a name`() {
        val names = FOODS.flatMap { food -> (food.others + food.name).map { it.lowercase() to food.name } }
        names.groupBy({ it.first }, { it.second }).forEach { (name, foods) -> assertEquals(name, 1, foods.distinct().size) }
        FOODS.forEach { food -> (food.others + food.name).forEach { assertEquals(it, food.key, keyOf(it)) } }
        assertEquals(FOODS.size, FOODS.map { idOf(it.key) }.distinct().size)
    }

    @Test
    fun `Filipino and English names are the same food`() {
        listOf("sibuyas", "Onions", "red onion", "Sibuyas na pula", "onion (large)", " ONION ").forEach { assertEquals(it, "sibuyas", keyOf(it)) }
        assertEquals("patatas", keyOf("Potatoes"))
        assertEquals("gata", keyOf("coconut milk"))
        assertNotEquals(keyOf("milk"), keyOf("coconut milk"))
        assertNotEquals("a nugget is no chicken", "manok", keyOf("chicken nuggets"))
        assertEquals(keyOf("Mushrooms"), keyOf("mushroom"))
    }

    @Test
    fun `ingredient lines are read as people type them`() {
        assertEquals(Ingredient("manok", 500_000, Measure.G), q("500g manok"))
        assertEquals(Ingredient("bigas", 1_500, Measure.CUP), q("1 1/2 cups bigas"))
        assertEquals(Ingredient("bigas", 1_500, Measure.CUP), q("1½ cups of bigas"))
        assertEquals(Ingredient("bawang", 500, Measure.PC), q("½ head bawang"))
        assertEquals(Ingredient("itlog", 2_000, Measure.PC), q("- 2 itlog"))
        assertEquals(Ingredient("patis", 1_000, Measure.TBSP, optional = true), q("1 tbsp. patis (optional)"))
        assertEquals(Ingredient("asin", null, Measure.KG), q("asin"))
        assertNull(parseIngredient("  "))
        assertNull(parseIngredient("2 packs"))
        STARTERS.flatMap { it.ingredients }.forEach { assertEquals(it, parseIngredient(lineOf(it))) }
    }

    @Test
    fun `pieces, cups and kilos can be compared`() {
        assertEquals(160_000L, convert(2_000, Measure.PC, Measure.G, foodAt("sibuyas")))
        assertEquals(30_000L, convert(1_000, Measure.TRAY, Measure.PC, foodAt("itlog")))
        assertEquals(199_000L, convert(1_000, Measure.CUP, Measure.G, foodAt("bigas"))?.let { it / 1000 * 1000 })
        assertEquals(400_000L, convert(1_000, Measure.CAN, Measure.ML, foodAt("gata")))
        assertNull(convert(1_000, Measure.BOTTLE, Measure.ML, foodAt("toyo")))
        assertNull(convert(1_000, Measure.PC, Measure.G, null))
    }

    @Test
    fun `an unknown amount is never enough, but the plate is filled`() {
        val dish = dish("500 g manok", "2 pcs sibuyas", "1 tsp asin", "1 pc luya (optional)")
        val now = now(dish, kitchen("manok", "1 kg sibuyas"))
        assertEquals(listOf(Stand.SOME, Stand.ENOUGH, Stand.ENOUGH, Stand.NONE), now.lines.map { it.state })
        assertEquals("salt and optional things are no pieces", 2 to 2, now.atHand to now.pieces.size)
        assertEquals(listOf("manok"), now.unsure.map { it.key })
        assertTrue(now.missing.isEmpty())
    }

    @Test
    fun `too little is missing, and says how much more`() {
        val now = now(dish("1 kg manok"), kitchen("300 g manok"))
        assertEquals(Stand.SHORT to 700L, now.lines.single().let { it.state to it.missing })
        assertEquals("enough for half", Stand.ENOUGH, now(dish("500 g manok"), kitchen("300 g manok"), servings = 2).lines.single().state)
    }

    @Test
    fun `amounts for more people can be measured`() {
        assertEquals(750L, scaled(500, Measure.PC, 4, 6))
        assertEquals(250L, scaled(250, Measure.PC, 4, 1))
        assertEquals(665_000L, scaled(500_000, Measure.G, 3, 4))
        assertEquals(1_000L, scaled(1_000, Measure.CUP, 4, 4))
    }

    @Test
    fun `a missing price is unknown and not zero`() {
        val now = now(dish("1 kg manok", "1 pc kakaibang gulay"), kitchen())
        assertEquals(22_000L, now.cost)
        assertEquals(listOf("kakaibang gulay"), now.unpriced.map { it.key })
    }

    @Test
    fun `food that spoils soon comes first, then the least shopping`() {
        val adobo = dish("1 kg manok").copy(name = "A")
        val torta = dish("2 itlog", "1 pc talong").copy(name = "B")
        val both = Kitchen(mapOf("itlog" to Stock(null, Measure.PC, today.plusDays(2)), "manok" to Stock(null, Measure.KG, today.plusDays(9))), { false }, { null }, emptySet())
        assertEquals(listOf("B", "A"), listOf(adobo, torta).map { now(it, both) }.sortedWith(COOK_ORDER).map { it.dish.name })
        assertEquals(listOf("A", "B"), listOf(adobo, torta).map { now(it, kitchen("1 kg manok")) }.sortedWith(COOK_ORDER).map { it.dish.name })
    }

    @Test
    fun `an avoided food is noticed under any name`() =
        assertEquals(listOf("hipon"), now(dish("200 g shrimp", "1 pc talong"), kitchen(avoid = setOf("hipon"))).avoided.map { it.key })

    @Test
    fun `one shopping list for the week adds up the same food`() {
        val adobo = dish("1 kg manok", "½ head bawang", "8 tbsp toyo", "asin")
        val tinola = dish("500 g chicken", "1 head garlic", "kakaibang gulay")
        val list = shoppingFor(listOf(adobo to 4, tinola to 4), kitchen("300 g manok", "toyo"))
        val texts = list.map { listOf(it.name, amountOf(it.quantity, it.unit, it.key), it.check) }
        assertEquals(listOf(listOf("Bawang", "2 heads", false), listOf("Manok", "1.2 kg", false), listOf("kakaibang gulay", null, false), listOf("Toyo", "120 ml", true)), texts)
        assertEquals(26_400L, list[1].cost)
    }

    @Test
    fun `food past its date is a warning, not a reason to cook`() {
        val today = java.time.LocalDate.of(2026, 12, 27)
        val dish = Dish(1, "X", 4, 5, listOf(Ingredient("Manok", 1_000, Measure.KG)), emptyList())
        fun now(date: java.time.LocalDate) = dishNow(dish, 4, Kitchen(mapOf("manok" to Stock(null, Measure.KG, date)), { false }, { null }, emptySet()), today)
        assertEquals(1 to 0, now(today.minusDays(1)).let { it.past.size to it.soon.size })
        assertEquals(0 to 1, now(today).let { it.past.size to it.soon.size })
        assertEquals(0 to 0, now(today.plusDays(4)).let { it.past.size to it.soon.size })
    }

    @Test
    fun `eggs on two lines come from the same eggs`() {
        val dish = Dish(1, "X", 4, 5, listOf(Ingredient("Itlog", 2_000, Measure.PC), Ingredient("eggs", 2_000, Measure.PC)), emptyList())
        val now = dishNow(dish, 4, Kitchen(mapOf("itlog" to Stock(2_000, Measure.PC, null)), { false }, { null }, emptySet()), java.time.LocalDate.of(2026, 12, 27))
        assertEquals(listOf(Stand.ENOUGH, Stand.SHORT), now.lines.map { it.state })
    }

    @Test
    fun `recipe wording finds the food`() {
        assertEquals("bawang" to 300L, parseIngredient("3 cloves garlic")?.let { it.key to it.quantity })
        assertEquals("bawang", parseIngredient("4 garlic cloves")?.key)
        assertEquals("asin", parseIngredient("salt to taste")?.key)
        assertEquals("manok", parseIngredient("1 kg chicken, cut into pieces")?.key)
        assertEquals("asukal" to 333L, parseIngredient("⅓ cup sugar")?.let { it.key to it.quantity })
        assertEquals("itlog na maalat", keyOf("itlog na pula"))
        assertEquals("bell pepper", keyOf("red pepper"))
    }
}
