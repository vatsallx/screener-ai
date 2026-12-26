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
        val allowed = context.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) ==
            PackageManager.PERMISSION_GRANTED
        if (!allowed) {
            Log.w(TAG, "Cannot end the call: phone permission not granted")
        } else {
            try {
                val ended = context.getSystemService(TelecomManager::class.java).endCall()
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

    private fun buildView(context: Context, number: String): View = with(context) {
        val brand = 0xFF2E1E91.toInt()
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // A thin outline, so the dark popup stands apart from a dark call screen behind it.
            background = rounded(0xFF15121F.toInt(), dp(28)).apply { setStroke(dp(1), 0xFF3A3552.toInt()) }
            elevation = dp(16).toFloat()
            setPadding(dp(20), dp(18), dp(20), dp(20))
        }

        // Logo and name, so it is clear which app is asking.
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
        }, LinearLayout.LayoutParams(dp(26), dp(26)))
        header.addView(TextView(this).apply {
            text = "Screener"
            setTextColor(0xFFF5F3FA.toInt())
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(TextView(this).apply {
            text = "Unknown caller"
            setTextColor(0xFFEBAE39.toInt())
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            background = rounded(0x33EBAE39.toInt(), dp(20))
            setPadding(dp(10), dp(4), dp(10), dp(4))
        })
        card.addView(header)

        card.addView(TextView(this).apply {
            text = number.ifBlank { "Hidden number" }
            setTextColor(0xFFF5F3FA.toInt())
            textSize = 28f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = -0.01f
            setPadding(0, dp(14), 0, 0)
        })
        card.addView(TextView(this).apply {
            text = "Not in your contacts. Let the AI find out who it is and what they want."
            setTextColor(0xFFA9A5B8.toInt())
            textSize = 14f
            setLineSpacing(dp(2).toFloat(), 1f)
            setPadding(0, dp(2), 0, dp(16))
        })

        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(TextView(this).apply {
            text = "Send to AI"
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(brand, 0xFF9D2A69.toInt(), 0xFFC32C53.toInt())
            ).apply { cornerRadius = dp(18).toFloat() }
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setOnClickListener { sendToAi(context, number) }
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        buttons.addView(TextView(this).apply {
            text = "Not now"
            setTextColor(0xFFC4C0D2.toInt())
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = rounded(0xFF211D30.toInt(), dp(18))
            setPadding(dp(20), dp(16), dp(20), dp(16))
            setOnClickListener { hide(context) }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(10)
        })
        card.addView(buttons)

        // Outer frame gives the card side margins and room for its shadow.
        LinearLayout(this).apply {
            setPadding(dp(16), dp(20), dp(16), dp(24))
            clipToPadding = false
            addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
    }
}
