package eu.psapps.nyam.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToLong

/** «1 450»: a whole number with a narrow no-break space between thousands. */
fun n(v: Double): String {
    val r = v.roundToLong()
    return String.format(Locale.forLanguageTag("ru"), "%,d", r).replace(' ', ' ').replace(',', ' ')
}

fun n(v: Int) = n(v.toDouble())

fun liters(ml: Int) = String.format(Locale.forLanguageTag("ru"), "%.1f л", ml / 1000.0)

@Composable
fun Card(modifier: Modifier = Modifier, padding: Dp = 20.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Nyam.c.surface)
            .border(1.dp, Nyam.c.line, RoundedCornerShape(24.dp))
            .padding(padding),
        content = content,
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), modifier.padding(start = 4.dp, bottom = 8.dp), style = MaterialTheme.typography.labelSmall,
        color = Nyam.c.ink2, fontWeight = FontWeight.Bold)
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, icon: String? = null,
                  onClick: () -> Unit) {
    val c = Nyam.c
    Row(
        modifier
            .height(52.dp)
            .clip(CircleShape)
            .background(if (enabled) c.accent else c.accent.copy(alpha = 0.4f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Ic(icon, c.accentInk, size = 18.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = c.accentInk, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun SoftButton(text: String, modifier: Modifier = Modifier, icon: String? = null, color: Color = Nyam.c.accent,
               onClick: () -> Unit) {
    Row(
        modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Ic(icon, color, size = 16.dp)
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = color, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    val c = Nyam.c
    Text(
        text,
        Modifier
            .clip(CircleShape)
            .background(if (selected) c.accent else c.accentSoft)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        color = if (selected) c.accentInk else c.accent,
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
    )
}

@Composable
fun ChipRow(contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp), content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

/** The day's kcal as a ring: eaten of the target, the rest in the middle. */
@Composable
fun KcalRing(eaten: Double, target: Int, modifier: Modifier = Modifier, size: Dp = 168.dp) {
    val c = Nyam.c
    val share = if (target > 0) (eaten / target).toFloat() else 0f
    val left = target - eaten
    Box(modifier.size(size).semantics { contentDescription = "${n(eaten)} из ${n(target)} ккал" },
        contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val w = 16.dp.toPx()
            val inset = w / 2
            val arcSize = Size(this.size.width - w, this.size.height - w)
            drawArc(c.surface3, -90f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(w, cap = StrokeCap.Round))
            drawArc(if (share > 1.05f) c.energy else c.accent, -90f, 360f * share.coerceAtMost(1f), false,
                Offset(inset, inset), arcSize, style = Stroke(w, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(n(kotlin.math.abs(left)), style = MaterialTheme.typography.headlineLarge, color = c.ink)
            Text(if (left >= 0) "осталось ккал" else "сверх нормы", style = MaterialTheme.typography.bodySmall,
                color = c.ink2)
        }
    }
}

/** One nutrient against its target: label, numbers, a thin bar. */
@Composable
fun NutrientBar(label: String, value: Double, target: Double, unit: String, color: Color, modifier: Modifier = Modifier) {
    val c = Nyam.c
    val share = if (target > 0) (value / target).toFloat().coerceIn(0f, 1f) else 0f
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = c.ink)
            Text("${n(value)} / ${n(target)} $unit", style = MaterialTheme.typography.bodySmall, color = c.ink2)
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(c.surface3)) {
            Box(Modifier.fillMaxWidth(share).height(8.dp).clip(CircleShape).background(color))
        }
    }
}

@Composable
fun Loading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = Nyam.c.accent, strokeWidth = 3.dp)
    }
}

@Composable
fun ErrorText(text: String?) {
    if (text != null) {
        Text(text, Modifier.padding(top = 8.dp), color = Nyam.c.danger, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun ListRow(title: String, subtitle: String?, trailing: String?, onClick: (() -> Unit)? = null) {
    val c = Nyam.c
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = c.ink, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.ink2)
        }
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.bodySmall, color = c.ink2)
    }
}

/** User-facing words for the server's error keys. */
fun errorText(e: Throwable): String = when ((e as? eu.psapps.nyam.api.ApiError)?.code) {
    "bad_credentials" -> "Неверный логин или пароль"
    "too_many_attempts" -> "Слишком много попыток, подожди немного"
    "forbidden" -> "Нет прав на это"
    "ai_disabled" -> "Распознавание выключено на сервере"
    null -> if (e is java.io.IOException) "Нет связи с сервером" else "Что-то пошло не так"
    else -> "Ошибка: ${(e as eu.psapps.nyam.api.ApiError).code}"
}
