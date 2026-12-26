package com.screenerai.data

import com.screenerai.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Hides most of a phone number on screen: only the first, fifth and last digit
 * show, for example "+91 9•••5••••4". The full number is still used by "Call back".
 */
fun maskNumber(number: String?): String? {
    if (number.isNullOrBlank()) return null
    val digits = number.filter { it.isDigit() }.takeLast(10)
    if (digits.length < 10) return "Hidden number"
    val prefix = if (number.startsWith("+91")) "+91 " else ""
    return "$prefix${digits[0]}•••${digits[4]}••••${digits[9]}"
}

/** One line of the conversation between the caller and the AI. */
data class Turn(val fromCaller: Boolean, val message: String)

/** A call that the AI answered on the user's behalf. */
data class ScreenedCall(
    val id: String,
    val createdAt: String?,
    val isTestCall: Boolean,
    val callerNumber: String?,
    val callerName: String?,
    val purpose: String?,
    val verdict: String,
    /** How soon the user needs to know: "high", "medium" or "low". Null on older calls. */
    val priority: String?,
    /** True once the AI has finished and the verdict is in. */
    val ready: Boolean,
    /** True when there is an audio recording of the call to play back. */
    val hasRecording: Boolean,
    val summary: String?,
    val durationSeconds: Int?,
    val conversation: List<Turn>,
) {
    /** What to show as the headline: the name the caller gave, else their number. */
    val title: String
        get() = callerName?.takeIf { it.isNotBlank() && it != "Not given" }
            ?: maskNumber(callerNumber)
            ?: "Unknown caller"

    /** One or two lines for the list. */
    val shortLine: String
        get() = summary?.takeIf { it.isNotBlank() }
            ?: purpose?.takeIf { it.isNotBlank() && it != "Not given" }
            ?: "The caller did not leave a message."
}

/** Reads screened calls from the Screener AI server. */
object CallsApi {

    suspend fun list(): List<ScreenedCall> = withContext(Dispatchers.IO) {
        val calls = JSONObject(get("/api/calls")).getJSONArray("calls")
        List(calls.length()) { parse(calls.getJSONObject(it)) }
    }

    suspend fun detail(id: String): ScreenedCall = withContext(Dispatchers.IO) {
        parse(JSONObject(get("/api/calls/$id")))
    }

    /** Where the app's audio player fetches a call's recording from: our own server. */
    fun recordingUrl(id: String): String = BuildConfig.SERVER_URL + "/api/calls/$id/recording"

    /** The app's secret, sent with every request so only this app can read the calls. */
    fun authHeaders(): Map<String, String> = mapOf("Authorization" to "Bearer " + BuildConfig.APP_TOKEN)

    private fun get(path: String): String {
        val connection = URL(BuildConfig.SERVER_URL + path).openConnection() as HttpURLConnection
        connection.setRequestProperty("Authorization", "Bearer " + BuildConfig.APP_TOKEN)
        connection.connectTimeout = 5_000
        connection.readTimeout = 20_000
        try {
            if (connection.responseCode != 200) error("Server answered ${connection.responseCode}")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun JSONObject.text(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

    private fun parse(json: JSONObject): ScreenedCall {
        val turns = json.optJSONArray("conversation")
        return ScreenedCall(
            id = json.getString("id"),
            createdAt = json.text("createdAt"),
            isTestCall = json.text("source") == "web",
            callerNumber = json.text("callerNumber"),
            callerName = json.text("callerName"),
            purpose = json.text("purpose"),
            verdict = json.text("verdict") ?: "unsure",
            priority = json.text("priority"),
            ready = json.optBoolean("ready", true),
            hasRecording = json.optBoolean("hasRecording", false),
            summary = json.text("summary"),
            durationSeconds = if (json.isNull("durationSeconds")) null else json.optDouble("durationSeconds").toInt(),
            conversation = if (turns == null) emptyList() else List(turns.length()) {
                val turn = turns.getJSONObject(it)
                Turn(fromCaller = turn.optString("role") == "caller", message = turn.optString("message"))
            },
        )
    }
}
