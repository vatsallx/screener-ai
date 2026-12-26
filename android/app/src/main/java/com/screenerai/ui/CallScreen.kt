package com.screenerai.ui

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.provider.CalendarContract
import android.provider.ContactsContract
import androidx.compose.runtime.produceState
import com.screenerai.data.Busy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.screenerai.data.CallsApi
import com.screenerai.data.ScreenedCall
import kotlinx.coroutines.delay

private val Side = 24.dp

/** "Sun 27 Dec, 8:00 pm" */
private fun meetingTime(at: Long): String =
    java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM, h:mm a")).replace("AM", "am").replace("PM", "pm")

private fun open(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
        // No app on the phone can do this. Nothing to show.
    }
}

/** One call: what to do about it first, then what was said. */
@Composable
fun CallScreen(call: ScreenedCall?, error: String?, onBack: () -> Unit, padding: PaddingValues) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().padding(padding)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
            Box(Modifier.size(48.dp).clip(CircleShape).press(onBack), contentAlignment = Alignment.Center) {
                Icon(Glyph.Back, contentDescription = "Back", tint = Ink, modifier = Modifier.size(22.dp))
            }
        }
        when {
            call == null && error != null -> Blank(Glyph.Help, "Can't open this call", "Check your connection and go back to try again.")
            call == null -> Column(Modifier.padding(horizontal = Side, vertical = 12.dp)) {
                Skeleton(Modifier.width(220.dp).height(28.dp))
                Skeleton(Modifier.padding(top = 12.dp).width(160.dp).height(14.dp))
                Skeleton(Modifier.padding(top = 32.dp).fillMaxWidth().height(54.dp))
                Skeleton(Modifier.padding(top = 32.dp).fillMaxWidth().height(90.dp))
            }
            else -> LazyColumn(contentPadding = PaddingValues(start = Side, end = Side, bottom = 40.dp)) {
                item {
                    val urgent = call.priority == "high"
                    Avatar(call.verdict, urgent, 56.dp, call.callerName)
                    Text(call.title, style = TitleL, modifier = Modifier.padding(top = 16.dp))
                    Text(
                        listOfNotNull(
                            if (urgent) null else verdictLabel(call.verdict),
                            friendlyTime(call.createdAt).ifBlank { null },
                            prettyNumber(call.callerNumber),
                        ).joinToString("  ·  "),
                        style = Small, modifier = Modifier.padding(top = 6.dp),
                    )

                    // The answer. Everything else on the page is there to back it up.
                    if (urgent) Row(Modifier.padding(top = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.padding(end = 8.dp).size(7.dp).background(Urgent, CircleShape))
                        Text("Needs you now", color = Urgent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    Text(
                        call.nextStep ?: call.shortLine,
                        style = TitleM.copy(fontSize = 24.sp, lineHeight = 31.sp),
                        modifier = Modifier.padding(top = if (urgent) 6.dp else 28.dp),
                    )
                    if (call.summary != null) Text(call.summary, style = BodyText.copy(fontSize = 16.sp, lineHeight = 24.sp), modifier = Modifier.padding(top = 10.dp))

                    // The caller asked for a time: show it, whether it is clear, and a way to keep it.
                    if (call.meetingAt != null) {
                        val free by produceState<Boolean?>(null, call.id) {
                            value = withContext(Dispatchers.IO) { Busy.isFree(context, call.meetingAt) }
                        }
                        val what = call.meetingWhat?.replaceFirstChar { it.uppercase() } ?: "Asked to meet"
                        Row(
                            Modifier.padding(top = 20.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Surface1)
                                .press {
                                    open(
                                        context,
                                        Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                                            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, call.meetingAt)
                                            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, call.meetingAt + 3600 * 1000)
                                            .putExtra(CalendarContract.Events.TITLE, "$what with ${call.title}"),
                                    )
                                }
                                .padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("$what  ·  ${meetingTime(call.meetingAt)}", style = RowTitle)
                                Text(
                                    when (free) {
                                        true -> "You're free then. Tap to add it to your calendar."
                                        false -> "You have something then. Tap to add it anyway."
                                        null -> "Tap to add it to your calendar."
                                    },
                                    style = BodyText.copy(fontSize = 14.sp, lineHeight = 20.sp), modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                            Icon(Glyph.Chevron, contentDescription = null, tint = Muted, modifier = Modifier.size(20.dp))
                        }
                    }

                    if (call.callerNumber != null) {
                        Row(Modifier.padding(top = 28.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryButton("Call back", Modifier.weight(1.3f), Glyph.Phone) {
                                open(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + call.callerNumber)))
                            }
                            QuietButton("Text", Modifier.weight(1f)) {
                                open(context, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + call.callerNumber)))
                            }
                            QuietButton("Save", Modifier.weight(1f)) {
                                open(
                                    context,
                                    Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI)
                                        .putExtra(ContactsContract.Intents.Insert.PHONE, call.callerNumber)
                                        .putExtra(ContactsContract.Intents.Insert.NAME, call.callerName?.takeIf { it != "Not given" }),
                                )
                            }
                        }
                    }
                }

                // The call itself, for the one time in ten you want to check. Closed until asked for.
                if (call.hasRecording || call.conversation.isNotEmpty()) item {
                    var shown by rememberSaveable(call.id) { mutableStateOf(false) }
                    Column(Modifier.padding(top = 32.dp).animateContentSize()) {
                        Hairline()
                        Row(Modifier.fillMaxWidth().press { shown = !shown }.padding(vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (shown) "Hide the call" else "Hear or read the call", style = RowTitle, modifier = Modifier.weight(1f))
                            call.durationSeconds?.let { Text(spokenLength(it), style = Small) }
                            Icon(Glyph.Chevron, contentDescription = null, tint = Muted, modifier = Modifier.padding(start = 6.dp).size(20.dp).rotate(if (shown) 90f else 0f))
                        }
                        if (shown) {
                            if (call.hasRecording) RecordingPlayer(call.id, call.durationSeconds)
                            Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                call.conversation.forEach { Bubble(it) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Plays the recording of the call. The audio is fetched from our server when Play is tapped. */
@Composable
private fun RecordingPlayer(callId: String, seconds: Int?) {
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

    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Surface1).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(Ink).press { toggle() }, contentAlignment = Alignment.Center) {
            Icon(
                if (state == "playing") Glyph.Pause else Glyph.Play,
                contentDescription = if (state == "playing") "Pause" else "Play",
                tint = if (state == "loading") Muted else Paper, modifier = Modifier.size(20.dp),
            )
        }
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            // The track, filled up to where the playback has reached.
            Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50)).background(Line)) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f)
                        .background(Ink)
                )
            }
            Text(
                when (state) {
                    "idle" -> seconds?.let { clock(it * 1000) } ?: "Recording"
                    "loading" -> "Loading"
                    "error" -> "This recording could not be played"
                    else -> clock(position) + " of " + clock(duration)
                },
                style = Small, modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}
