package com.screenerai.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// ---- The brand: colours ---------------------------------------------------------

// The app is dark: near-black pages, slightly lifted cards, light text.
val Night = Color(0xFF07050F)
val Paper = Night
val CardFill = Color(0xFF15121F)
val Raised = Color(0xFF211D30)
val Ink = Color(0xFFF5F3FA)
val Body = Color(0xFFC4C0D2)
val Muted = Color(0xFF8D889E)
val Line = Color(0xFF282438)
// The palette is "Molten Edge": deep indigo cooling from amber through crimson.
val Brand = Color(0xFF2E1E91)
val Magenta = Color(0xFF9D2A69)
val Crimson = Color(0xFFC32C53)
val Amber = Color(0xFFEBAE39)
// Indigo is too dark to read on a dark page, so text and icons use this lighter violet.
val Violet = Color(0xFFA394FF)
val BrandSoft = Color(0xFF1D1740)
val Urgent = Color(0xFFE5456B)
val Good = Color(0xFF3DD68C)
val Accent = Violet

/** The molten sweep, indigo to amber, used on the logo and the main button. */
val BrandSweep = Brush.linearGradient(listOf(Brand, Magenta, Crimson, Amber))

/** A near-black panel with a molten glow rising from one corner. Used for the summary card. */
fun Modifier.molten(): Modifier = drawBehind {
    drawRect(Color(0xFF05020D))
    drawRect(
        Brush.radialGradient(
            0f to Amber, 0.22f to Crimson, 0.45f to Magenta, 0.72f to Brand, 1f to Color.Transparent,
            center = Offset(size.width * 1.02f, size.height * 1.15f),
            radius = size.width * 0.95f,
        )
    )
}

private val Colors = darkColorScheme(
    primary = Amber,
    onPrimary = Night,
    background = Paper,
    surface = CardFill,
    onBackground = Ink,
    onSurface = Ink,
    outlineVariant = Line,
)

// Headings are set tight and heavy; body text is left alone.
private val Type = Typography().let {
    it.copy(titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp))
}

@Composable
fun ScreenerTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, typography = Type, content = content)
}

/** A soft, wide shadow under white cards, in place of a hard outline. */
fun Modifier.softShadow(radius: Int = 20): Modifier = shadow(
    elevation = 10.dp,
    shape = RoundedCornerShape(radius.dp),
    ambientColor = Color(0x14101840),
    spotColor = Color(0x1F101840),
)

// ---- The brand: logo --------------------------------------------------------------

/** The logo: a speech bubble holding three sound bars, on the brand sweep. */
@Composable
fun LogoMark(size: Int) {
    Canvas(Modifier.size(size.dp)) {
        val s = this.size.minDimension
        drawRoundRect(BrandSweep, cornerRadius = CornerRadius(s * 0.28f))
        val bubble = Path().apply {
            addRoundRect(RoundRect(Rect(s * 0.21f, s * 0.24f, s * 0.79f, s * 0.67f), CornerRadius(s * 0.14f)))
            moveTo(s * 0.33f, s * 0.64f)
            lineTo(s * 0.33f, s * 0.81f)
            lineTo(s * 0.51f, s * 0.64f)
            close()
        }
        drawPath(bubble, Color.White)
        listOf(0.36f to 0.05f, 0.50f to 0.11f, 0.64f to 0.07f).forEach { (x, half) ->
            drawLine(
                Brand, Offset(s * x, s * (0.455f - half)), Offset(s * x, s * (0.455f + half)),
                strokeWidth = s * 0.065f, cap = StrokeCap.Round,
            )
        }
    }
}

// ---- Icons, drawn here so the app needs no icon library --------------------------

private fun glyph(path: String): ImageVector =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(pathData = PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color.Black))
        .build()

object Glyph {
    val Phone by lazy { glyph("M6.62,10.79c1.44,2.83 3.76,5.14 6.59,6.59l2.2,-2.2c0.27,-0.27 0.67,-0.36 1.02,-0.24 1.12,0.37 2.33,0.57 3.57,0.57 0.55,0 1,0.45 1,1V20c0,0.55 -0.45,1 -1,1 -9.39,0 -17,-7.61 -17,-17 0,-0.55 0.45,-1 1,-1h3.5c0.55,0 1,0.45 1,1 0,1.25 0.2,2.45 0.57,3.57 0.11,0.35 0.03,0.74 -0.25,1.02l-2.2,2.2z") }
    val Play by lazy { glyph("M8,5v14l11,-7z") }
    val Pause by lazy { glyph("M6,19h4V5H6v14zm8,-14v14h4V5h-4z") }
    val Back by lazy { glyph("M20,11H7.83l5.59,-5.59L12,4l-8,8 8,8 1.41,-1.41L7.83,13H20v-2z") }
    val Chevron by lazy { glyph("M10,6L8.59,7.41 13.17,12l-4.58,4.59L10,18l6,-6z") }
    val Person by lazy { glyph("M12,12c2.21,0 4,-1.79 4,-4s-1.79,-4 -4,-4 -4,1.79 -4,4 1.79,4 4,4zm0,2c-2.67,0 -8,1.34 -8,4v2h16v-2c0,-2.66 -5.33,-4 -8,-4z") }
    val PersonAdd by lazy { glyph("M15,12c2.21,0 4,-1.79 4,-4s-1.79,-4 -4,-4 -4,1.79 -4,4 1.79,4 4,4zm-9,-2V7H4v3H1v2h3v3h2v-3h3v-2H6zm9,4c-2.67,0 -8,1.34 -8,4v2h16v-2c0,-2.66 -5.33,-4 -8,-4z") }
    val Truck by lazy { glyph("M20,8h-3V4H3c-1.1,0 -2,0.9 -2,2v11h2c0,1.66 1.34,3 3,3s3,-1.34 3,-3h6c0,1.66 1.34,3 3,3s3,-1.34 3,-3h2v-5l-3,-4zM6,18.5c-0.83,0 -1.5,-0.67 -1.5,-1.5s0.67,-1.5 1.5,-1.5 1.5,0.67 1.5,1.5 -0.67,1.5 -1.5,1.5zm13.5,-9l1.96,2.5H17V9.5h2.5zm-1.5,9c-0.83,0 -1.5,-0.67 -1.5,-1.5s0.67,-1.5 1.5,-1.5 1.5,0.67 1.5,1.5 -0.67,1.5 -1.5,1.5z") }
    val Block by lazy { glyph("M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM4,12c0,-4.42 3.58,-8 8,-8 1.85,0 3.55,0.63 4.9,1.69L5.69,16.9C4.63,15.55 4,13.85 4,12zm8,8c-1.85,0 -3.55,-0.63 -4.9,-1.69L18.31,7.1C19.37,8.45 20,10.15 20,12c0,4.42 -3.58,8 -8,8z") }
    val Tag by lazy { glyph("M21.41,11.58l-9,-9C12.05,2.22 11.55,2 11,2H4c-1.1,0 -2,0.9 -2,2v7c0,0.55 0.22,1.05 0.59,1.42l9,9c0.36,0.36 0.86,0.58 1.41,0.58 0.55,0 1.05,-0.22 1.41,-0.59l7,-7c0.37,-0.36 0.59,-0.86 0.59,-1.41 0,-0.55 -0.23,-1.06 -0.59,-1.42zM5.5,7C4.67,7 4,6.33 4,5.5S4.67,4 5.5,4 7,4.67 7,5.5 6.33,7 5.5,7z") }
    val Help by lazy { glyph("M11,18h2v-2h-2v2zm1,-16C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zm0,18c-4.41,0 -8,-3.59 -8,-8s3.59,-8 8,-8 8,3.59 8,8 -3.59,8 -8,8zm0,-14c-2.21,0 -4,1.79 -4,4h2c0,-1.1 0.9,-2 2,-2s2,0.9 2,2c0,2 -3,1.75 -3,5h2c0,-2.25 3,-2.5 3,-5 0,-2.21 -1.79,-4 -4,-4z") }
    val Check by lazy { glyph("M9,16.17L4.83,12l-1.42,1.41L9,19 21,7l-1.41,-1.41z") }
    val Chat by lazy { glyph("M20,2H4c-1.1,0 -1.99,0.9 -1.99,2L2,22l4,-4h14c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2zM6,9h12v2H6V9zm8,5H6v-2h8v2zm4,-6H6V6h12v2z") }
    val Bolt by lazy { glyph("M7,2v11h3v9l7,-12h-4l4,-8z") }
    val Shield by lazy { glyph("M12,1L3,5v6c0,5.55 3.84,10.74 9,12 5.16,-1.26 9,-6.45 9,-12V5l-9,-4zm-2,16l-4,-4 1.41,-1.41L10,14.17l6.59,-6.59L18,9l-8,8z") }
}

// ---- Words for each kind of call ---------------------------------------------------

/** Background and text colour for each kind of call. */
fun verdictColors(verdict: String): Pair<Color, Color> = when (verdict) {
    "spam" -> Color(0x29FF6B7D) to Color(0xFFFF6B7D)
    "sales" -> Color(0x29EBAE39) to Amber
    "delivery" -> Color(0x295CB8FF) to Color(0xFF5CB8FF)
    "personal" -> Color(0x293DD68C) to Good
    else -> Raised to Body
}

fun verdictLabel(verdict: String): String = when (verdict) {
    "spam" -> "Spam"
    "sales" -> "Sales"
    "delivery" -> "Delivery"
    "personal" -> "Personal"
    else -> "Unclear"
}

fun verdictIcon(verdict: String): ImageVector = when (verdict) {
    "spam" -> Glyph.Block
    "sales" -> Glyph.Tag
    "delivery" -> Glyph.Truck
    "personal" -> Glyph.Person
    else -> Glyph.Help
}

/** What the priority means for the person, in their words. */
fun priorityLabel(priority: String?): String = when (priority) {
    "high" -> "Needs you now"
    "medium" -> "When you are free"
    "low" -> "No action needed"
    else -> "Not rated"
}

/** The coloured label that says what kind of call it was. */
@Composable
fun VerdictPill(verdict: String) {
    val (background, text) = verdictColors(verdict)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.background(background, RoundedCornerShape(50)).padding(start = 8.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
    ) {
        Icon(verdictIcon(verdict), contentDescription = null, tint = text, modifier = Modifier.size(13.dp))
        Text(verdictLabel(verdict), color = text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp))
    }
}

/** The red label shown only on calls that need attention now. */
@Composable
fun UrgentPill() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(end = 6.dp)
            .background(Urgent, RoundedCornerShape(50))
            .padding(start = 7.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
    ) {
        Icon(Glyph.Bolt, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
        Text("Needs you", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 3.dp))
    }
}

/** The round badge for a call: an icon for its kind, tinted to match. */
@Composable
fun Avatar(title: String, verdict: String, size: Int) {
    val (background, text) = verdictColors(verdict)
    Box(
        modifier = Modifier.size(size.dp).background(background, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(verdictIcon(verdict), contentDescription = null, tint = text, modifier = Modifier.size((size * 0.48f).dp))
    }
}

// ---- Dates and numbers ----------------------------------------------------------------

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

/** "45 sec" or "2 min 5 sec". */
fun spokenLength(seconds: Int): String =
    if (seconds < 60) "$seconds sec" else "${seconds / 60} min ${seconds % 60} sec"
