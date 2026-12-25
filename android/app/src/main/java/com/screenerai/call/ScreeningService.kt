package com.screenerai.call

import android.telecom.Call
import android.telecom.CallScreeningService
import android.util.Log

/**
 * Android calls this service when a call arrives, before the phone rings.
 *
 * Android only tells a screening app about callers who are not in the user's
 * contacts (as long as the app has no contacts permission, which this app
 * does not ask for). So every call that reaches here is from an unknown number.
 *
 * We always let the call ring as normal, and show our popup on top so the user
 * can choose to send the caller to the AI.
 */
class ScreeningService : CallScreeningService() {

    override fun onScreenCall(details: Call.Details) {
        // Let the call through untouched. The user decides, not the app.
        respondToCall(details, CallResponse.Builder().build())

        if (details.callDirection != Call.Details.DIRECTION_INCOMING) return

        val number = details.handle?.schemeSpecificPart.orEmpty()
        Log.d(TAG, "Incoming call from an unknown number")
        CallPopup.show(applicationContext, number)
    }

    private companion object {
        const val TAG = "ScreenerAI"
    }
}
