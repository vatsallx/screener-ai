package com.screenerai.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.screenerai.BuildConfig
import com.screenerai.call.CallPopup

/** Which of the four things the app needs have been switched on. */
data class SetupStatus(val screening: Boolean, val popup: Boolean, val phone: Boolean, val notify: Boolean) {
    val complete get() = screening && popup && phone && notify

    companion object {
        fun read(context: Context) = SetupStatus(
            screening = context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_CALL_SCREENING),
            popup = Settings.canDrawOverlays(context),
            phone = listOf(Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.READ_PHONE_STATE)
                .all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED },
            notify = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
        )
    }
}

/** Opens the phone's dialer with a code typed in. The user presses call themselves. */
private fun dial(context: Context, code: String) {
    context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(code))))
}

// ---- Screen 3: setup -----------------------------------------------------------

@Composable
fun SetupScreen(resumeTick: Int, onBack: () -> Unit, padding: PaddingValues) {
    val context = LocalContext.current
    // Re-read the switches every time the user comes back from a settings page.
    val status = remember(resumeTick) { SetupStatus.read(context) }

    val askRole = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    val askPhone = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    Column(Modifier.fillMaxSize().padding(padding)) {
        BackBar("Calls", onBack)
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                val done = listOf(status.screening, status.popup, status.phone, status.notify).count { it }
                Text("Setup", fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
                Text(
                    if (status.complete) "All four switches are on. Call forwarding is the last step."
                    else "$done of 4 switches are on. Then call forwarding.",
                    color = Muted, fontSize = 15.sp,
                )
                // A bar that fills as the switches are turned on.
                Box(Modifier.padding(top = 12.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(Raised)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(done / 4f).background(if (status.complete) Good else Amber))
                }
            }
            item {
                Step(
                    title = "Spot unknown callers",
                    body = "Lets Android tell Screener AI when a number that is not in your contacts calls.",
                    done = status.screening,
                    action = "Allow",
                ) {
                    askRole.launch(
                        context.getSystemService(RoleManager::class.java)
                            .createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
                    )
                }
            }
            item {
                Step(
                    title = "Show the popup over a call",
                    body = "Lets the \"Send to AI\" button appear on top of the incoming call screen.",
                    done = status.popup,
                    action = "Open settings",
                ) {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName))
                    )
                }
            }
            item {
                Step(
                    title = "End the call for you",
                    body = "Lets Screener AI hang up the ringing call when you tap \"Send to AI\".",
                    done = status.phone,
                    action = "Allow",
                ) {
                    askPhone.launch(arrayOf(Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.READ_PHONE_STATE))
                }
            }
            item {
                Step(
                    title = "Tell you the result",
                    body = "Sends a notification with who rang and what they wanted, once the AI has taken the message.",
                    done = status.notify,
                    action = "Allow",
                ) {
                    askPhone.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                }
            }
            item {
                Panel {
                    Text("Call forwarding", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                    Text(
                        "Tells your mobile network to send callers to the AI when you are busy or do not answer. " +
                            "Each button opens your dialer with a code typed in. Press call to confirm.",
                        color = Muted, fontSize = 14.sp, lineHeight = 20.sp,
                        modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
                    )
                    val number = BuildConfig.FORWARDING_NUMBER
                    if (number.isBlank()) {
                        Text("No forwarding number was set when this app was built.", color = Urgent, fontSize = 14.sp)
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { dial(context, "**004*$number#") }) { Text("Turn on") }
                            OutlinedButton(onClick = { dial(context, "##004#") }) { Text("Turn off") }
                            OutlinedButton(onClick = { dial(context, "*#67#") }) { Text("Check") }
                        }
                    }
                }
            }
            item {
                Panel {
                    Text("Try the popup", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                    Text(
                        "Shows the popup with a made up number, without a real call.",
                        color = Muted, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
                    )
                    OutlinedButton(
                        enabled = status.popup,
                        onClick = { CallPopup.show(context.applicationContext, "+91 90000 00000", preview = true) },
                    ) { Text("Show popup") }
                }
            }
        }
    }
}

@Composable
private fun Panel(content: @Composable () -> Unit) {
    Surface(modifier = Modifier.fillMaxWidth().softShadow(), shape = RoundedCornerShape(20.dp), color = CardFill, border = androidx.compose.foundation.BorderStroke(1.dp, Line)) {
        Column(Modifier.padding(18.dp)) { content() }
    }
}

@Composable
private fun Step(title: String, body: String, done: Boolean, action: String, onAction: () -> Unit) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // A green tick once the switch is on; an empty ring until then.
            Box(
                Modifier.size(26.dp).background(if (done) Good else Color.Transparent, CircleShape)
                    .border(2.dp, if (done) Good else Line, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (done) Icon(Glyph.Check, contentDescription = "On", tint = Color.White, modifier = Modifier.size(16.dp))
            }
            Text(
                title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
                color = if (done) Body else Ink, modifier = Modifier.weight(1f).padding(start = 12.dp),
            )
            if (done) Text("On", color = Good, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
        // Once a step is on, it shrinks to one line so the eye goes to what is left.
        if (!done) {
            Text(body, color = Muted, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 8.dp))
            Button(onClick = onAction, modifier = Modifier.padding(top = 12.dp)) { Text(action) }
        }
    }
}
