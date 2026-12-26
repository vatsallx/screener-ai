package com.screenerai.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.screenerai.BuildConfig

/** The Settings tab: the four permissions, notifications, and what the app is. */
@Composable
fun SettingsScreen(status: SetupStatus, onReplayIntro: () -> Unit, padding: PaddingValues) {
    val context = LocalContext.current
    val steps = setupSteps(status)
    LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 32.dp)) {
        item {
            Text("Settings", style = TitleXL)
            Text(
                if (status.complete) "Everything Screener needs is switched on." else "Screener needs ${steps.count { !it.done }} more thing${if (steps.count { !it.done } == 1) "" else "s"} switched on.",
                style = BodyText, modifier = Modifier.padding(top = 4.dp),
            )
        }

        item {
            GroupLabel("What Screener is allowed to do")
            steps.forEachIndexed { index, step ->
                if (index > 0) Hairline()
                if (step.done) ListRow(step.title, trailing = "On", trailingColor = Good)
                else ListRow(step.title, step.why, trailing = "Off", trailingColor = Urgent, onClick = step.ask)
            }
        }

        item {
            GroupLabel("Notifications")
            ListRow("Sounds and alerts", "Urgent calls ring. Spam and sales arrive silently.") {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                )
            }
        }

        item {
            GroupLabel("Your data")
            ListRow("Where calls are kept", "Messages are kept on your own server. Recordings stay with the voice service and play through your server.")
            Hairline()
            ListRow("Numbers on screen", "Only three digits of a caller's number are shown. Call back uses the full one.")
        }

        item {
            GroupLabel("About")
            ListRow("See the introduction again", onClick = onReplayIntro)
            Hairline()
            ListRow("Version", trailing = BuildConfig.VERSION_NAME)
        }
    }
}
