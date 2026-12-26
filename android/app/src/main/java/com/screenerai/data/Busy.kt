package com.screenerai.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

/**
 * The calendar check. Reads when the owner is busy from the phone's own
 * calendar and hands the server only that: a list of start and end times.
 * What an event is called, where it is and who is in it never leave the phone.
 *
 * The server uses the list to let the assistant tell a caller that a time they
 * ask for "should work" or "may not work", and nothing more.
 */
object Busy {
    private const val TAG = "ScreenerAI"
    private const val PREFS = "screener"
    private const val KEY = "calendar_check"
    private const val DAY = 24L * 3600 * 1000
    /** How far ahead busy times are sent. The assistant only answers about the next week. */
    private const val AHEAD = 8 * DAY

    fun allowed(context: Context) =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** On only if the owner switched it on and Android still allows reading the calendar. */
    fun isOn(context: Context) =
        allowed(context) && context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)

    fun setOn(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
        if (on) sync(context) else send(JSONObject().put("off", true))
    }

    /**
     * The busy stretches between two moments. Left out: all-day entries
     * (birthdays, holidays), events marked "free", and invitations declined.
     */
    private fun blocks(context: Context, from: Long, to: Long): List<Pair<Long, Long>> {
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from)
            ContentUris.appendId(it, to)
        }.build()
        val columns = arrayOf(
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.AVAILABILITY,
            CalendarContract.Instances.SELF_ATTENDEE_STATUS,
        )
        val found = mutableListOf<Pair<Long, Long>>()
        context.contentResolver.query(uri, columns, null, null, null)?.use { rows ->
            while (rows.moveToNext()) {
                if (rows.getInt(2) == 1) continue
                if (rows.getInt(3) == CalendarContract.Events.AVAILABILITY_FREE) continue
                if (rows.getInt(4) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                found += rows.getLong(0) to rows.getLong(1)
            }
        }
        return found
    }

    /** Whether the hour from `start` is clear. Null if the check is off. */
    fun isFree(context: Context, start: Long): Boolean? {
        if (!isOn(context)) return null
        return try {
            blocks(context, start, start + 3600 * 1000).none { it.first < start + 3600 * 1000 && it.second > start }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Sends the next week's busy stretches to the server. Called when the app
     * is opened and at the moment "Send to AI" is tapped, so the assistant is
     * working from the calendar as it is right then. Does nothing if the
     * check is off.
     */
    fun sync(context: Context) {
        if (!isOn(context)) return
        val app = context.applicationContext
        Thread {
            try {
                val now = System.currentTimeMillis()
                val list = JSONArray()
                blocks(app, now, now + AHEAD).forEach { list.put(JSONArray().put(it.first).put(it.second)) }
                CallsApi.post("/api/busy", JSONObject().put("blocks", list).toString())
                Log.d(TAG, "Busy times sent: ${list.length()}")
            } catch (e: Exception) {
                Log.w(TAG, "Busy times not sent: ${e.message}")
            }
        }.start()
    }

    private fun send(body: JSONObject) {
        Thread {
            try {
                CallsApi.post("/api/busy", body.toString())
            } catch (e: Exception) {
                Log.w(TAG, "Calendar check change not sent: ${e.message}")
            }
        }.start()
    }
}
