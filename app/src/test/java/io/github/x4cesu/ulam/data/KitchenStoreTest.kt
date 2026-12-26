package io.github.x4cesu.ulam.data

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.x4cesu.ulam.FakeSecrets
import io.github.x4cesu.ulam.domain.*
import io.github.x4cesu.ulam.kit.*
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class KitchenStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clock = object : TimeSource {
        override fun now(): Instant = Instant.parse("2026-12-27T04:00:00Z")
        override fun zone(): ZoneId = ZoneId.of("Asia/Manila")
    }
    private val database = Room.inMemoryDatabaseBuilder(context, KitchenDatabase::class.java).allowMainThreadQueries().build()
    private val vault by lazy { PlainVault(File(folder.root, "files")) }
    private val store by lazy { KitchenStore(database, vault, clock) }
    private val egg = RecipeRow(name = "Egg", servings = 2, minutes = 5, ingredients = listOf(Ingredient("Itlog", 2_000, Measure.PC), Ingredient("Toyo", 1_000, Measure.TBSP)), steps = listOf("Fry"))

    @After
    fun close() = database.close()

    private fun amounts() = runBlocking { store.read().haves.associate { it.key to it.quantity } }

    private suspend fun refused(block: suspend () -> Unit): String {
        try {
            block()
        } catch (e: AppException) {
            return e.message.orEmpty()
        }
        fail("Should be refused")
        return ""
    }

    @Test
    fun `typed foods are added once under one name`() = runBlocking {
        store.addFoods("Onions, 500 g chicken\n2 itlog")
        val undo = store.addFoods("sibuyas")
        assertEquals(listOf("Itlog", "Manok", "Sibuyas"), store.read().haves.map { it.name })
        assertEquals(mapOf("sibuyas" to null, "manok" to 500_000L, "itlog" to 2_000L), amounts())
        undo.run()
        assertEquals("it was there before", 3, store.read().haves.size)
        assertTrue(refused { store.addFoods(" , ") }.contains("Type"))
    }

    @Test
    fun `cooking takes out what was used, and undo brings it back`() = runBlocking {
        val id = store.saveRecipe(egg).first
        store.addFoods("3 itlog, toyo")
        store.saveMeal(MealRow(date = "2026-12-27", meal = Meal.LUNCH, recipeId = id, servings = 2))
        val undo = store.cooked(id, 2)
        assertEquals(mapOf("itlog" to 1_000L, "toyo" to null), amounts())
        assertTrue(store.read().meals.single().cooked)
        undo.run()
        assertEquals(3_000L, amounts()["itlog"])
        store.cooked(id, 4)
        assertEquals("used up", setOf("toyo"), amounts().keys)
    }

    @Test
    fun `a new copy of the pantry replaces the old copy but not what was typed here`() = runBlocking {
        store.addFoods("malunggay")
        store.importPantry(listOf(Ingredient("Itlog", 1_000, Measure.TRAY), Ingredient("Eggs", 6_000, Measure.PC), Ingredient("Toyo", 1_000, Measure.BOTTLE), Ingredient("soy sauce", 100_000, Measure.ML)), listOf("2027-01-10", "2027-01-05", null, null))
        assertEquals(mapOf("malunggay" to null, "itlog" to 1_200L, "toyo" to null), amounts())
        assertEquals("2027-01-05", store.read().have("itlog")?.expires)
        store.importPantry(listOf(Ingredient("Bigas", 5_000, Measure.KG)), listOf(null))
        assertEquals(setOf("malunggay", "bigas"), amounts().keys)
    }

    @Test
    fun `what was bought is added to what is there`() = runBlocking {
        store.addFoods("300 g manok, toyo")
        store.bought(listOf(Buy("manok", "Manok", 1_000, Measure.KG, null, false), Buy("toyo", "Toyo", 120_000, Measure.ML, null, false), Buy("okra", "Okra", 8_000, Measure.PC, null, false), Buy("suka", "Suka", 1, Measure.L, null, true)))
        assertEquals(mapOf("manok" to 1_300_000L, "toyo" to null, "okra" to 8_000L), amounts())
    }

    @Test
    fun `a food keeps only what differs from the app's own answer`() = runBlocking {
        val id = idOf("asin")
        store.saveFood(FoodRow(id, "asin", "Asin"), null)
        assertTrue(store.read().foods.isEmpty())
        store.saveFood(FoodRow(id, "asin", "Asin", always = false, price = 2_500, quantity = 500_000, unit = Measure.G), HaveRow(id, "asin", "Asin", 100_000, Measure.G))
        val kitchen = store.read().kitchen(estimates = true)
        assertEquals(false, kitchen.always("asin"))
        assertEquals(2_500L to false, kitchen.price("asin")?.let { it.amount to it.estimated })
        assertEquals(true, kitchen.price("manok")?.estimated)
        assertNull("no pesos in another currency", store.read().kitchen(estimates = false).price("manok"))
    }

    @Test
    fun `a deleted recipe takes its plans and marks along`() = runBlocking {
        val id = store.saveRecipe(egg).first
        store.setFavourite(id, true)
        store.setHidden(-1, true)
        store.saveMeal(MealRow(date = "2026-12-28", meal = Meal.LUNCH, recipeId = id, servings = 2))
        val before = store.read()
        val undo = store.deleteRecipe(id)
        assertEquals(listOf(-1L), store.read().marks.map { it.id })
        assertTrue(store.read().meals.isEmpty())
        undo.run()
        assertEquals(before, store.read())
        assertEquals(STARTERS.size + 1, before.dishes.size)
        assertEquals(true to true, before.dish(id)?.favourite to before.dish(-1)?.hidden)
        assertTrue(refused { store.saveRecipe(egg.copy(ingredients = emptyList())) }.contains("ingredient"))
    }

    @Test
    fun `a backup with a picture comes back the same`() = runBlocking {
        val id = store.saveRecipe(egg.copy(photo = vault.add(byteArrayOf(1, 2, 3)))).first
        store.addFoods("3 itlog")
        store.setServings(-3, 6)
        store.saveMeal(MealRow(date = "2026-12-28", meal = Meal.SNACK, recipeId = -3, servings = 6))
        val settings = SettingsRepository(PreferenceDataStoreFactory.create { File(folder.root, "s.preferences_pb") })
        settings.update { it.copy(started = true) }
        val backups = Backups(context, store, settings, clock, FakeSecrets())
        val file = File(folder.root, "x.ulam")
        backups.save(Uri.fromFile(file), "secret")
        val before = store.read()
        store.deleteAll()
        assertTrue(vault.names().isEmpty())
        assertTrue(backups.pick(Uri.fromFile(file)))
        backups.restore(backups.openPicked("secret"))
        val after = store.read()
        assertEquals(before.copy(recipes = emptyList()), after.copy(recipes = emptyList()))
        assertEquals(id, after.recipes.single().id)
        assertArrayEquals(byteArrayOf(1, 2, 3), vault.read(after.recipes.single().photo))
    }

    @Test
    fun `a backup with impossible data is refused`() = runBlocking {
        store.saveRecipe(egg)
        store.addFoods("3 itlog")
        store.saveMeal(MealRow(date = "2026-12-28", meal = Meal.SNACK, recipeId = -3, servings = 6))
        val good = store.read()
        fun check(data: KitchenData) = store.check(Json.encodeToJsonElement(KitchenData.serializer(), data), 1)
        check(good)
        val recipe = good.recipes.single()
        listOf(
            good.copy(recipes = listOf(recipe.copy(photo = "../../databases/kitchen.db"))),
            good.copy(recipes = listOf(recipe.copy(id = -5))),
            good.copy(recipes = listOf(recipe.copy(ingredients = emptyList()))),
            good.copy(recipes = listOf(recipe.copy(ingredients = listOf(Ingredient("X", -1, Measure.PC))))),
            good.copy(haves = good.haves.map { it.copy(quantity = 0) }),
            good.copy(haves = good.haves.map { it.copy(expires = "someday") }),
            good.copy(meals = good.meals.map { it.copy(servings = 0) }),
            good.copy(meals = good.meals + good.meals),
        ).forEach { bad -> assertThrows(bad.toString(), IllegalArgumentException::class.java) { try { check(bad) } catch (e: java.time.DateTimeException) { throw IllegalArgumentException(e) } } }
    }

    @Test
    fun `Palengke's list is read with care, and written the way it expects`() {
        val text = """[{"name":"Itlog","quantity":1000,"unit":"TRAY","expires":"2027-01-10"},{"name":"X","quantity":0,"unit":"PC"},{"name":"Y","quantity":5,"unit":"BARREL"},{"name":"Gatas","quantity":1000,"unit":"L","expires":"x","new":1}]"""
        assertEquals(listOf("Itlog", "Gatas") to listOf("2027-01-10", null), readPantry(text)?.let { (items, dates) -> items.map { it.name } to dates })
        listOf(null, "", "{}", "[]", "[1]", "[" + " ".repeat(300_000) + "]").forEach { assertNull(readPantry(it)) }
        val wanted = writeWanted(listOf(Buy("manok", "Manok", 1_200, Measure.KG, 5, false), Buy("asin", "Asin", null, Measure.PC, null, false), Buy("toyo", "Toyo", null, Measure.ML, null, true)))
        assertEquals("""[{"name":"Manok","quantity":1200,"unit":"KG"},{"name":"Asin","quantity":1000,"unit":"KG"}]""", wanted)
        // Palengke knows no spoons or cups.
        val units = STARTERS.flatMap { shoppingFor(listOf(it to 4), KitchenData().kitchen(true)) }.map { it.unit }.toSet()
        assertTrue(units.toString(), units.none { it in setOf(Measure.CUP, Measure.TBSP, Measure.TSP) })
    }

    @Test
    fun `typed again, a food keeps its amount and its date`() = runBlocking {
        store.addFoods("1,5 kg manok, 1,000 g bigas,2 itlog")
        assertEquals(mapOf("manok" to 1_500L, "bigas" to 1_000_000L, "itlog" to 2_000L), amounts())
        val egg = checkNotNull(store.read().have("itlog"))
        store.saveFood(FoodRow(egg.id, "itlog", "Itlog"), egg.copy(expires = "2026-12-30"))
        store.addFoods("eggs")
        assertEquals(2_000L to "2026-12-30", store.read().have("itlog")?.let { it.quantity to it.expires })
        store.addFoods("6 eggs")
        assertEquals(6_000L to "2026-12-30", store.read().have("itlog")?.let { it.quantity to it.expires })
        store.saveFood(FoodRow(egg.id, "itlog", "Itlog"), egg.copy(expires = "2026-12-01"))
        store.bought(listOf(Buy("itlog", "Itlog", 4_000, Measure.PC, null, false)))
        assertEquals("the old date is not for new eggs", 6_000L to null, store.read().have("itlog")?.let { it.quantity to it.expires })
    }

    @Test
    fun `one food bought in two units is not lost, and optional food stays when cooking`() = runBlocking {
        store.bought(listOf(Buy("manok", "Manok", 1_000, Measure.KG, null, false), Buy("manok", "Manok", 500_000, Measure.G, null, false)))
        assertEquals(1_500L, amounts()["manok"])
        store.addFoods("2 itlog, 200 g giniling")
        val id = store.saveRecipe(egg.copy(ingredients = listOf(Ingredient("Itlog", 1_000, Measure.PC), Ingredient("Giniling", 100_000, Measure.G, optional = true)))).first
        store.cooked(id, 2)
        assertEquals(1_000L to 200_000L, amounts()["itlog"] to amounts()["giniling"])
    }

    @Test
    fun `Palengke never gets a unit it does not know`() {
        val dish = Dish(1, "X", 4, 5, listOf(Ingredient("hipon", 1_000, Measure.CUP), Ingredient("something new", 2_000, Measure.TBSP), Ingredient("kangkong", 1_000, Measure.CUP), Ingredient("tausi", 45_000, Measure.ML)), emptyList())
        val units = shoppingFor(listOf(dish to 4), KitchenData().kitchen(true)).associate { it.name to it.unit }
        assertEquals(mapOf("Hipon" to Measure.G, "something new" to Measure.ML, "Kangkong" to Measure.TALI, "Tausi" to Measure.CAN), units)
    }
}
