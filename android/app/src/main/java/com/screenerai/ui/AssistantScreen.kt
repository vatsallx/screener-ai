package com.screenerai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
        item {
            Text("Assistant", style = TitleXL)
            Text("She answers the callers you send her, takes a message and hangs up.", style = BodyText, modifier = Modifier.padding(top = 4.dp))
        }

        item {
            GroupLabel("What callers hear first")
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Surface1).padding(22.dp)) {
                Text("\u201CHi, this is an AI assistant taking a message. Who's calling, and what's it about?\u201D", style = TitleM.copy(lineHeight = 28.sp))
                Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("English  ·  Hindi  ·  a mix of both", style = Small)
                }
            }
        }

        item {
            GroupLabel("How she handles a call")
            ListRow("Asks who and why", "Then one follow-up at most, chosen for the caller.")
            Hairline()
            ListRow("Says the message back", "So the caller knows it was heard, then says goodbye.")
            Hairline()
            ListRow("Keeps it under a minute", "Most calls take about twenty seconds.")
            Hairline()
            ListRow("Gives nothing away", "Not your name, not where you are, not when you'll be free.")
        }

        item {
            GroupLabel("Sending callers to her")
            if (forwardingNumber.isBlank()) {
                Text("This copy of the app was built without a forwarding number.", style = BodyText)
            } else {
                Text(
                    "Your mobile network does the sending, so it is switched on with a code. Each row opens your dialer with the code typed in. Press call to confirm.",
                    style = BodyText, modifier = Modifier.padding(bottom = 4.dp),
                )
                ListRow("Turn forwarding on", "Calls you cut or miss go to the assistant.") { forwardingOn(context) }
                Hairline()
                ListRow("Check forwarding", "Ask your network where calls go now.") { forwardingCheck(context) }
                Hairline()
                ListRow("Turn forwarding off", "Calls you cut simply end.") { forwardingOff(context) }
            }
        }

        item {
            GroupLabel("Try it")
            ListRow(
                "Show the popup",
                if (status.popup) "With a made-up number. No call is placed." else "Allow Screener to show over calls first, in Settings.",
            ) { if (status.popup) CallPopup.show(context.applicationContext, "+919000000000", preview = true) }
        }
    }
}
