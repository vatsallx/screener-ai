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
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.screenerai.BuildConfig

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

/** One thing the person has to allow, in words, with what to press. */
data class SetupStep(val title: String, val why: String, val button: String, val done: Boolean, val ask: () -> Unit)

/**
 * The four permissions, in the order they are asked for, each with the action
 * that opens the right Android screen. Used by onboarding and by Settings, so
 * the two can never disagree.
 */
@Composable
fun setupSteps(status: SetupStatus): List<SetupStep> {
    val context = LocalContext.current
    val askRole = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    val askPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    return listOf(
        SetupStep(
            "Spot unknown callers",
            "Android tells Screener when a number that isn't in your contacts is calling. Your contacts are never read.",
            "Allow", status.screening,
        ) {
            askRole.launch(context.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING))
        },
        SetupStep(
            "Show up over the call",
            "The Send to AI button appears on top of the ringing call, on the lock screen too.",
            "Open settings", status.popup,
        ) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName)))
        },
        SetupStep(
            "End the call for you",
            "When you tap Send to AI, Screener hangs up the ringing call so your network can pass the caller on.",
            "Allow", status.phone,
        ) {
            askPermissions.launch(arrayOf(Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.READ_PHONE_STATE))
        },
        SetupStep(
            "Tell you what they wanted",
            "A notification with who rang and what to do, about half a minute after the call.",
            "Allow", status.notify,
        ) {
            askPermissions.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        },
    )
}

/** The number callers are forwarded to. Empty if the app was built without one. */
val forwardingNumber: String get() = BuildConfig.FORWARDING_NUMBER

/** Opens the phone's dialer with a network code typed in. The person presses call themselves. */
fun dial(context: Context, code: String) {
    context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(code))))
}

fun forwardingOn(context: Context) = dial(context, "**004*$forwardingNumber#")
fun forwardingOff(context: Context) = dial(context, "##004#")
fun forwardingCheck(context: Context) = dial(context, "*#67#")
