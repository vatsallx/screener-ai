package com.screenerai.call

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.telecom.TelecomManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.graphics.Outline
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.TextView
import com.screenerai.R
import com.screenerai.MainActivity
import com.screenerai.data.LiveWatch

/**
 * The popup shown over an incoming call from an unknown number.
 *
 * It is a small window drawn on top of the phone's own incoming call screen
 * ("display over other apps"). It carries the lock screen fixes from the 2024
 * version: the window asks to be shown when locked and to turn the screen on.
 */
object CallPopup {
    private const val TAG = "ScreenerAI"
    private val main = Handler(Looper.getMainLooper())
    private var view: View? = null
    private var callback: TelephonyCallback? = null
    private var timeout: Runnable? = null

    // preview = true is the "Try the popup" button: no call is ringing, so there is no call to watch.
    fun show(context: Context, number: String, preview: Boolean = false) = main.post {
        if (!Settings.canDrawOverlays(context)) {
            Log.w(TAG, "Popup not shown: 'display over other apps' is off")
            return@post
        }
        hide(context)

        val popup = buildView(context, number)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT,
        ).apply {
            // Centre of the screen: clear of the answer and decline controls,
            // which sit at the top when unlocked and at the bottom when locked.
            gravity = Gravity.CENTER
            windowAnimations = 0
        }

        try {
            context.getSystemService(WindowManager::class.java).addView(popup, params)
            view = popup
            if (preview) giveUpAfterAWhile(context) else watchForCallEnd(context)
            Log.d(TAG, "Popup shown")
        } catch (e: Exception) {
            Log.e(TAG, "Popup could not be shown: ${e.message}")
        }
    }

    fun hide(context: Context) {
        val current = view ?: return
        view = null
        try {
            context.getSystemService(WindowManager::class.java).removeView(current)
        } catch (e: Exception) {
            Log.w(TAG, "Popup already gone: ${e.message}")
        }
        stopWatching(context)
    }

    /**
     * Ends the ringing call. The mobile network then treats the user as busy
     * and, with call forwarding switched on, sends the caller to the AI.
     *
     * Android marks endCall() as deprecated but gives ordinary apps no replacement
     * for ending a call the user has seen ring.
     */
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun sendToAi(context: Context, number: String) {
        // Hand the server today's busy times now, so the assistant has them when the caller arrives.
        com.screenerai.data.Busy.sync(context)
        val allowed = context.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) ==
            PackageManager.PERMISSION_GRANTED
        if (!allowed) {
            Log.w(TAG, "Cannot end the call: phone permission not granted")
        } else {
            try {
                // Mark it first, so the watcher above does not also treat this as an unanswered call.
                sent = true
                val ended = context.getSystemService(TelecomManager::class.java).endCall()
                if (!ended) sent = false
                Log.d(TAG, "endCall() returned $ended")
                // The caller is now on their way to the AI. Tell the user what it finds.
                if (ended) {
                    ResultNotifier.watch(context, number)
                    // The conversation is about to start. Tell the app's list
                    // screen to look for it, so it can be read live.
                    LiveWatch.expect()
                    openApp(context)
                }
            } catch (e: Exception) {
                Log.e(TAG, "endCall() failed: ${e.message}")
            }
        }
        hide(context)
    }

    /**
     * Brings the app's call list to the front, so the live conversation is on
     * screen without the user having to find and open the app while a 30
     * second call is already running.
     *
     * Android normally stops an app from opening itself from the background.
     * It makes an exception for apps the user has allowed to "display over
     * other apps", which this app already needs for the popup. If the phone is
     * locked, the app opens underneath the lock screen and is there as soon as
     * the phone is unlocked. If Android refuses, nothing else is affected.
     */
    private fun openApp(context: Context) {
        try {
            context.startActivity(
                Intent(context, MainActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            )
        } catch (e: Exception) {
            Log.w(TAG, "Could not open the app for the live conversation: ${e.message}")
        }
    }

    // Take the popup down when the call is answered, declined or stops ringing.
    // ---- How the call ended ----------------------------------------------------
    //
    // Call forwarding is set at the network for busy, unanswered and
    // unreachable. So a caller reaches the AI in three ways: the user taps
    // "Send to AI", declines the call, or lets it ring out. Only the first goes
    // through this app. This watcher catches the other two: if the phone stops
    // ringing without the call having been answered, the app waits for the
    // AI's result exactly as it does after a tap.
    //
    // It cannot tell a declined call from one the caller gave up on. In that
    // case nothing reaches the AI, the wait finds nothing and ends quietly.

    private var outcome: TelephonyCallback? = null
    private var outcomeTimeout: Runnable? = null
    /** True once this call has been handed over by the tap, so it is not handled twice. */
    private var sent = false

    fun watchOutcome(context: Context, number: String) {
        if (context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return
        stopOutcomeWatch(context)
        sent = false
        var rang = false
        var answered = false
        val listener = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
            override fun onCallStateChanged(state: Int) {
                when (state) {
                    TelephonyManager.CALL_STATE_RINGING -> rang = true
                    // The line is in use: the user picked up (or was already on a call).
                    TelephonyManager.CALL_STATE_OFFHOOK -> answered = true
                    TelephonyManager.CALL_STATE_IDLE -> {
                        // Android reports the current state as soon as we start
                        // listening, which can be "idle" just before the ring.
                        if (!rang && !answered) return
                        stopOutcomeWatch(context)
                        if (!answered && !sent) {
                            Log.d(TAG, "Unknown call ended unanswered: waiting for the AI's result")
                            ResultNotifier.watch(context, number)
                            // Shorter than after a tap: the caller may simply have hung up.
                            LiveWatch.expect(90_000L)
                        }
                    }
                }
            }
        }
        try {
            context.getSystemService(TelephonyManager::class.java).registerTelephonyCallback(context.mainExecutor, listener)
            outcome = listener
            // A phone rings for well under two minutes. Never keep listening for longer.
            val task = Runnable { stopOutcomeWatch(context) }
            outcomeTimeout = task
            main.postDelayed(task, 120_000)
        } catch (e: Exception) {
            Log.w(TAG, "Cannot watch how the call ends: ${e.message}")
        }
    }

    private fun stopOutcomeWatch(context: Context) {
        outcomeTimeout?.let { main.removeCallbacks(it) }
        outcomeTimeout = null
        val listener = outcome ?: return
        outcome = null
        try {
            context.getSystemService(TelephonyManager::class.java).unregisterTelephonyCallback(listener)
        } catch (_: Exception) {
        }
    }

    private fun watchForCallEnd(context: Context) {
        if (context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            // Without the permission we cannot see the call end, so do not leave the popup up forever.
            giveUpAfterAWhile(context)
            return
        }
        val listener = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
            override fun onCallStateChanged(state: Int) {
                if (state != TelephonyManager.CALL_STATE_RINGING) hide(context)
            }
        }
        try {
            context.getSystemService(TelephonyManager::class.java)
                .registerTelephonyCallback(context.mainExecutor, listener)
            callback = listener
        } catch (e: Exception) {
            Log.w(TAG, "Cannot watch call state: ${e.message}")
            giveUpAfterAWhile(context)
        }
    }

    private fun giveUpAfterAWhile(context: Context) {
        val task = Runnable { hide(context) }
        timeout = task
        main.postDelayed(task, 45_000)
    }

    private fun stopWatching(context: Context) {
        timeout?.let { main.removeCallbacks(it) }
        timeout = null
        val listener = callback ?: return
        callback = null
        try {
            context.getSystemService(TelephonyManager::class.java).unregisterTelephonyCallback(listener)
        } catch (_: Exception) {
        }
    }

    // ---- What the popup looks like -------------------------------------------

    private fun Context.dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    private fun rounded(color: Int, radiusPx: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radiusPx.toFloat()
    }

    /** "+919876543210" becomes "+91 98765 43210", the way people in India read a mobile number. */
    private fun readable(number: String): String {
        val digits = number.filter { it.isDigit() }
        return when {
            number.isBlank() -> "Hidden number"
            digits.length == 12 && digits.startsWith("91") -> "+91 ${digits.substring(2, 7)} ${digits.substring(7)}"
            digits.length == 10 -> "${digits.substring(0, 5)} ${digits.substring(5)}"
            else -> number
        }
    }

    // The popup has one job: make "Send to AI" the obvious thing to press, with
    // a phone ringing and one thumb free. So it is one dark sheet with the
    // number set large, a single full-width button in the brand gradient (the
    // only colour on it), and a quiet way to dismiss it underneath.
    @SuppressLint("ClickableViewAccessibility")
    private fun buildView(context: Context, number: String): View = with(context) {
        val white = 0xFFF5F5F7.toInt()
        val grey = 0xFFA6A6B0.toInt()
        val dim = 0xFF6C6C77.toInt()
        val display = Typeface.create("google-sans-medium", Typeface.NORMAL)

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // A thin outline, so the dark sheet stands apart from a dark call screen behind it.
            background = rounded(0xFF0F0F12.toInt(), dp(34)).apply { setStroke(dp(1), 0xFF2C2C33.toInt()) }
            elevation = dp(24).toFloat()
            setPadding(dp(24), dp(22), dp(24), dp(12))
        }

        // Which app is asking, and why it is asking.
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, view.width * 0.28f)
                }
            }
        }, LinearLayout.LayoutParams(dp(24), dp(24)))
        header.addView(TextView(this).apply {
            text = "Screener"
            setTextColor(grey)
            textSize = 14f
            typeface = display
            setPadding(dp(10), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(TextView(this).apply {
            text = "Not in your contacts"
            setTextColor(dim)
            textSize = 13f
        })
        card.addView(header)

        card.addView(TextView(this).apply {
            text = readable(number)
            setTextColor(white)
            textSize = 34f
            typeface = display
            letterSpacing = -0.02f
            setPadding(0, dp(22), 0, dp(24))
        })
        val send = TextView(this).apply {
            text = "Send to AI"
            setTextColor(Color.WHITE)
            textSize = 17f
            typeface = display
            gravity = Gravity.CENTER
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xFF5B45E0.toInt(), 0xFF9D2A69.toInt(), 0xFFC32C53.toInt(), 0xFFE58A3C.toInt()),
            ).apply { cornerRadius = dp(31).toFloat() }
            setOnClickListener { sendToAi(context, number) }
            // The button gives a little under the thumb.
            setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(80).start()
                    android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                }
                false
            }
        }
        card.addView(send, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(62)))
        card.addView(TextView(this).apply {
            text = "Not now"
            setTextColor(grey)
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(16), dp(20), dp(14))
            setOnClickListener { hide(context) }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        // The sheet rises into place, so it reads as arriving with the call and
        // not as an error box. It starts a little low, small and see-through.
        card.alpha = 0f
        card.translationY = dp(28).toFloat()
        card.scaleX = 0.96f
        card.scaleY = 0.96f
        card.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
            .setDuration(280).setInterpolator(android.view.animation.DecelerateInterpolator(1.6f)).start()

        // Outer frame gives the sheet side margins and room for its shadow.
        LinearLayout(this).apply {
            setPadding(dp(14), dp(20), dp(14), dp(28))
            clipToPadding = false
            addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
    }
}
