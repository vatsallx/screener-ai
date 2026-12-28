package com.screenerai.call

import android.telecom.Call
import android.telecom.CallScreeningService
import android.util.Log
import com.screenerai.data.Busy

/**
 * Android calls this service when a call arrives, before the phone rings.
 *
 * Android only tells a screening app about callers who are not in the user's
 * contacts (as long as the app has no contacts permission, which this app
 * does not ask for). So every call that reaches here is from an unknown number.
 *
 * We always let the call ring as normal, and show our popup on top so the user
 * can choose to send the caller to the AI. If the user declines the call or
 * lets it ring out instead, the network forwards the caller to the AI anyway,
 * so the app waits for that result as well.
 */
class ScreeningService : CallScreeningService() {

    override fun onScreenCall(details: Call.Details) {
        // Let the call through untouched. The user decides, not the app.
        respondToCall(details, CallResponse.Builder().build())

        if (details.callDirection != Call.Details.DIRECTION_INCOMING) return

        val number = details.handle?.schemeSpecificPart.orEmpty()
        Log.d(TAG, "Incoming call from an unknown number")
        // Hand the server today's busy times now, whichever way this call ends up with the AI.
        Busy.sync(applicationContext)
        CallPopup.show(applicationContext, number)
        // Whether or not the popup is used, see how the call ends: a call that
        // is declined or rings out is forwarded to the AI by the network too.
        CallPopup.watchOutcome(applicationContext, number)
    }

    private companion object {
        const val TAG = "ScreenerAI"
    }
}
