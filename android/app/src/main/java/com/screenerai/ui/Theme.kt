package com.screenerai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

val Ink = Color(0xFF16181D)
val Muted = Color(0xFF6B7280)
val Line = Color(0xFFE7E7E3)
val Paper = Color(0xFFF7F7F5)
val Accent = Color(0xFF1F4FD8)

private val Colors = lightColorScheme(
    primary = Accent,
    background = Paper,
    surface = Color.White,
    onBackground = Ink,
    onSurface = Ink,
    outlineVariant = Line,
)

@Composable
fun ScreenerTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, content = content)
}

/** The coloured label that says what kind of call it was. */
@Composable
fun VerdictPill(verdict: String) {
    val (background, text) = verdictColors(verdict)
    Text(
        text = verdict.replaceFirstChar { it.uppercase() },
        color = text,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .background(background, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

/** The red label shown only on calls that need attention now. */
@Composable
fun UrgentPill() {
    Text(
        text = "Urgent",
        color = Color.White,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .padding(end = 6.dp)
            .background(Color(0xFFD92D20), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

/** "Today, 8:04 pm" or "24 Dec, 8:04 pm". */
fun friendlyTime(iso: String?): String {
    if (iso == null) return ""
    return try {
        val moment = Instant.parse(iso.replace("+00:00", "Z")).atZone(ZoneId.systemDefault())
        val time = moment.format(DateTimeFormatter.ofPattern("h:mm a")).lowercase()
        if (moment.toLocalDate() == LocalDate.now()) "Today, $time"
        else moment.format(DateTimeFormatter.ofPattern("d MMM")) + ", $time"
    } catch (e: Exception) {
        ""
    }
}

private fun moment(iso: String?) = try {
    Instant.parse(iso.orEmpty().replace("+00:00", "Z")).atZone(ZoneId.systemDefault())
} catch (e: Exception) {
    null
}

/** "Today", "Yesterday" or "24 Dec": used to group the list by day. */
fun dayLabel(iso: String?): String {
    val day = moment(iso)?.toLocalDate() ?: return "Earlier"
    return when (day) {
        LocalDate.now() -> "Today"
        LocalDate.now().minusDays(1) -> "Yesterday"
        else -> day.format(DateTimeFormatter.ofPattern("d MMM"))
    }
}

/** "8:04 pm" */
fun clockTime(iso: String?): String =
    moment(iso)?.format(DateTimeFormatter.ofPattern("h:mm a"))?.lowercase().orEmpty()

/** The caller's number as shown on screen, with most digits hidden. */
fun prettyNumber(number: String?): String? = com.screenerai.data.maskNumber(number)

/** Background and text colour for each kind of call. */
fun verdictColors(verdict: String): Pair<Color, Color> = when (verdict) {
    "spam" -> Color(0xFFFEE4E2) to Color(0xFFB42318)
    "sales" -> Color(0xFFFEF0C7) to Color(0xFF93370D)
    "delivery" -> Color(0xFFD9E8FF) to Color(0xFF1849A9)
    "personal" -> Color(0xFFD3F8DF) to Color(0xFF085D3A)
    else -> Color(0xFFECECEA) to Color(0xFF4B4F57)
}

/** The round badge with the caller's initial, tinted by the kind of call. */
@Composable
fun Avatar(title: String, verdict: String, size: Int) {
    val (background, text) = verdictColors(verdict)
    val first = title.trim().firstOrNull()
    val initial = if (first != null && first.isLetter()) first.uppercase() else "?"
    Box(
        modifier = Modifier.size(size.dp).background(background, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(initial, color = text, fontWeight = FontWeight.Bold, fontSize = (size * 0.42f).sp)
    }
}
