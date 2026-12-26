package com.screenerai.ui

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.provider.ContactsContract
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.screenerai.data.CallsApi
import com.screenerai.data.LiveCall
import com.screenerai.data.ScreenedCall
import kotlinx.coroutines.delay

private val CardShape = RoundedCornerShape(20.dp)

/** A white card with a soft shadow. Every block on every screen sits in one. */
@Composable
private fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(modifier = modifier.fillMaxWidth().softShadow(), shape = CardShape, color = Color.White, content = content)
}

@Composable
private fun Message(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, color = Muted, textAlign = TextAlign.Center)
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

/** Opens another app (dialer, messages, contacts). If the phone has none, nothing happens. */
private fun open(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (e: Exception) {
        // No app on this phone can do it.
    }
}

// ---- Screen 1: the list of screened calls ------------------------------------

private val Filters = listOf("All", "Needs you", "Personal", "Delivery", "Sales", "Spam")

private fun matches(call: ScreenedCall, filter: String) = when (filter) {
    "Needs you" -> call.priority == "high"
    "All" -> true
    else -> call.verdict == filter.lowercase()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallListScreen(
    setupComplete: Boolean,
    onSetup: () -> Unit,
    live: LiveCall?,
    waitingForLive: Boolean,
    calls: List<ScreenedCall>?,
    error: String?,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onOpen: (ScreenedCall) -> Unit,
    padding: PaddingValues,
) {
    var filter by remember { mutableStateOf("All") }
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize().padding(padding),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { TopBar(setupComplete, onSetup) }
            // Shown only while the AI is on a call, or just after "Send to AI".
            if (live != null || waitingForLive) item(key = "live") { LiveCard(live) }
            when {
                calls == null && error == null ->
                    item { Text("Loading your calls", color = Muted, modifier = Modifier.padding(top = 40.dp, start = 4.dp)) }
                calls == null ->
                    item {
                        Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Could not reach the server", fontWeight = FontWeight.SemiBold)
                            Text(error ?: "", color = Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
                            TextButton(onClick = onRefresh) { Text("Try again") }
                        }
                    }
                calls.isEmpty() -> item { EmptyState() }
                else -> {
                    item { TodayCard(calls) }
                    item { FilterRow(filter, calls) { filter = it } }
                    val shown = calls.filter { matches(it, filter) }
                    if (shown.isEmpty()) item {
                        Text(
                            "No calls of this kind yet.", color = Muted, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(top = 28.dp),
                        )
                    }
                    shown.groupBy { dayLabel(it.createdAt) }.forEach { (day, onThatDay) ->
                        item(key = "day-$day") {
                            Column {
                                Text(
                                    day, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
                                )
                                Card {
                                    Column {
                                        onThatDay.forEachIndexed { index, call ->
                                            if (index > 0) Box(Modifier.padding(start = 70.dp).fillMaxWidth().height(1.dp).background(Line))
                                            CallRow(call) { onOpen(call) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Logo and name on the left; on the right, whether the phone is set up to screen. */
@Composable
private fun TopBar(setupComplete: Boolean, onSetup: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp)) {
        LogoMark(34)
        Text(
            "Screener", fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp,
            modifier = Modifier.padding(start = 10.dp).weight(1f),
        )
        val tint = if (setupComplete) Good else Color(0xFFB45309)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color.White)
                .clickable(onClick = onSetup)
                .padding(start = 10.dp, end = 12.dp, top = 7.dp, bottom = 7.dp),
        ) {
            Icon(Glyph.Shield, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
            Text(
                if (setupComplete) "Screening on" else "Finish setup", color = tint, fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 5.dp),
            )
        }
    }
}

/** The day at a glance: how many calls the AI took, how many need you, and the time it saved. */
@Composable
private fun TodayCard(calls: List<ScreenedCall>) {
    val today = calls.filter { dayLabel(it.createdAt) == "Today" }
    val needYou = today.count { it.priority == "high" }
    val quiet = today.count { it.priority == "low" }
    val seconds = today.sumOf { it.durationSeconds ?: 0 }
    Box(Modifier.fillMaxWidth().softShadow(24).clip(RoundedCornerShape(24.dp)).background(BrandSweep).padding(20.dp)) {
        Column {
            Text("TODAY", color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp, letterSpacing = 1.2.sp, fontWeight = FontWeight.SemiBold)
            Text(
                when (today.size) {
                    0 -> "All quiet so far"
                    1 -> "1 call screened"
                    else -> "${today.size} calls screened"
                },
                color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp,
                modifier = Modifier.padding(top = 2.dp),
            )
            Text(
                if (today.isEmpty()) "Unknown callers you send to the AI will show up here."
                else if (needYou > 0) "$needYou of them ${if (needYou == 1) "needs" else "need"} you now."
                else "Nothing needs you right now.",
                color = Color.White.copy(alpha = 0.9f), fontSize = 15.sp, modifier = Modifier.padding(top = 2.dp),
            )
            if (today.isNotEmpty()) {
                Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Stat("$needYou", "Need you", Modifier.weight(1f))
                    Stat("$quiet", "Can wait", Modifier.weight(1f))
                    Stat(if (seconds < 60) "${seconds}s" else "${seconds / 60}m ${seconds % 60}s", "Time saved", Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Column(modifier.background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(value, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Chips that narrow the list to one kind of call. Kinds with no calls are left out. */
@Composable
private fun FilterRow(selected: String, calls: List<ScreenedCall>, onSelect: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Filters.filter { it == "All" || calls.any { call -> matches(call, it) } }.forEach { name ->
            val on = name == selected
            val count = calls.count { matches(it, name) }
            Text(
                if (name == "All") "All" else "$name  $count",
                color = if (on) Color.White else Body,
                fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (on) Ink else Color.White)
                    .clickable { onSelect(name) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun EmptyState() {
    Column(Modifier.fillMaxWidth().padding(top = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        LogoMark(72)
        Text("No screened calls yet", fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = (-0.3).sp, modifier = Modifier.padding(top = 18.dp))
        Text(
            "When a number you do not know rings, tap Send to AI. The assistant takes a message and it lands here.",
            color = Muted, textAlign = TextAlign.Center, fontSize = 15.sp, lineHeight = 22.sp,
            modifier = Modifier.padding(top = 6.dp, start = 24.dp, end = 24.dp),
        )
    }
}

/**
 * The conversation the AI is having right now, growing line by line.
 * Before the first line arrives it says so, so the user knows it is working:
 * the first lines only show once the caller has finished their first sentence.
 */
@Composable
private fun LiveCard(live: LiveCall?) {
    val pulse by rememberInfiniteTransition(label = "live").animateFloat(
        initialValue = 1f, targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "dot",
    )
    Surface(
        modifier = Modifier.fillMaxWidth().softShadow(),
        shape = CardShape, color = Color.White, border = BorderStroke(1.5.dp, Urgent.copy(alpha = 0.35f)),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).alpha(pulse).background(Urgent, CircleShape))
                Text(
                    "LIVE", color = Urgent, fontSize = 12.sp, letterSpacing = 1.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp, end = 8.dp),
                )
                Text("The AI is talking to your caller", color = Muted, fontSize = 13.sp)
            }
            if (live == null || live.lines.isEmpty()) {
                Text(
                    "Waiting for the caller to speak. Their words appear here as they say them.",
                    color = Body, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 8.dp),
                )
            } else {
                live.lines.forEach { line -> Bubble(line.message, line.fromCaller) }
            }
        }
    }
}

@Composable
private fun CallRow(call: ScreenedCall, onClick: () -> Unit) {
    Row(Modifier.clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.Top) {
        Avatar(call.title, call.verdict, size = 44)
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    call.title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 10.dp),
                )
                Text(clockTime(call.createdAt), color = Muted, fontSize = 13.sp)
            }
            Text(
                call.shortLine, color = Body, fontSize = 14.sp, lineHeight = 20.sp, maxLines = 2,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (call.priority == "high") UrgentPill()
                VerdictPill(call.verdict)
                Text(
                    if (call.isTestCall) "Test call" else prettyNumber(call.callerNumber).orEmpty(),
                    color = Muted, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        Icon(Glyph.Chevron, contentDescription = null, tint = Color(0xFFC3C7D3), modifier = Modifier.padding(start = 4.dp, top = 10.dp).size(20.dp))
    }
}

// ---- Screen 2: one call, with summary and transcript --------------------------

@Composable
fun CallDetailScreen(call: ScreenedCall?, error: String?, onBack: () -> Unit, padding: PaddingValues) {
    Column(Modifier.fillMaxSize().padding(padding)) {
        BackBar("Calls", onBack)
        when {
            call == null && error == null -> Message("Loading")
            call == null -> Message("Could not load this call.\n$error", "Back", onBack)
            else -> CallDetail(call)
        }
    }
}

/** The round back button at the top of the inner screens. */
@Composable
fun BackBar(label: String, onBack: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 6.dp).clip(RoundedCornerShape(50)).clickable(onClick = onBack),
    ) {
        Box(Modifier.size(38.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Glyph.Back, contentDescription = "Back", tint = Ink, modifier = Modifier.size(20.dp))
        }
        Text(label, color = Body, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 10.dp, end = 14.dp))
    }
}

@Composable
private fun CallDetail(call: ScreenedCall) {
    val context = LocalContext.current
    val number = call.callerNumber?.takeIf { !call.isTestCall && it.isNotBlank() }
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Avatar(call.title, call.verdict, size = 76)
                Text(
                    call.title, fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp),
                )
                Text(
                    listOfNotNull(
                        if (call.isTestCall) "Test call" else prettyNumber(call.callerNumber),
                        friendlyTime(call.createdAt).takeIf { it.isNotEmpty() },
                        call.durationSeconds?.let { spokenLength(it) },
                    ).joinToString("  ·  "),
                    color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (number != null) item {
            // Each of these hands over to another app on the phone. Nothing is sent without the user.
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Action("Call back", Glyph.Phone, primary = true, modifier = Modifier.weight(1.3f)) {
                    open(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
                }
                Action("Text", Glyph.Chat, primary = false, modifier = Modifier.weight(1f)) {
                    open(context, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")))
                }
                Action("Save", Glyph.PersonAdd, primary = false, modifier = Modifier.weight(1f)) {
                    open(
                        context,
                        Intent(ContactsContract.Intents.Insert.ACTION).apply {
                            type = ContactsContract.RawContacts.CONTENT_TYPE
                            putExtra(ContactsContract.Intents.Insert.PHONE, number)
                            call.callerName?.takeIf { it.isNotBlank() && it != "Not given" }?.let {
                                putExtra(ContactsContract.Intents.Insert.NAME, it)
                            }
                        },
                    )
                }
            }
        }
        if (call.nextStep != null) item {
            // The AI's suggestion, first, because it is what the person came for.
            Row(
                Modifier.fillMaxWidth().clip(CardShape).background(if (call.priority == "high") Color(0xFFFDE8E8) else BrandSoft).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(36.dp).background(if (call.priority == "high") Urgent else Brand, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(Glyph.Bolt, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp)) }
                Column(Modifier.padding(start = 12.dp)) {
                    Text("WHAT TO DO", color = if (call.priority == "high") Urgent else Brand, fontSize = 11.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Bold)
                    Text(call.nextStep, color = Ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 23.sp)
                }
            }
        }
        item {
            Card {
                Column(Modifier.padding(18.dp)) {
                    Label("The message")
                    Text(call.summary ?: "No summary for this call.", fontSize = 17.sp, lineHeight = 25.sp, color = Ink)
                    val reason = call.purpose?.takeIf { it.isNotBlank() && it != "Not given" }
                    if (reason != null) {
                        Spacer(Modifier.height(14.dp))
                        Label("Why they called")
                        Text(reason, fontSize = 15.sp, lineHeight = 22.sp, color = Body)
                    }
                }
            }
        }
        item {
            // The AI's two judgements about this call, side by side.
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val (tint, text) = verdictColors(call.verdict)
                Read("Kind of call", verdictLabel(call.verdict), verdictIcon(call.verdict), tint, text, Modifier.weight(1f))
                val urgent = call.priority == "high"
                Read(
                    "How soon", priorityLabel(call.priority), Glyph.Bolt,
                    if (urgent) Color(0xFFFDE8E8) else Color(0xFFEDEEF3), if (urgent) Urgent else Color(0xFF545B6E), Modifier.weight(1f),
                )
            }
        }
        if (call.hasRecording) item { RecordingPlayer(call.id) }
        item {
            Card {
                Column(Modifier.padding(18.dp)) {
                    Label("Conversation")
                    if (call.conversation.isEmpty()) Text("Nothing was said.", color = Muted)
                    call.conversation.forEach { turn -> Bubble(turn.message, turn.fromCaller) }
                }
            }
        }
    }
}

/** One of the buttons under the caller's name. */
@Composable
private fun Action(label: String, icon: ImageVector, primary: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier = modifier
            .then(if (primary) Modifier else Modifier.softShadow(16))
            .clip(RoundedCornerShape(16.dp))
            .background(if (primary) Brand else Color.White)
            .clickable(onClick = onClick)
            .height(52.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (primary) Color.White else Brand, modifier = Modifier.size(18.dp))
        Text(
            label, color = if (primary) Color.White else Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 7.dp),
        )
    }
}

/** One of the AI's judgements: a small icon, what it is about, and the answer. */
@Composable
private fun Read(label: String, value: String, icon: ImageVector, tint: Color, text: Color, modifier: Modifier) {
    Surface(modifier = modifier.softShadow(), shape = CardShape, color = Color.White) {
        Column(Modifier.padding(16.dp)) {
            Box(Modifier.size(32.dp).background(tint, CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = text, modifier = Modifier.size(16.dp))
            }
            Text(label, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
            Text(value, color = Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Plays the recording of the call. The audio is fetched from our server when Play is tapped. */
@Composable
private fun RecordingPlayer(callId: String) {
    val context = LocalContext.current
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    // One of: idle, loading, playing, paused, error
    var state by remember { mutableStateOf("idle") }
    var position by remember { mutableIntStateOf(0) }
    var duration by remember { mutableIntStateOf(0) }

    // Stop and free the player when leaving the page.
    DisposableEffect(callId) {
        onDispose { player?.release(); player = null }
    }
    // While playing, move the progress bar five times a second.
    LaunchedEffect(state) {
        while (state == "playing") {
            position = player?.currentPosition ?: 0
            delay(200)
        }
    }

    fun toggle() {
        when (state) {
            "playing" -> { player?.pause(); state = "paused" }
            "paused" -> { player?.start(); state = "playing" }
            "loading" -> {}
            else -> {
                state = "loading"
                try {
                    player?.release()
                    player = MediaPlayer().apply {
                        setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                        setDataSource(context, Uri.parse(CallsApi.recordingUrl(callId)), CallsApi.authHeaders())
                        setOnPreparedListener { duration = it.duration; it.start(); state = "playing" }
                        setOnCompletionListener { it.seekTo(0); position = 0; state = "paused" }
                        setOnErrorListener { _, _, _ -> state = "error"; true }
                        prepareAsync()
                    }
                } catch (e: Exception) {
                    state = "error"
                }
            }
        }
    }

    fun clock(ms: Int) = "%d:%02d".format(ms / 60000, (ms / 1000) % 60)

    Card {
        Column(Modifier.padding(18.dp)) {
            Label("Recording")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(46.dp).clip(CircleShape).background(Brand).clickable { toggle() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (state == "playing") Glyph.Pause else Glyph.Play,
                        contentDescription = if (state == "playing") "Pause" else "Play",
                        tint = Color.White, modifier = Modifier.size(22.dp).alpha(if (state == "loading") 0.5f else 1f),
                    )
                }
                Column(Modifier.padding(start = 14.dp).weight(1f)) {
                    // The track, filled up to where the playback has reached.
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(BrandSoft)) {
                        Box(
                            Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f)
                                .background(Brand)
                        )
                    }
                    Text(
                        when {
                            state == "loading" -> "Fetching the recording"
                            duration > 0 -> clock(position) + " / " + clock(duration)
                            else -> "Hear the call as it happened"
                        },
                        color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            if (state == "error") {
                Text("Could not play the recording.", color = Urgent, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text.uppercase(), color = Muted, fontSize = 11.sp, letterSpacing = 1.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

// The caller is on the left and the assistant on the right, the way a
// messaging app shows the other person and you.
@Composable
private fun Bubble(message: String, fromCaller: Boolean) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalAlignment = if (fromCaller) Alignment.Start else Alignment.End,
    ) {
        Text(
            if (fromCaller) "Caller" else "Screener AI", color = Muted, fontSize = 11.sp,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
        Box(
            Modifier
                .widthIn(max = 280.dp)
                .background(
                    if (fromCaller) Color(0xFFF1F2F6) else Brand,
                    RoundedCornerShape(
                        topStart = 18.dp, topEnd = 18.dp,
                        bottomStart = if (fromCaller) 5.dp else 18.dp,
                        bottomEnd = if (fromCaller) 18.dp else 5.dp,
                    ),
                )
                .padding(horizontal = 13.dp, vertical = 9.dp)
        ) {
            Text(message, fontSize = 15.sp, lineHeight = 21.sp, color = if (fromCaller) Ink else Color.White)
        }
    }
}
