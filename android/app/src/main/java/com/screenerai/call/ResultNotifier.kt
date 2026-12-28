package com.screenerai.call

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import com.screenerai.MainActivity
import com.screenerai.data.CallsApi
import com.screenerai.data.ScreenedCall
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * After the user taps "Send to AI", or declines or misses an unknown call, waits for the AI to finish the call and
 * then shows a notification with who rang and what they wanted.
 *
 * Urgent calls make a sound and pop up. Spam and sales arrive silently.
 *
 * Limit: this waits inside the app for up to three minutes. If Android closes
 * the app in that time, no notification appears and the call is simply in the
 * list the next time the app is opened.
 */
object ResultNotifier {
    private const val TAG = "ScreenerAI"
    private const val URGENT = "urgent"
    private const val NORMAL = "results"
    private const val QUIET = "quiet"

    fun watch(context: Context, number: String) {
        val app = context.applicationContext
        val since = Instant.now().minusSeconds(20)
        CoroutineScope(Dispatchers.IO).launch {
            repeat(30) {
                delay(6_000)
                try {
                    val call = CallsApi.list().firstOrNull { it.matches(number, since) }
                    if (call != null && call.ready) {
                        show(app, call)
                        return@launch
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Could not check for the result: ${e.message}")
                }
            }
            Log.w(TAG, "Gave up waiting for the screened call's result")
        }
    }

    private fun digits(number: String?) = number.orEmpty().filter { it.isDigit() }.takeLast(10)

    private fun ScreenedCall.matches(number: String, since: Instant): Boolean {
        if (isTestCall) return false
        val started = try {
            Instant.parse(createdAt.orEmpty().replace("+00:00", "Z"))
        } catch (e: Exception) {
            return false
        }
        if (started.isBefore(since)) return false
        val mine = digits(number)
        val theirs = digits(callerNumber)
        return mine.isEmpty() || theirs.isEmpty() || mine == theirs
    }

    private fun show(context: Context, call: ScreenedCall) {
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "Result ready, but notifications are off")
            return
        }
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(URGENT, "Urgent calls", NotificationManager.IMPORTANCE_HIGH))
        manager.createNotificationChannel(NotificationChannel(NORMAL, "Screened calls", NotificationManager.IMPORTANCE_DEFAULT))
        manager.createNotificationChannel(NotificationChannel(QUIET, "Spam and sales", NotificationManager.IMPORTANCE_LOW))

        val channel = when (call.priority) {
            "high" -> URGENT
            "low" -> QUIET
            else -> NORMAL
        }
        val label = if (call.priority == "high") "Urgent" else call.verdict.replaceFirstChar { it.uppercase() }
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = Notification.Builder(context, channel)
            .setSmallIcon(com.screenerai.R.drawable.ic_stat_screener)
            .setColor(0xFF2E1E91.toInt())
            .setContentTitle("$label  ·  ${call.title}")
            .setContentText(call.shortLine)
            // Pulled down, the notification also says what the AI suggests doing.
            .setStyle(Notification.BigTextStyle().bigText(listOfNotNull(call.shortLine, call.nextStep?.let { "What to do: $it" }).joinToString("\n")))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        manager.notify(call.id.hashCode(), notification)
        Log.d(TAG, "Result notification shown (priority ${call.priority})")
    }
}
