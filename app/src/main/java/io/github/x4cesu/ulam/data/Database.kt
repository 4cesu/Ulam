package io.github.x4cesu.ulam.data

import android.content.Context
import androidx.room.*
import io.github.x4cesu.ulam.domain.Ingredient
import io.github.x4cesu.ulam.domain.Measure
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// The rows are also the shape of the data in a backup. Money is centavos, amounts are thousandths, dates are text such as 2026-12-31.

interface Row { val id: Long }

/** What the user decided about a food. The [id] comes from its [key], so there is one row for each food. */
@Serializable
@Entity(tableName = "food")
data class FoodRow(
    @PrimaryKey override val id: Long, val key: String, val name: String,
    /** Null leaves it to the app, which knows that salt is always there. */
    val always: Boolean? = null, val avoid: Boolean = false,
    val price: Long? = null, val quantity: Long = 1000, val unit: Measure = Measure.PC,
) : Row

/** Food at home. A [quantity] of null means some, but not how much. */
@Serializable
@Entity(tableName = "have")
data class HaveRow(
    @PrimaryKey override val id: Long, val key: String, val name: String, val quantity: Long? = null, val unit: Measure = Measure.PC, val expires: String? = null,
    /** The next copy of Palengke's pantry replaces it. */
    val fromPalengke: Boolean = false,
) : Row

/** The user's own recipes. The app's recipes are not stored, so an update can never overwrite these. */
@Serializable
@Entity(tableName = "recipe")
data class RecipeRow(
    @PrimaryKey(autoGenerate = true) override val id: Long = 0, val name: String, val servings: Int, val minutes: Int,
    val ingredients: List<Ingredient>, val steps: List<String>, val photo: String = "",
) : Row

/** The [id] is the recipe's, which is below zero for the app's recipes. */
@Serializable
@Entity(tableName = "mark")
data class MarkRow(@PrimaryKey override val id: Long, val favourite: Boolean = false, val hidden: Boolean = false, val servings: Int? = null) : Row

enum class Meal(val label: String) { BREAKFAST("Breakfast"), LUNCH("Lunch"), DINNER("Dinner"), SNACK("Snack") }

@Serializable
@Entity(tableName = "meal")
data class MealRow(
    @PrimaryKey(autoGenerate = true) override val id: Long = 0, val date: String, val meal: Meal, val recipeId: Long, val servings: Int, val cooked: Boolean = false,
) : Row

class Lists {
    @TypeConverter fun ingredientsToText(value: List<Ingredient>): String = Json.encodeToString(value)
    @TypeConverter fun textToIngredients(value: String): List<Ingredient> = Json.decodeFromString(value)
    @TypeConverter fun stepsToText(value: List<String>): String = Json.encodeToString(value)
    @TypeConverter fun textToSteps(value: String): List<String> = Json.decodeFromString(value)
}

@Dao
interface KitchenDao {
    @Query("SELECT * FROM food ORDER BY id") fun foods(): Flow<List<FoodRow>>
    @Query("SELECT * FROM have ORDER BY name COLLATE NOCASE, id") fun haves(): Flow<List<HaveRow>>
    @Query("SELECT * FROM recipe ORDER BY id") fun recipes(): Flow<List<RecipeRow>>
    @Query("SELECT * FROM mark ORDER BY id") fun marks(): Flow<List<MarkRow>>
    @Query("SELECT * FROM meal ORDER BY date, id") fun meals(): Flow<List<MealRow>>

    @Query("SELECT * FROM food ORDER BY id") suspend fun readFoods(): List<FoodRow>
    @Query("SELECT * FROM have ORDER BY name COLLATE NOCASE, id") suspend fun readHaves(): List<HaveRow>
    @Query("SELECT * FROM recipe ORDER BY id") suspend fun readRecipes(): List<RecipeRow>
    @Query("SELECT * FROM mark ORDER BY id") suspend fun readMarks(): List<MarkRow>
    @Query("SELECT * FROM meal ORDER BY date, id") suspend fun readMeals(): List<MealRow>

    @Upsert suspend fun put(row: FoodRow)
    @Upsert suspend fun put(row: HaveRow)
    @Upsert suspend fun put(row: RecipeRow): Long
    @Upsert suspend fun put(row: MarkRow)
    @Upsert suspend fun put(row: MealRow): Long

    @Query("DELETE FROM food WHERE id = :id") suspend fun deleteFood(id: Long)
    @Query("DELETE FROM have WHERE id = :id") suspend fun deleteHave(id: Long)
    @Query("DELETE FROM recipe WHERE id = :id") suspend fun deleteRecipe(id: Long)
    @Query("DELETE FROM mark WHERE id = :id") suspend fun deleteMark(id: Long)
    @Query("DELETE FROM meal WHERE id = :id") suspend fun deleteMeal(id: Long)
}

@Database([FoodRow::class, HaveRow::class, RecipeRow::class, MarkRow::class, MealRow::class], version = 1)
@TypeConverters(Lists::class)
abstract class KitchenDatabase : RoomDatabase() {
    abstract fun kitchen(): KitchenDao

    companion object {
        fun create(context: Context) = Room.databaseBuilder(context, KitchenDatabase::class.java, "kitchen.db").build()
    }
}
