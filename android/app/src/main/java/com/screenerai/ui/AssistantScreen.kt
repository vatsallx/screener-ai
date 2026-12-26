package com.screenerai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.screenerai.data.Busy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.screenerai.call.CallPopup

/** The Assistant tab: what callers hear, how she behaves, and the switch that sends callers to her. */
@Composable
fun AssistantScreen(status: SetupStatus, padding: PaddingValues) {
    val context = LocalContext.current
    LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 32.dp)) {
        item { Text("Assistant", style = TitleXL) }

        item {
            Column(Modifier.padding(top = 24.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Surface1).padding(24.dp)) {
                VoiceWave(Modifier.fillMaxWidth().height(44.dp))
                Text("\u201CHi, this is an AI assistant taking a message. Who's calling, and what's it about?\u201D", style = TitleM.copy(lineHeight = 28.sp), modifier = Modifier.padding(top = 24.dp))
                Text("English  ·  Hindi  ·  both at once", style = Small, modifier = Modifier.padding(top = 14.dp))
            }
        }

        item {
            Row(Modifier.padding(top = 8.dp).height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat("20 sec", "typical call", Modifier.weight(1f))
                Stat("1", "follow-up, at most", Modifier.weight(1f))
                Stat("0", "facts about you shared", Modifier.weight(1f))
            }
        }

        item {
            GroupLabel("Call forwarding")
            if (forwardingNumber.isBlank()) {
                Text("This copy of the app was built without a forwarding number.", style = BodyText)
            } else {
                ListRow("Turn on", "Opens your dialer with the code. Press call.") { forwardingOn(context) }
                Hairline()
                ListRow("Check") { forwardingCheck(context) }
                Hairline()
                ListRow("Turn off") { forwardingOff(context) }
            }
        }

        item {
            GroupLabel("Calendar")
            var on by remember { mutableStateOf(Busy.isOn(context)) }
            val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                if (granted) { Busy.setOn(context, true); on = true }
            }
            ListRow(
                "Check times callers ask for",
                "Should work, or may not. Never why, never a yes.",
                trailing = if (on) "On" else "Off", trailingColor = if (on) Good else Muted,
            ) {
                when {
                    on -> { Busy.setOn(context, false); on = false }
                    Busy.allowed(context) -> { Busy.setOn(context, true); on = true }
                    else -> ask.launch(Manifest.permission.READ_CALENDAR)
                }
            }
        }

        item {
            GroupLabel("Popup")
            ListRow("Preview it", if (status.popup) null else "Allow it in Settings first.") {
                if (status.popup) CallPopup.show(context.applicationContext, "+919000000000", preview = true)
            }
        }
    }
}

/** One number and what it counts. */
@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Column(modifier.fillMaxHeight().clip(RoundedCornerShape(20.dp)).background(Surface1).padding(16.dp)) {
        Text(value, style = TitleM)
        Text(label, style = Small, modifier = Modifier.padding(top = 2.dp))
    }
}
