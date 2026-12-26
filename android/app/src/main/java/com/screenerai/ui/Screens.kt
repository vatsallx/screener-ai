package com.screenerai.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.screenerai.data.CallsApi
import kotlinx.coroutines.delay
import android.net.Uri
import androidx.compose.material3.Button
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.screenerai.data.LiveCall
import com.screenerai.data.ScreenedCall

private val CardShape = RoundedCornerShape(16.dp)

@Composable
private fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CardShape,
        color = Color.White,
        border = BorderStroke(1.dp, Line),
        content = content,
    )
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

// ---- Screen 1: the list of screened calls ------------------------------------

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
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize().padding(padding),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Screened calls", fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = onSetup) { Text(if (setupComplete) "Setup" else "Finish setup") }
                }
                if (calls != null && calls.isNotEmpty()) {
                    val urgent = calls.count { it.priority == "high" && dayLabel(it.createdAt) == "Today" }
                    val today = calls.count { dayLabel(it.createdAt) == "Today" }
                    Text(
                        if (urgent > 0) "$today screened today  ·  $urgent urgent" else "$today screened today",
                        color = Muted, fontSize = 15.sp,
                    )
                }
            }
            // Shown only while the AI is on a call, or just after "Send to AI".
            if (live != null || waitingForLive) item(key = "live") { LiveCard(live) }
            when {
                calls == null && error == null ->
                    item { Text("Loading", color = Muted, modifier = Modifier.padding(top = 40.dp)) }
                calls == null ->
                    item {
                        Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Could not reach the server.", color = Muted)
                            Text(error ?: "", color = Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
                            TextButton(onClick = onRefresh) { Text("Try again") }
                        }
                    }
                    calls.isEmpty() ->
                    item {
                        Column(Modifier.fillMaxWidth().padding(top = 80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("No screened calls yet", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                            Text(
                                "When an unknown number rings, tap \"Send to AI\".\nThe message will show up here.",
                                color = Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                else -> calls.groupBy { dayLabel(it.createdAt) }.forEach { (day, onThatDay) ->
                    item(key = "day-$day") {
                        Text(
                            day.uppercase(), color = Muted, fontSize = 12.sp, letterSpacing = 0.8.sp,
                            fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                        )
                    }
                    items(onThatDay, key = { it.id }) { call -> CallRow(call) { onOpen(call) } }
                }
            }
        }
    }
}

/**
 * The conversation the AI is having right now, growing line by line.
 * Before the first line arrives it says so, so the user knows it is working:
 * the first lines only show once the caller has finished their first sentence.
 */
@Composable
private fun LiveCard(live: LiveCall?) {
    Card {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(Color(0xFFD92D20), CircleShape))
                Text(
                    "LIVE", color = Color(0xFFD92D20), fontSize = 12.sp, letterSpacing = 0.8.sp,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp, end = 8.dp),
                )
                Text("The AI is talking to the caller", color = Muted, fontSize = 13.sp)
            }
            if (live == null || live.lines.isEmpty()) {
                Text(
                    "Waiting for the caller to speak. Lines appear here as they are said.",
                    color = Muted, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 8.dp),
                )
            } else {
                live.lines.forEach { line -> Bubble(line.message, line.fromCaller) }
            }
        }
    }
}

@Composable
private fun CallRow(call: ScreenedCall, onClick: () -> Unit) {
    Card(Modifier.clickable(onClick = onClick)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
            Avatar(call.title, call.verdict, size = 42)
            Column(Modifier.padding(start = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        call.title,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 10.dp),
                    )
                    Text(clockTime(call.createdAt), color = Muted, fontSize = 13.sp)
                }
                Text(
                    call.shortLine,
                    color = Color(0xFF3B3F47),
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (call.priority == "high") UrgentPill()
                    VerdictPill(call.verdict)
                    Text(
                        if (call.isTestCall) "Test call" else prettyNumber(call.callerNumber).orEmpty(),
                        color = Muted, fontSize = 13.sp, maxLines = 1,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
    }
}

// ---- Screen 2: one call, with summary and transcript --------------------------

@Composable
fun CallDetailScreen(call: ScreenedCall?, error: String?, onBack: () -> Unit, padding: PaddingValues) {
    Column(Modifier.fillMaxSize().padding(padding)) {
        TextButton(onClick = onBack, modifier = Modifier.padding(start = 4.dp, top = 4.dp)) { Text("‹  All calls") }
        when {
            call == null && error == null -> Message("Loading")
            call == null -> Message("Could not load this call.\n$error", "Back", onBack)
            else -> CallDetail(call)
        }
    }
}

@Composable
private fun CallDetail(call: ScreenedCall) {
    val context = LocalContext.current
    val canCallBack = !call.isTestCall && !call.callerNumber.isNullOrBlank()
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Avatar(call.title, call.verdict, size = 72)
                Text(
                    call.title, fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 10.dp),
                )
                Text(
                    listOfNotNull(
                        if (call.isTestCall) "Test call" else prettyNumber(call.callerNumber),
                        friendlyTime(call.createdAt).takeIf { it.isNotEmpty() },
                        call.durationSeconds?.let { "$it sec" },
                    ).joinToString("  ·  "),
                    color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (call.priority == "high") UrgentPill()
                    VerdictPill(call.verdict)
                }
            }
        }
        if (canCallBack) item {
            // Opens the phone's dialer with the caller's number typed in.
            Button(
                onClick = { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + call.callerNumber))) },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("Call back", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
        }
        item {
            Card {
                Column(Modifier.padding(16.dp)) {
                    Label("Message")
                    Text(call.summary ?: "No summary for this call.", fontSize = 17.sp, lineHeight = 25.sp)
                    val reason = call.purpose?.takeIf { it.isNotBlank() && it != "Not given" }
                    if (reason != null) {
                        Spacer(Modifier.height(12.dp))
                        Label("Why they called")
                        Text(reason, fontSize = 15.sp, lineHeight = 22.sp, color = Color(0xFF3B3F47))
                    }
                }
            }
        }
        if (call.hasRecording) item { RecordingPlayer(call.id) }
        item {
            Card {
                Column(Modifier.padding(16.dp)) {
                    Label("Transcript")
                    if (call.conversation.isEmpty()) Text("Nothing was said.", color = Muted)
                    call.conversation.forEach { turn -> Bubble(turn.message, turn.fromCaller) }
                }
            }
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
        Column(Modifier.padding(16.dp)) {
            Label("Recording")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { toggle() }) {
                    Text(
                        when (state) {
                            "playing" -> "Pause"
                            "loading" -> "Loading"
                            else -> "Play"
                        }
                    )
                }
                LinearProgressIndicator(
                    progress = { if (duration > 0) position.toFloat() / duration else 0f },
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                )
                Text(
                    if (duration > 0) clock(position) + " / " + clock(duration) else "",
                    color = Muted, fontSize = 13.sp,
                )
            }
            if (state == "error") {
                Text("Could not play the recording.", color = Color(0xFFB42318), fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text.uppercase(), color = Muted, fontSize = 12.sp, letterSpacing = 0.8.sp, modifier = Modifier.padding(bottom = 6.dp))
}

@Composable
private fun Section(label: String, body: String) {
    Card {
        Column(Modifier.padding(16.dp)) {
            Label(label)
            Text(body, fontSize = 16.sp, lineHeight = 23.sp)
        }
    }
}

@Composable
// The caller is on the left and the assistant on the right, the way a
// messaging app shows the other person and you.
private fun Bubble(message: String, fromCaller: Boolean) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalAlignment = if (fromCaller) Alignment.Start else Alignment.End,
    ) {
        Text(if (fromCaller) "Caller" else "Screener AI", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
        Box(
            Modifier
                .widthIn(max = 280.dp)
                .background(
                    if (fromCaller) Color(0xFFF1F1EE) else Color(0xFFEEF2FF),
                    RoundedCornerShape(
                        topStart = 16.dp, topEnd = 16.dp,
                        bottomStart = if (fromCaller) 4.dp else 16.dp,
                        bottomEnd = if (fromCaller) 16.dp else 4.dp,
                    ),
                )
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(message, fontSize = 15.sp, lineHeight = 21.sp)
        }
    }
}
