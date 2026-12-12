package eu.psapps.nyam.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import eu.psapps.nyam.api.DayView
import eu.psapps.nyam.api.Entry
import eu.psapps.nyam.api.EntryInput
import eu.psapps.nyam.api.ItemInput
import eu.psapps.nyam.api.Tip
import eu.psapps.nyam.api.Item
import eu.psapps.nyam.api.Profile
import eu.psapps.nyam.api.WaterView
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.launch

val RU: Locale = Locale.forLanguageTag("ru")

fun dayTitle(d: LocalDate): String {
    val today = LocalDate.now()
    return when (d) {
        today -> "Сегодня"
        today.minusDays(1) -> "Вчера"
        else -> "${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.FULL, RU)}"
    }
}

fun weekday(d: LocalDate): String =
    d.dayOfWeek.getDisplayName(TextStyle.FULL, RU) + ", " + d.dayOfMonth + " " + d.month.getDisplayName(TextStyle.FULL, RU)

private val HM = DateTimeFormatter.ofPattern("HH:mm")

fun clock(eatenAt: String): String =
    runCatching { Instant.parse(eatenAt).atZone(ZoneId.systemDefault()).format(HM) }.getOrDefault("")

@Composable
fun ProfileChips(state: AppState, all: List<Profile> = state.profiles) {
    val list = state.shown(all)
    if (list.size > 1) {
        ChipRow {
            list.forEach { p -> Chip(p.name, p.id == state.profileId) { state.profileId = p.id } }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun TodayScreen(state: AppState, onAdd: (day: String, meal: String?) -> Unit) {
    val c = Nyam.c
    val scope = rememberCoroutineScope()
    var dayText by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    val day = LocalDate.parse(dayText)
    val profile = state.profile
    var view by remember { mutableStateOf<DayView?>(null) }
    var water by remember { mutableStateOf<WaterView?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Pair<Entry, Item>?>(null) }
    var tips by remember { mutableStateOf<List<Tip>>(emptyList()) }
    var hiddenTips by rememberSaveable { mutableStateOf(setOf<String>()) }

    LaunchedEffect(profile?.id, dayText, state.version) {
        val id = profile?.id ?: return@LaunchedEffect
        error = null
        runCatching {
            view = state.api.day(id, dayText)
            water = state.api.water(id, dayText)
        }.onFailure { error = errorText(it) }
        tips = runCatching { state.api.tips(id, dayText) }.getOrDefault(emptyList())
    }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 120.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp, 16.dp, 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(weekday(day), style = MaterialTheme.typography.labelMedium, color = c.ink2)
                    Text(dayTitle(day), style = MaterialTheme.typography.headlineLarge, color = c.ink)
                }
                RoundIcon("left", "Предыдущий день") { dayText = day.minusDays(1).toString() }
                Spacer(Modifier.width(8.dp))
                RoundIcon("right", "Следующий день", enabled = day < LocalDate.now()) {
                    dayText = day.plusDays(1).toString()
                }
            }
            ProfileChips(state)
        }
        val v = view
        if (v == null) {
            item { Loading(); Box(Modifier.padding(horizontal = 16.dp)) { ErrorText(error) } }
            return@LazyColumn
        }
        item {
            Card(Modifier.padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    KcalRing(v.totals.kcal, v.targets.kcal, size = 150.dp)
                    Spacer(Modifier.width(20.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Stat("Съедено", "${n(v.totals.kcal)} ккал")
                        Stat("Норма", "${n(v.targets.kcal)} ккал")
                    }
                }
                Spacer(Modifier.height(20.dp))
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    NutrientBar("Белки", v.totals.protein, v.targets.proteinG, "г", c.protein)
                    NutrientBar("Жиры", v.totals.fat, v.targets.fatG, "г", c.fat)
                    NutrientBar("Углеводы", v.totals.carbs, v.targets.carbsG, "г", c.carbs)
                    NutrientBar("Клетчатка", v.totals.fiber, v.targets.fiberG, "г", c.fiber)
                    if ("track_caffeine" in v.targets.notes) {
                        NutrientBar("Кофеин", v.totals.nutrients["caffeine_mg"] ?: 0.0, v.targets.caffeineMaxMg, "мг", c.energy)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        val tip = tipOfDay(tips, hiddenTips)
        if (tip != null) {
            item {
                val food = tip.food()?.takeIf { profile?.editable == true && day == LocalDate.now() }
                Box(Modifier.padding(horizontal = 16.dp)) {
                    TipCard(tip, onDismiss = { hiddenTips = hiddenTips + tipId(tip) },
                        action = food?.let { f ->
                            "+ ${f.name}, ${n(f.grams)} г" to {
                                val meal = f.meal?.takeIf { m -> v.meals.any { it.key == m } } ?: guessMeal(v.meals)
                                if (meal != null && profile != null) scope.launch {
                                    runCatching {
                                        view = state.api.addMeal(profile.id, EntryInput(dayText, meal, "MANUAL",
                                            listOf(ItemInput(foodId = f.foodId, grams = f.grams))))
                                        hiddenTips = hiddenTips + tipId(tip)
                                        state.changed()
                                    }.onFailure { error = errorText(it) }
                                }
                            }
                        })
                }
                Spacer(Modifier.height(12.dp))
            }
        }
        item {
            val w = water
            if (w != null) {
                Card(Modifier.padding(horizontal = 16.dp), padding = 16.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).clip(CircleShape).background(c.water.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center) { Ic("drop", c.water) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Вода", style = MaterialTheme.typography.labelLarge, color = c.ink)
                            Text("${liters(w.ml)} из ${liters(w.targetMl)}", style = MaterialTheme.typography.bodySmall,
                                color = c.ink2)
                        }
                        if (profile?.editable == true) {
                            if (w.ml > 0) {
                                RoundIcon("left", "Убрать стакан") {
                                    scope.launch { runCatching { water = state.api.removeWater(profile.id, dayText) } }
                                }
                                Spacer(Modifier.width(8.dp))
                            }
                            SoftButton("+250 мл", color = c.water) {
                                scope.launch { runCatching { water = state.api.addWater(profile.id, dayText, 250) } }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
        v.meals.forEach { slot ->
            val entries = v.entries.filter { it.meal == slot.key }
            val kcal = entries.sumOf { e -> e.items.sumOf { it.amounts.kcal } }
            item(key = slot.key) {
                Card(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), padding = 16.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(slot.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = c.ink)
                        if (kcal > 0) Text("${n(kcal)} ккал", style = MaterialTheme.typography.labelMedium, color = c.ink2)
                    }
                    entries.forEach { e ->
                        e.items.forEach { i ->
                            HorizontalDivider(color = c.line)
                            ListRow(i.name, "${n(i.grams)} г · ${clock(e.eatenAt)}", "${n(i.amounts.kcal)} ккал",
                                onClick = if (profile?.editable == true) ({ editing = e to i }) else null)
                        }
                    }
                    if (profile?.editable == true) {
                        Spacer(Modifier.height(8.dp))
                        SoftButton("Добавить", icon = "plus") { onAdd(dayText, slot.key) }
                    }
                }
            }
        }
        item { Box(Modifier.padding(16.dp)) { ErrorText(error) } }
    }

    editing?.let { (entry, item) ->
        GramsDialog(item, onDismiss = { editing = null },
            onSave = { g ->
                scope.launch {
                    runCatching { state.api.setGrams(entry.id, item.id, g) }.onFailure { error = errorText(it) }
                    editing = null
                    state.changed()
                }
            },
            onDelete = {
                scope.launch {
                    runCatching { state.api.deleteItem(entry.id, item.id) }.onFailure { error = errorText(it) }
                    editing = null
                    state.changed()
                }
            })
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Nyam.c.ink2)
        Text(value, style = MaterialTheme.typography.titleMedium, color = Nyam.c.ink)
    }
}

@Composable
fun RoundIcon(icon: String, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    val c = Nyam.c
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(c.surface)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Ic(icon, if (enabled) c.ink else c.ink3, size = 20.dp, description = description) }
}

@Composable
fun GramsDialog(item: Item, onDismiss: () -> Unit, onSave: (Double) -> Unit, onDelete: () -> Unit) {
    val c = Nyam.c
    var text by remember { mutableStateOf(n(item.grams).replace(" ", "")) }
    val grams = text.replace(',', '.').toDoubleOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        title = { Text(item.name, style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                Stepper(grams ?: 0.0, onChange = { text = n(it).replace(" ", "") })
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(text, { text = it }, label = { Text("Граммы") }, singleLine = true,
                    colors = fieldColors(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                if (grams != null && item.grams > 0) {
                    Text("≈ ${n(item.amounts.kcal * grams / item.grams)} ккал", Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.bodySmall, color = c.ink2)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { grams?.takeIf { it > 0 && it <= 5000 }?.let(onSave) }, enabled = grams != null && grams > 0) {
                Text("Сохранить", color = c.accent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDelete) { Text("Удалить", color = c.danger) } },
    )
}

/** − grams + in steps of 10 (5 under 50 g). */
@Composable
fun Stepper(grams: Double, onChange: (Double) -> Unit) {
    val c = Nyam.c
    val step = if (grams <= 50) 5.0 else 10.0
    Row(verticalAlignment = Alignment.CenterVertically) {
        RoundIcon("minus", "Меньше", enabled = grams > step) { onChange((grams - step).coerceAtLeast(step)) }
        Text("${n(grams)} г", Modifier.width(88.dp), style = MaterialTheme.typography.titleMedium, color = c.ink,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        RoundIcon("plus", "Больше") { onChange((grams + step).coerceAtMost(5000.0)) }
    }
}
