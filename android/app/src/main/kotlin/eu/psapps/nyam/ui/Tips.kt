package eu.psapps.nyam.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import eu.psapps.nyam.api.Tip
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/** A food the tip suggests, which one tap adds. */
data class TipFood(val foodId: String, val name: String, val grams: Double, val meal: String?)

private fun Tip.str(k: String): String? = (params[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun Tip.num(k: String): Double? = (params[k] as? JsonPrimitive)?.doubleOrNull

fun Tip.food(): TipFood? {
    val id = str("foodId") ?: return null
    return TipFood(id, str("food") ?: return null, num("grams") ?: return null, str("meal"))
}

private fun days(n: Int): String {
    val m10 = n % 10
    val m100 = n % 100
    return when {
        m10 == 1 && m100 != 11 -> "день"
        m10 in 2..4 && m100 !in 12..14 -> "дня"
        else -> "дней"
    }
}

/**
 * Title and text of a day tip, as the web app words them (web/src/i18n/ru.ts); null for a tip this app does not
 * show. Habits: no numbers. A minor's own view never gets the hourly advice (the server leaves it out).
 */
fun tipText(t: Tip): Pair<String, String>? {
    val v = t.variant
    val habits = v == "habits"
    val left = t.num("left")?.let { n(it) }
    val food = t.str("food")
    val grams = t.num("grams")?.let { n(it) }
    val gain = t.num("gain")?.let { n(it) }
    return when (t.key) {
        "ai" -> t.str("title")?.let { title -> t.str("text")?.let { title to it } }
        "protein_food" -> "Белок" to when {
            habits -> "Белка пока маловато — $food на следующий приём поможет."
            v == "parent" -> "До нормы белка $left г. $food, $grams г даст ещё $gain г."
            else -> "До нормы белка $left г. $food, $grams г — ещё +$gain г."
        }
        "protein_left" -> "Белок" to when {
            habits -> "Белка сегодня маловато — творог, яйца или курица помогут."
            v == "self" -> "До нормы белка $left г — творог 200 г или курица 120 г закроют почти всё."
            else -> "До нормы белка $left г — творог, яйца или курица на следующий приём."
        }
        "fiber_food" -> "Клетчатка" to when {
            habits -> "Клетчатки пока маловато — $food на следующий приём поможет."
            v == "parent" -> "До нормы клетчатки $left г. $food, $grams г даст ещё $gain г."
            else -> "До нормы клетчатки $left г. $food, $grams г — ещё +$gain г."
        }
        "fiber_left" -> "Клетчатка" to when {
            habits -> "Клетчатки сегодня маловато — овощи или яблоко помогут."
            else -> "До нормы клетчатки $left г — овощи к следующему приёму или фрукт."
        }
        "start_day" -> "Начнём день" to
            if (v == "parent") "Сегодня ещё нет записей." else "Сегодня ещё ничего не записано. Сфотографируй завтрак — остальное посчитаю я."
        "streak" -> t.num("n")?.toInt()?.let { k -> "Серия" to "$k ${days(k)} подряд с записями. Так держать!" }
        else -> null
    }?.takeIf { (_, text) -> "null" !in text }
}

/** The day's tip for Today: the most urgent one this app can word. */
fun tipOfDay(tips: List<Tip>, hidden: Set<String>): Tip? =
    tips.filter { it.scope == "DAY" && tipText(it) != null && tipId(it) !in hidden }.maxByOrNull { it.priority }

/** What "Понятно" hides: the advice itself, else the kind of tip. */
fun tipId(t: Tip): String = if (t.key == "ai") "ai:" + tipText(t)?.second else t.key

@Composable
fun TipCard(tip: Tip, onDismiss: () -> Unit, action: Pair<String, () -> Unit>? = null) {
    val c = Nyam.c
    val (title, text) = tipText(tip) ?: return
    val (icon, color) = when {
        tip.key == "ai" -> "sparkle" to c.accent
        tip.key == "start_day" -> "camera" to c.accent
        tip.key == "streak" -> "flame" to c.energy
        tip.key.startsWith("protein") -> "bulb" to c.protein
        tip.key.startsWith("fiber") -> "bulb" to c.fiber
        else -> "bulb" to c.accent
    }
    Card(padding = 16.dp) {
        Row {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center) { Ic(icon, color, size = 20.dp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = c.ink)
                Spacer(Modifier.height(2.dp))
                Text(text, style = MaterialTheme.typography.bodyMedium, color = c.ink2)
                action?.let { (label, run) ->
                    Spacer(Modifier.height(10.dp))
                    SoftButton(label, color = color, onClick = run)
                }
            }
            RoundIcon("close", "Понятно", onClick = onDismiss)
        }
    }
}
