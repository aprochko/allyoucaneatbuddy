package eu.psapps.nyam.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

// The server's JSON (web/src/api/types.ts is the reference); unknown fields are ignored.

@Serializable
data class Me(val id: String, val login: String, val name: String, val role: String, val profileId: String? = null, val showFamily: Boolean = true) {
    val admin get() = role == "ADMIN"
}

@Serializable
data class Session(val token: String, val user: Me)

@Serializable
data class LoginRequest(val login: String, val password: String, val device: String)

@Serializable
data class Profile(
    val id: String,
    val name: String,
    val age: Int = 0,
    val color: String? = null,
    val teen: Boolean = false,
    val editable: Boolean = false,
    val me: Boolean = false,
)

@Serializable
data class MealSlot(val key: String, val name: String? = null, val startsAt: String? = null) {
    val title: String
        get() = name?.takeIf { it.isNotBlank() } ?: when (key) {
            "BREAKFAST" -> "Завтрак"
            "LUNCH" -> "Обед"
            "DINNER" -> "Ужин"
            "SNACK" -> "Перекус"
            else -> key
        }
}

@Serializable
data class Amounts(
    val kcal: Double = 0.0,
    val protein: Double = 0.0,
    val fat: Double = 0.0,
    val carbs: Double = 0.0,
    val sugar: Double = 0.0,
    val fiber: Double = 0.0,
    val salt: Double = 0.0,
    val nutrients: Map<String, Double> = emptyMap(),
)

@Serializable
data class Item(val id: String, val foodId: String? = null, val name: String, val grams: Double, val amounts: Amounts)

@Serializable
data class Entry(
    val id: String,
    val day: String,
    val eatenAt: String,
    val meal: String,
    val note: String? = null,
    val items: List<Item> = emptyList(),
)

@Serializable
data class Targets(
    val kcal: Int = 0,
    val proteinG: Double = 0.0,
    val fatG: Double = 0.0,
    val carbsG: Double = 0.0,
    val fiberG: Double = 0.0,
    val waterMl: Int = 0,
    val caffeineMaxMg: Double = 400.0,
    val notes: List<String> = emptyList(),
)

@Serializable
data class DayView(
    val day: String,
    val meals: List<MealSlot> = emptyList(),
    val entries: List<Entry> = emptyList(),
    val totals: Amounts = Amounts(),
    val targets: Targets = Targets(),
)

@Serializable
data class WaterView(val day: String, val ml: Int, val targetMl: Int)

@Serializable
data class WaterInput(val day: String, val ml: Int)

@Serializable
data class Food(
    val id: String,
    val name: String,
    val brand: String? = null,
    val source: String? = null,
    val barcode: String? = null,
    val kcal: Double = 0.0,
    val protein: Double = 0.0,
    val fat: Double = 0.0,
    val carbs: Double = 0.0,
)

@Serializable
data class Estimate(
    val kcal: Double = 0.0,
    val protein: Double = 0.0,
    val fat: Double = 0.0,
    val carbs: Double = 0.0,
    val sugar: Double? = null,
    val fiber: Double? = null,
    val salt: Double? = null,
    /** mg per 100 g */
    val caffeine: Double? = null,
)

@Serializable
data class RecognizedItem(val name: String, val grams: Double, val confidence: Double = 1.0, val food: Food? = null,
    val estimate: Estimate = Estimate())

@Serializable
data class Recognition(val items: List<RecognizedItem> = emptyList(), val comment: String? = null,
    val photoIds: List<String> = emptyList())

@Serializable
data class NamedEstimate(
    val name: String,
    val kcal: Double,
    val protein: Double,
    val fat: Double,
    val carbs: Double,
    val sugar: Double? = null,
    val fiber: Double? = null,
    val salt: Double? = null,
    val caffeine: Double? = null,
)

/** One item to log: a food from the database, or the recognizer's estimate per 100 g. */
@Serializable
data class ItemInput(val foodId: String? = null, val estimate: NamedEstimate? = null, val grams: Double)

@Serializable
data class EntryInput(
    val day: String,
    val meal: String,
    val source: String,
    val items: List<ItemInput>,
    val prompt: String? = null,
    val photoIds: List<String>? = null,
)

@Serializable
data class GramsInput(val grams: Double)

@Serializable
data class StatTarget(val kcal: Int = 0, val protein: Double = 0.0, val fiber: Double = 0.0, val waterMl: Int = 0)

@Serializable
data class StatDay(
    val date: String,
    val logged: Boolean = false,
    val full: Boolean = false,
    val kcal: Double = 0.0,
    val protein: Double = 0.0,
    val fat: Double = 0.0,
    val carbs: Double = 0.0,
    val fiber: Double = 0.0,
    val waterMl: Int = 0,
    val target: StatTarget = StatTarget(),
    val kcalHit: Boolean = false,
)

@Serializable
data class StatAvg(val kcal: Double = 0.0, val protein: Double = 0.0, val fiber: Double = 0.0, val waterMl: Int = 0,
    val target: StatTarget = StatTarget())

@Serializable
data class Streak(val current: Int = 0, val best: Int = 0, val today: Boolean = false)

@Serializable
data class Hits(val kcal: Int = 0, val protein: Int = 0, val fiber: Int = 0)

@Serializable
data class Stats(
    val days: List<StatDay> = emptyList(),
    val fullDays: Int = 0,
    val loggedDays: Int = 0,
    val avg: StatAvg? = null,
    val hit: Hits = Hits(),
    val streak: Streak = Streak(),
)

@Serializable
data class FamilyMember(
    val profileId: String,
    val name: String,
    val color: String? = null,
    val age: Int = 0,
    val self: Boolean = false,
    val kcal: Double = 0.0,
    val targetKcal: Int = 0,
    val protein: Double = 0.0,
    val targetProtein: Double = 0.0,
    val waterMl: Int = 0,
    val targetWaterMl: Int = 0,
    val lastAt: String? = null,
    val logged: Boolean = false,
    val streak: Int = 0,
)

@Serializable
data class Frequent(val foodId: String, val name: String, val grams: Double, val kcal: Double, val count: Int = 0)

@Serializable
data class AiStatus(val enabled: Boolean = false)

@Serializable
data class BarcodeHint(val name: String? = null, val brand: String? = null)

/** A scanned code: the food when the family's database or Open Food Facts knows it, else maybe a name. */
@Serializable
data class BarcodeView(val food: Food? = null, val hint: BarcodeHint? = null)

/** A new food from a label: values per 100 g. */
@Serializable
data class FoodInput(
    val name: String,
    val brand: String? = null,
    val barcode: String? = null,
    val kcal: Double,
    val protein: Double,
    val fat: Double,
    val carbs: Double,
    val sugar: Double? = null,
    val fiber: Double? = null,
    val salt: Double? = null,
)

/** A package's nutrition table as the AI read it; null where it was not readable. */
@Serializable
data class LabelView(
    val found: Boolean = false,
    val name: String? = null,
    val brand: String? = null,
    val kcal: Double? = null,
    val protein: Double? = null,
    val fat: Double? = null,
    val carbs: Double? = null,
    val sugar: Double? = null,
    val fiber: Double? = null,
    val salt: Double? = null,
    val comment: String? = null,
)

/** One piece of advice; {@code params} as the server sends them (see ui/Tips.kt for the wording). */
@Serializable
data class Tip(
    val key: String,
    val scope: String,
    val tone: String,
    val priority: Int,
    val variant: String,
    val params: JsonObject = JsonObject(emptyMap()),
)
