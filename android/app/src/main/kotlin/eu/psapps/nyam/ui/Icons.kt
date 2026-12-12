package eu.psapps.nyam.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The web app's line icons (web/src/components/Icon.tsx): 24×24, stroke 2, tinted like any icon. */
private val PATHS = mapOf(
    "today" to "M4 12a8 8 0 1 0 16 0a8 8 0 1 0 -16 0M12 7v5l3 2",
    "plus" to "M12 5v14M5 12h14",
    "minus" to "M5 12h14",
    "star" to "M12 3.5l2.6 5.3l5.9.9l-4.3 4.1l1 5.8L12 16.9l-5.2 2.7l1-5.8l-4.3-4.1l5.9-.9z",
    "family" to "M9 11a3 3 0 1 0 0-6a3 3 0 0 0 0 6M17 11a2.5 2.5 0 1 0 0-5M3 19c0-3 2.7-5 6-5s6 2 6 5M16 14c2.5 0 5 1.5 5 4.5",
    "camera" to "M4 8h3l2-3h6l2 3h3v11H4zM12 17a3.5 3.5 0 1 0 0-7a3.5 3.5 0 0 0 0 7",
    "photo" to "M4 5h16v14H4zM4 16l5-5l4 4l3-3l4 4M15 9.5v.5",
    "barcode" to "M4 6v12M7 6v12M10 6v12M14 6v12M17 6v12M20 6v12",
    "search" to "M11 18a7 7 0 1 0 0-14a7 7 0 0 0 0 14M20 20l-3.5-3.5",
    "left" to "M15 6l-6 6l6 6",
    "right" to "M9 6l6 6l-6 6",
    "trash" to "M5 7h14M10 11v6M14 11v6M6 7l1 13h10l1-13M9 7V4h6v3",
    "close" to "M6 6l12 12M18 6L6 18",
    "check" to "M5 12l5 5l9-10",
    "send" to "M5 12l15-7l-4 15l-3.5-6.5zM12.5 13.5L20 5",
    "chart" to "M4 20V10M10 20V4M16 20v-7M22 20H2",
    "more" to "M5 12h.5M12 12h.5M19 12h.5",
    "drop" to "M12 3c3 4 6 7.5 6 11a6 6 0 0 1-12 0c0-3.5 3-7 6-11",
    "flame" to "M12 3c1 3.5 5 5.5 5 10a5 5 0 0 1-10 0c0-2.5 1.5-4 2.5-5c.2 1.6 1 2.6 2 3c0-3 .5-5.5.5-8",
    "bulb" to "M9 18h6M10 21h4M12 3a6 6 0 0 0-4 10.5c.7.7 1 1.5 1 2.5h6c0-1 .3-1.8 1-2.5A6 6 0 0 0 12 3",
    "sparkle" to "M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8zM19 16l.8 2.2L22 19l-2.2.8L19 22l-.8-2.2L16 19l2.2-.8z",
    "user" to "M12 12a4 4 0 1 0 0-8a4 4 0 0 0 0 8M4 21c0-4 3.6-6 8-6s8 2 8 6",
    "heart" to "M12 20s-7-4.5-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.5-7 10-7 10",
)

private val cache = HashMap<String, ImageVector>()

fun icon(name: String): ImageVector = cache.getOrPut(name) {
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = PathParser().parsePathString(PATHS.getValue(name)).toNodes(),
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ).build()
}

@Composable
fun Ic(name: String, tint: Color, modifier: Modifier = Modifier, size: Dp = 22.dp, description: String? = null) {
    Icon(icon(name), description, modifier = modifier.size(size), tint = tint)
}
