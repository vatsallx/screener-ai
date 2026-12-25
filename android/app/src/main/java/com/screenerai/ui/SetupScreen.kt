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
import androidx.compose.foundation.BorderStroke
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

/** Which of the three things the app needs have been switched on. */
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
        TextButton(onClick = onBack, modifier = Modifier.padding(start = 4.dp, top = 4.dp)) { Text("‹  All calls") }
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text("Setup", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text("Four switches on this phone, then call forwarding.", color = Muted, fontSize = 15.sp)
            }
            item {
                Step(
                    title = "1. Spot unknown callers",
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
                    title = "2. Show the popup over a call",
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
                    title = "3. End the call for you",
                    body = "Lets Screener AI hang up the ringing call when you tap \"Send to AI\".",
                    done = status.phone,
                    action = "Allow",
                ) {
                    askPhone.launch(arrayOf(Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.READ_PHONE_STATE))
                }
            }
            item {
                Step(
                    title = "4. Tell you the result",
                    body = "Sends a notification with who rang and what they wanted, once the AI has taken the message.",
                    done = status.notify,
                    action = "Allow",
                ) {
                    askPhone.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                }
            }
            item {
                Panel {
                    Text("5. Call forwarding", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                    Text(
                        "Tells your mobile network to send callers to the AI when you are busy or do not answer. " +
                            "Each button opens your dialer with a code typed in. Press call to confirm.",
                        color = Muted, fontSize = 14.sp, lineHeight = 20.sp,
                        modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
                    )
                    val number = BuildConfig.FORWARDING_NUMBER
                    if (number.isBlank()) {
                        Text("No forwarding number was set when this app was built.", color = Color(0xFFB42318), fontSize = 14.sp)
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
                        onClick = { CallPopup.show(context.applicationContext, "+91 90000 00000") },
                    ) { Text("Show popup") }
                }
            }
        }
    }
}

@Composable
private fun Panel(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = Color.White,
        border = BorderStroke(1.dp, Line),
    ) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

@Composable
private fun Step(title: String, body: String, done: Boolean, action: String, onAction: () -> Unit) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp,
                color = if (done) Muted else Ink, modifier = Modifier.weight(1f),
            )
            Text(
                if (done) "✓ On" else "Off",
                color = if (done) Color(0xFF067647) else Color(0xFFB42318),
                fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
            )
        }
        // Once a step is on, it shrinks to one line so the eye goes to what is left.
        if (!done) {
            Text(body, color = Muted, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 2.dp))
            Button(onClick = onAction, modifier = Modifier.padding(top = 12.dp)) { Text(action) }
        }
    }
}
