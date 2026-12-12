package eu.psapps.nyam.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import eu.psapps.nyam.BuildConfig
import eu.psapps.nyam.api.FamilyMember
import eu.psapps.nyam.api.Stats
import java.time.LocalDate
import kotlinx.coroutines.launch

private fun daysWord(n: Int): String {
    val m10 = n % 10
    val m100 = n % 100
    return when {
        m10 == 1 && m100 != 11 -> "день"
        m10 in 2..4 && m100 !in 12..14 -> "дня"
        else -> "дней"
    }
}

@Composable
private fun ScreenTitle(title: String, subtitle: String? = null) {
    val c = Nyam.c
    Column(Modifier.padding(16.dp, 8.dp, 16.dp, 16.dp)) {
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.labelMedium, color = c.ink2)
        Text(title, style = MaterialTheme.typography.headlineLarge, color = c.ink)
    }
}

@Composable
private fun Tile(label: String, value: String, note: String?, color: Color, modifier: Modifier = Modifier) {
    val c = Nyam.c
    Column(modifier.clip(RoundedCornerShape(24.dp)).background(c.surface).padding(16.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = c.ink2)
        Spacer(Modifier.height(4.dp))
        Text(value, style = MaterialTheme.typography.headlineSmall, color = color, fontWeight = FontWeight.Bold)
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = c.ink3)
    }
}

@Composable
fun ProgressScreen(state: AppState) {
    val c = Nyam.c
    var days by rememberSaveable { mutableIntStateOf(7) }
    var stats by remember { mutableStateOf<Stats?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val profile = state.profile
    LaunchedEffect(profile?.id, days, state.version) {
        val id = profile?.id ?: return@LaunchedEffect
        error = null
        runCatching { stats = state.api.stats(id, days) }.onFailure { error = errorText(it) }
    }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 120.dp)) {
        item {
            ScreenTitle("Прогресс", profile?.name)
            ProfileChips(state)
            ChipRow {
                Chip("7 дней", days == 7) { days = 7 }
                Chip("30 дней", days == 30) { days = 30 }
            }
            Spacer(Modifier.height(16.dp))
        }
        val s = stats
        if (s == null) {
            item { Loading(); Box(Modifier.padding(horizontal = 16.dp)) { ErrorText(error) } }
            return@LazyColumn
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Tile("Серия", "${s.streak.current} ${daysWord(s.streak.current)}", "рекорд ${s.streak.best}",
                        c.energy, Modifier.weight(1f))
                    Tile("Записано", "${s.loggedDays} из $days", "полных дней: ${s.fullDays}", c.accent, Modifier.weight(1f))
                }
                s.avg?.let { a ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Tile("В среднем", "${n(a.kcal)} ккал", "цель ${n(a.target.kcal)}", c.energy, Modifier.weight(1f))
                        Tile("Белок", "${n(a.protein)} г", "цель ${n(a.target.protein)} г", c.protein, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Tile("Клетчатка", "${n(a.fiber)} г", "цель ${n(a.target.fiber)} г", c.fiber, Modifier.weight(1f))
                        Tile("Вода", liters(a.waterMl), "цель ${liters(a.target.waterMl)}", c.water, Modifier.weight(1f))
                    }
                }
                Card {
                    SectionTitle("Калории по дням")
                    Spacer(Modifier.height(12.dp))
                    KcalBars(s)
                    Spacer(Modifier.height(12.dp))
                    Text("В цель по калориям: ${s.hit.kcal} ${daysWord(s.hit.kcal)} · по белку: ${s.hit.protein}",
                        style = MaterialTheme.typography.bodySmall, color = c.ink2)
                }
            }
        }
    }
}

@Composable
private fun KcalBars(s: Stats) {
    val c = Nyam.c
    val days = s.days
    if (days.isEmpty()) return
    val max = maxOf(days.maxOf { it.kcal }, days.maxOf { it.target.kcal.toDouble() }, 1.0) * 1.1
    Canvas(Modifier.fillMaxWidth().height(160.dp)) {
        val gap = size.width / days.size
        val bar = (gap * 0.62f).coerceAtMost(28.dp.toPx())
        days.forEachIndexed { i, d ->
            val h = (d.kcal / max * size.height).toFloat()
            val x = gap * i + (gap - bar) / 2
            val over = d.target.kcal > 0 && d.kcal > d.target.kcal * 1.1
            val color = when {
                !d.logged -> c.surface3
                over -> c.energy
                d.kcalHit -> c.accent
                else -> c.accent.copy(alpha = 0.5f)
            }
            drawRoundRect(color, Offset(x, size.height - maxOf(h, 4.dp.toPx())), Size(bar, maxOf(h, 4.dp.toPx())),
                CornerRadius(bar / 3))
        }
        val target = days.last().target.kcal
        if (target > 0) {
            val y = (size.height - target / max * size.height).toFloat()
            drawLine(c.ink3, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
        }
    }
    if (days.size <= 7) {
        Row(Modifier.fillMaxWidth()) {
            days.forEach { d ->
                Text(LocalDate.parse(d.date).dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.forLanguageTag("ru")), Modifier.weight(1f), color = c.ink3,
                    style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

@Composable
fun FamilyScreen(state: AppState, onOpen: () -> Unit) {
    val c = Nyam.c
    var members by remember { mutableStateOf<List<FamilyMember>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state.version) {
        runCatching { members = state.api.family() }.onFailure { error = errorText(it) }
    }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ScreenTitle("Семья", "сегодня") }
        val list = members
        if (list == null) {
            item { Loading(); Box(Modifier.padding(horizontal = 16.dp)) { ErrorText(error) } }
            return@LazyColumn
        }
        items(list, key = { it.profileId }) { m ->
            Card(Modifier.padding(horizontal = 16.dp).clickable { state.profileId = m.profileId; onOpen() }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val color = m.color?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() }
                        ?: c.accent
                    Box(Modifier.size(40.dp).clip(CircleShape).background(color.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center) {
                        Text(m.name.take(1).uppercase(), color = color, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.name + if (m.self) " (я)" else "", style = MaterialTheme.typography.titleMedium, color = c.ink)
                        Text(
                            if (!m.logged) "сегодня ещё ничего" else "последняя запись в ${m.lastAt?.let(::clock) ?: "—"}",
                            style = MaterialTheme.typography.bodySmall, color = c.ink2,
                        )
                    }
                    if (m.streak > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Ic("flame", c.energy, size = 16.dp)
                            Text("${m.streak}", color = c.energy, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                NutrientBar("Калории", m.kcal, m.targetKcal.toDouble(), "ккал", c.energy)
                Spacer(Modifier.height(8.dp))
                NutrientBar("Белок", m.protein, m.targetProtein, "г", c.protein)
                Spacer(Modifier.height(8.dp))
                NutrientBar("Вода", m.waterMl.toDouble(), m.targetWaterMl.toDouble(), "мл", c.water)
            }
        }
    }
}

@Composable
fun MoreScreen(state: AppState) {
    val c = Nyam.c
    val scope = rememberCoroutineScope()
    val me = state.me
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 120.dp)) {
        item {
            ScreenTitle("Ещё")
            Card(Modifier.padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).clip(CircleShape).background(c.accentSoft), contentAlignment = Alignment.Center) {
                        Ic("user", c.accent)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(me?.name ?: "", style = MaterialTheme.typography.titleMedium, color = c.ink)
                        Text("${me?.login ?: ""}${if (me?.admin == true) " · администратор" else ""}",
                            style = MaterialTheme.typography.bodySmall, color = c.ink2)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Card(Modifier.padding(horizontal = 16.dp)) {
                ListRow("Сервер", BuildConfig.SERVER.removePrefix("https://"), null)
                ListRow("Версия", null, BuildConfig.VERSION_NAME)
                Text("Настройки семьи, целей и приёмов пищи — в веб-версии.",
                    style = MaterialTheme.typography.bodySmall, color = c.ink3)
            }
            Spacer(Modifier.height(16.dp))
            SoftButton("Выйти", Modifier.padding(horizontal = 16.dp), color = c.danger) {
                scope.launch { state.signOut() }
            }
        }
    }
}
