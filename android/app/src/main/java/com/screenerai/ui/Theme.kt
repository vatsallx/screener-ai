package com.screenerai.ui

import android.graphics.Typeface
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// ---- Colour ---------------------------------------------------------------------
//
// The app is black, white and three greys. Colour is kept for one thing: the
// brand gradient, which appears only on the logo, the "Send to AI" button and
// the marker of a live call. Because it is rare, it reads as "this matters".

val Paper = Color(0xFF09090B)      // the page
val Surface1 = Color(0xFF131316)   // a raised block
val Surface2 = Color(0xFF1C1C21)   // a control on a block
val Line = Color(0xFF232329)       // hairlines
val Ink = Color(0xFFF5F5F7)        // main text
val Body = Color(0xFFA6A6B0)       // supporting text
val Muted = Color(0xFF6C6C77)      // labels, times

val Indigo = Color(0xFF2E1E91)
val Magenta = Color(0xFF9D2A69)
val Crimson = Color(0xFFC32C53)
val Amber = Color(0xFFEBAE39)
/** The brand gradient, left to right. */
val BrandSweep = Brush.linearGradient(listOf(Color(0xFF5B45E0), Magenta, Crimson, Amber))
/** The one warm colour used for "this needs you". It is the gradient's last stop. */
val Urgent = Amber
val Good = Color(0xFF4ADE80)

// ---- Type ---------------------------------------------------------------------
//
// Headings use the phone's own display typeface where it has one (Google Sans
// on a Pixel) and fall back to the standard one elsewhere. Nothing is bundled.

val Display = FontFamily(Typeface.create("google-sans", Typeface.NORMAL))

val TitleXL = TextStyle(fontFamily = Display, fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.6).sp, color = Ink)
val TitleL = TextStyle(fontFamily = Display, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.4).sp, color = Ink)
val TitleM = TextStyle(fontFamily = Display, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.2).sp, color = Ink)
val RowTitle = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium, color = Ink)
val BodyText = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, color = Body)
val Small = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, color = Muted)

private val Colors = darkColorScheme(
    primary = Ink, onPrimary = Paper, background = Paper, surface = Surface1,
    onBackground = Ink, onSurface = Ink, outlineVariant = Line,
)

@Composable
fun ScreenerTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, typography = Typography(bodyLarge = BodyText.copy(color = Ink)), content = content)
}

// ---- Logo ---------------------------------------------------------------------

/** The mark: an S drawn as one stroke, like a sound wave turning back on itself, in the brand gradient. */
@Composable
fun LogoMark(size: Dp, onDark: Boolean = true) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        if (onDark) drawRoundRect(Color(0xFF000000), cornerRadius = CornerRadius(s * 0.27f))
        val r = s * 0.135f
        val cx = s / 2f
        val path = Path().apply {
            // Top loop: from its right side, over the top, round to the middle.
            arcTo(androidx.compose.ui.geometry.Rect(cx - r, s / 2f - 2 * r, cx + r, s / 2f), 0f, -270f, true)
            // Bottom loop: from the middle, round the right side, to its left side.
            arcTo(androidx.compose.ui.geometry.Rect(cx - r, s / 2f, cx + r, s / 2f + 2 * r), -90f, 270f, false)
        }
        drawPath(
            path,
            Brush.linearGradient(listOf(Color(0xFF6B55F0), Crimson, Amber), Offset(cx - r, s / 2f - 2 * r), Offset(cx + r, s / 2f + 2 * r)),
            style = Stroke(width = s * 0.085f, cap = StrokeCap.Round),
        )
    }
}

// ---- Icons, drawn here so the app needs no icon library --------------------------

private fun glyph(path: String): ImageVector =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(pathData = PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color.Black))
        .build()

object Glyph {
    val Gear by lazy { glyph("M19.14,12.94c0.04,-0.3 0.06,-0.61 0.06,-0.94c0,-0.32 -0.02,-0.64 -0.07,-0.94l2.03,-1.58c0.18,-0.14 0.23,-0.41 0.12,-0.61l-1.92,-3.32c-0.12,-0.22 -0.37,-0.29 -0.59,-0.22l-2.39,0.96c-0.5,-0.38 -1.03,-0.7 -1.62,-0.94L14.4,2.81c-0.04,-0.24 -0.24,-0.41 -0.48,-0.41h-3.84c-0.24,0 -0.43,0.17 -0.47,0.41L9.25,5.35C8.66,5.59 8.12,5.92 7.63,6.29L5.24,5.33c-0.22,-0.08 -0.47,0 -0.59,0.22L2.74,8.87C2.62,9.08 2.66,9.34 2.86,9.48l2.03,1.58C4.84,11.36 4.8,11.69 4.8,12s0.02,0.64 0.07,0.94l-2.03,1.58c-0.18,0.14 -0.23,0.41 -0.12,0.61l1.92,3.32c0.12,0.22 0.37,0.29 0.59,0.22l2.39,-0.96c0.5,0.38 1.03,0.7 1.62,0.94l0.36,2.54c0.05,0.24 0.24,0.41 0.48,0.41h3.84c0.24,0 0.44,-0.17 0.47,-0.41l0.36,-2.54c0.59,-0.24 1.13,-0.56 1.62,-0.94l2.39,0.96c0.22,0.08 0.47,0 0.59,-0.22l1.92,-3.32c0.12,-0.22 0.07,-0.47 -0.12,-0.61L19.14,12.94zM12,15.6c-1.98,0 -3.6,-1.62 -3.6,-3.6s1.62,-3.6 3.6,-3.6s3.6,1.62 3.6,3.6S13.98,15.6 12,15.6z") }
    val Spark by lazy { glyph("M19,9l1.25,-2.75L23,5l-2.75,-1.25L19,1l-1.25,2.75L15,5l2.75,1.25L19,9zM11.5,9.5L9,4L6.5,9.5L1,12l5.5,2.5L9,20l2.5,-5.5L17,12L11.5,9.5zM19,15l-1.25,2.75L15,19l2.75,1.25L19,23l1.25,-2.75L23,19l-2.75,-1.25L19,15z") }
    val Bell by lazy { glyph("M12,22c1.1,0 2,-0.9 2,-2h-4c0,1.1 0.9,2 2,2zm6,-6v-5c0,-3.07 -1.63,-5.64 -4.5,-6.32V4c0,-0.83 -0.67,-1.5 -1.5,-1.5s-1.5,0.67 -1.5,1.5v0.68C7.64,5.36 6,7.92 6,11v5l-2,2v1h16v-1l-2,-2z") }
    val Layers by lazy { glyph("M11.99,18.54l-7.37,-5.73L3,14.07l9,7 9,-7 -1.63,-1.27 -7.38,5.74zM12,16l7.36,-5.73L21,9l-9,-7 -9,7 1.63,1.27L12,16z") }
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

// ---- What a call is, in words and marks --------------------------------------------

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

/** The round mark beside a call: the caller's initial if a person gave their name, otherwise an icon for the kind of call. A gradient ring means it needs you now. */
@Composable
fun Avatar(verdict: String, urgent: Boolean, size: Dp, name: String? = null) {
    val initial = name?.trim()?.firstOrNull()?.takeIf { verdict == "personal" && it.isLetter() }?.uppercase()
    Box(
        Modifier
            .size(size)
            .then(if (urgent) Modifier.background(BrandSweep, CircleShape).padding(1.5.dp) else Modifier)
            .background(Surface2, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (initial != null) Text(initial, color = if (urgent) Ink else Body, fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = (size.value * 0.4f).sp)
        else Icon(verdictIcon(verdict), contentDescription = null, tint = if (urgent) Ink else Body, modifier = Modifier.size(size * 0.44f))
    }
}

/** The assistant's voice, drawn: a row of bars in the brand gradient that rise and fall. */
@Composable
fun VoiceWave(modifier: Modifier = Modifier, bars: Int = 28) {
    val phase by rememberInfiniteTransition(label = "wave").animateFloat(
        0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "phase",
    )
    Canvas(modifier) {
        val gap = size.width / bars
        val w = gap * 0.42f
        for (i in 0 until bars) {
            // Two waves of different length added together, so the bars never look like a neat sine.
            val a = kotlin.math.sin(i * 0.55f + phase) * 0.5f + kotlin.math.sin(i * 0.21f - phase) * 0.5f
            val h = size.height * (0.18f + 0.82f * kotlin.math.abs(a))
            drawRoundRect(
                BrandSweep,
                topLeft = Offset(i * gap + (gap - w) / 2, (size.height - h) / 2),
                size = Size(w, h), cornerRadius = CornerRadius(w / 2),
            )
        }
    }
}

/** A small drawing of the popup, for the places that talk about it before a call has come. */
@Composable
fun PopupSketch(modifier: Modifier = Modifier) {
    Column(
        modifier
            .background(Surface1, RoundedCornerShape(28.dp))
            .padding(1.dp).padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LogoMark(20.dp)
            Text("Not in your contacts", style = Small, modifier = Modifier.padding(start = 8.dp))
        }
        Text("+91 90000 00000", style = TitleL, modifier = Modifier.padding(top = 12.dp, bottom = 16.dp))
        Box(Modifier.fillMaxWidth().height(48.dp).background(BrandSweep, RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
            Text("Send to AI", color = Color.White, fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 16.sp)
        }
    }
}

// ---- Shared pieces ---------------------------------------------------------------

/** A press that dims slightly, with no grey flash: quieter than the default ripple. */
@Composable
fun Modifier.press(onClick: () -> Unit): Modifier =
    clickable(interactionSource = remember { MutableInteractionSource() }, indication = ripple(color = Ink), onClick = onClick)

/** The main button of a screen: white, with black text. One per screen. */
@Composable
fun PrimaryButton(label: String, modifier: Modifier = Modifier, icon: ImageVector? = null, onClick: () -> Unit) {
    Row(
        modifier.height(54.dp).clip(RoundedCornerShape(50)).background(Ink).press(onClick).padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = Paper, modifier = Modifier.padding(end = 8.dp).size(18.dp))
        Text(label, color = Paper, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** A secondary button: a dark pill. */
@Composable
fun QuietButton(label: String, modifier: Modifier = Modifier, icon: ImageVector? = null, onClick: () -> Unit) {
    Row(
        modifier.height(54.dp).clip(RoundedCornerShape(50)).background(Surface2).press(onClick).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = Ink, modifier = Modifier.padding(end = 8.dp).size(18.dp))
        Text(label, color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
}

/** A thin line between rows. */
@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Line))
}

/** A small grey heading above a group of rows. */
@Composable
fun GroupLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = Small, modifier = modifier.padding(top = 28.dp, bottom = 8.dp))
}

/** One row of a settings-style list: a title, an optional line under it, and something on the right. */
@Composable
fun ListRow(
    title: String,
    detail: String? = null,
    trailing: String? = null,
    trailingColor: Color = Muted,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.press(onClick) else Modifier).padding(vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = Body, modifier = Modifier.padding(end = 16.dp).size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = RowTitle)
            if (detail != null) Text(detail, style = BodyText.copy(fontSize = 14.sp, lineHeight = 20.sp), modifier = Modifier.padding(top = 2.dp))
        }
        if (trailing != null) Text(trailing, color = trailingColor, fontSize = 14.sp, modifier = Modifier.padding(start = 12.dp))
        if (onClick != null) Icon(Glyph.Chevron, contentDescription = null, tint = Muted, modifier = Modifier.padding(start = 4.dp).size(20.dp))
    }
}

/** A grey block that breathes, standing in for content that is loading. */
@Composable
fun Skeleton(modifier: Modifier) {
    val pulse by rememberInfiniteTransition(label = "skeleton").animateFloat(
        0.35f, 0.8f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "alpha",
    )
    Box(modifier.alpha(pulse).background(Surface2, RoundedCornerShape(8.dp)))
}

/** A dot in the brand gradient that pulses: the marker of a live call. */
@Composable
fun LiveDot(size: Dp = 10.dp) {
    val pulse by rememberInfiniteTransition(label = "live").animateFloat(
        0.35f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "alpha",
    )
    Box(Modifier.size(size).alpha(pulse).background(BrandSweep, CircleShape))
}

/** The full-screen message for "nothing here" and "something went wrong". */
@Composable
fun Blank(icon: ImageVector, title: String, body: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).background(Surface1, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Body, modifier = Modifier.size(26.dp))
        }
        Text(title, style = TitleM, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 20.dp))
        Text(body, style = BodyText, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
        if (action != null) QuietButton(action, Modifier.padding(top = 24.dp), onClick = onAction)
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
