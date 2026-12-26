package io.github.x4cesu.ulam

import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
abstract class ScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    protected val kitchen get() = rule.activity.container.kitchen
    protected fun data() = runBlocking { kitchen.read() }

    protected fun waitFor(text: String) = try {
        rule.waitUntilAtLeastOneExists(hasText(text, substring = true), 10_000)
    } catch (e: ComposeTimeoutException) {
        val shown = rule.onAllNodes(hasText("", substring = true)).fetchSemanticsNodes().map { node -> node.config.filter { it.key.name in setOf("Text", "EditableText") }.map { it.value } }
        throw AssertionError("\"$text\" is missing. Shown: $shown", e)
    }

    protected fun tap(text: String) {
        val button = (hasText(text) or hasContentDescription(text)) and hasClickAction()
        rule.waitUntilAtLeastOneExists(button, 10_000)
        rule.onAllNodes(button).onFirst().apply { runCatching { performScrollTo() } }.performClick()
    }

    /** The button in the form, not the title or the tab behind it. */
    protected fun tapLast(text: String) {
        rule.onAllNodes(hasText(text) and hasClickAction()).onLast().performScrollTo().performClick()
        rule.waitForIdle()
    }

    protected fun type(label: String, text: String) {
        val field = hasSetTextAction() and hasText(label, substring = true)
        rule.waitUntilAtLeastOneExists(field, 10_000)
        rule.onAllNodes(field).onFirst().performScrollTo().performTextInput(text)
        rule.waitForIdle()
    }

    protected fun start() {
        tap("Start")
        waitFor("Tap what you have at home")
    }

    protected fun turn(qualifiers: String) {
        RuntimeEnvironment.setQualifiers(qualifiers)
        rule.activityRule.scenario.onActivity { it.onConfigurationChanged(it.applicationContext.resources.configuration) }
        rule.waitForIdle()
    }

    protected fun add(foods: String) = runBlocking { kitchen.addFoods(foods) }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36], qualifiers = "w360dp-h700dp")
class PhoneTest : ScreenTest() {
    @Test
    fun `the AI fills in a recipe, which is kept only on save`() {
        start()
        val app = rule.activity.application as TestUlamApplication
        val answer = { text: String -> 200 to """{"choices":[{"message":{"content":"$text"}}]}""" }
        app.aiAnswers += 200 to """{"data":[{"id":"gemini-9-flash-lite"}]}"""
        app.aiAnswers += answer("OK")
        app.aiAnswers += answer("""Here: {\"name\":\"Tortang gulay\",\"servings\":3,\"minutes\":\"20 min\",\"ingredients\":[\"3 pcs Itlog\",\"Asin\"],\"steps\":[\"1. Beat the eggs.\",\"Fry until cooked through.\"]}""")
        tap("Recipes")
        tap("Ask AI for a recipe")
        tap("Add a key")
        tap("Add a key")
        type("API key", "abc")
        tap("Test and save")
        waitFor("Ready, asked first")
        tap("Back")
        tap("Ask")
        waitFor("An AI wrote this")
        assertEquals(0, data().recipes.size)
        tap("Save recipe")
        rule.waitUntil(10_000) { data().recipes.size == 1 }
        val saved = data().recipes.single()
        assertEquals("Tortang gulay" to 3, saved.name to saved.servings)
        assertEquals(20 to listOf("Beat the eggs.", "Fry until cooked through."), saved.minutes to saved.steps)
        waitFor("Tortang gulay")
    }

    @Test
    fun `food at home finds a dish, which is cooked`() {
        start()
        tap("Add food")
        type("Add food, such as", "4 eggs, 5 kamatis, 1 sibuyas")
        tapLast("Add")
        waitFor("You have")
        rule.waitUntil(10_000) { data().haves.size == 3 }
        tap("Back")
        waitFor("Ready to cook")
        tap("Ginisang itlog at kamatis")
        waitFor("You have it")
        tap("Cook now")
        tap("I cooked this")
        rule.waitUntil(10_000) { data().haves.size == 1 }
        assertEquals("kamatis" to 2_000L, data().haves.single().let { it.key to it.quantity })
    }

    @Test
    fun `an own recipe is typed as lines`() {
        start()
        tap("Recipes")
        tap("Add a recipe")
        tapLast("Save recipe")
        waitFor("Give the dish a name")
        type("Name of the dish", "Lola's soup")
        type("One ingredient on each line", "500 g manok\n2 cups tubig\nasin")
        type("One step on each line", "Boil it\nEat it")
        tapLast("Save recipe")
        rule.waitUntil(10_000) { data().recipes.size == 1 }
        assertEquals(listOf(500_000L, 2_000L, null), data().recipes.single().ingredients.map { it.quantity })
        waitFor("Lola's soup")
        waitFor("to taste")
    }

    @Test
    fun `a week plan makes a shopping list`() {
        start()
        add("1 kg manok")
        tap("Week")
        tapLast("Add a dish")
        type("Search a dish", "adobo")
        tap("Chicken adobo")
        rule.waitUntil(10_000) { data().meals.size == 1 }
        waitFor("Shopping list, ")
        rule.onNode(hasText("Shopping list, ", substring = true)).performScrollTo().performClick()
        waitFor("soy sauce")
        tap("I bought these")
        waitFor("Nothing to buy")
        assertEquals(setOf("manok", "toyo", "suka", "bawang"), data().haves.map { it.key }.toSet())
    }

    @Test
    fun `an avoided food is not suggested`() {
        start()
        waitFor("Sinigang na hipon")
        runBlocking { kitchen.saveFood(io.github.x4cesu.ulam.data.FoodRow(1, "hipon", "Hipon", avoid = true), null) }
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("Sinigang na hipon")).fetchSemanticsNodes().isEmpty() }
        tap("Recipes")
        tap("Sinigang na hipon")
        waitFor("which you avoid")
    }

    @Test
    fun `turning the device keeps one bar and what was typed`() {
        start()
        repeat(2) {
            turn("w900dp-h400dp-land")
            turn("w360dp-h700dp-port")
        }
        rule.onAllNodes(hasText("More") and hasClickAction()).assertCountEquals(1)
        tap("Recipes")
        tap("Add a recipe")
        type("Name of the dish", "Mine")
        turn("w900dp-h400dp-land")
        waitFor("Mine")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1000dp-h700dp")
class TabletTest : ScreenTest() {
    @Test
    fun `a tablet shows the dishes and the recipe side by side`() {
        start()
        add("4 itlog, 3 kamatis, 1 sibuyas")
        waitFor("Ready to cook")
        waitFor("Cook now")
        tap("Recipes")
        tap("Tinola")
        waitFor("Slice the ginger into strips")
    }
}
