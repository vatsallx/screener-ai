package com.screenerai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.screenerai.data.CallsApi
import com.screenerai.data.LiveCall
import com.screenerai.data.LiveWatch
import kotlinx.coroutines.delay
import com.screenerai.data.ScreenedCall
import com.screenerai.ui.CallDetailScreen
import com.screenerai.ui.CallListScreen
import com.screenerai.ui.Paper
import com.screenerai.ui.ScreenerTheme
import com.screenerai.ui.SetupScreen
import com.screenerai.ui.SetupStatus
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    // Goes up by one every time the user returns to the app, so screens re-check their state.
    private var resumeTick by mutableIntStateOf(0)

    // True only while the app is on screen. The live conversation is only
    // fetched while someone can see it.
    private var onScreen by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app is dark whatever the phone's own setting, so the status bar icons are always light.
        val bars = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        setContent { ScreenerTheme { App(resumeTick, onScreen) } }
    }

    override fun onStart() {
        super.onStart()
        onScreen = true
    }

    override fun onStop() {
        super.onStop()
        onScreen = false
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }
}

@Composable
private fun App(resumeTick: Int, onScreen: Boolean) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val setup = remember(resumeTick) { SetupStatus.read(context) }
    // Open on the setup screen the first time, until the four switches are on.
    var showSetup by remember { mutableStateOf(!setup.complete) }

    // The list screen
    var calls by remember { mutableStateOf<List<ScreenedCall>?>(null) }
    var listError by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }

    // The detail screen: which call is open, if any
    var openId by remember { mutableStateOf<String?>(null) }
    var openCall by remember { mutableStateOf<ScreenedCall?>(null) }
    var detailError by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        scope.launch {
            refreshing = true
            try {
                calls = CallsApi.list()
                listError = null
            } catch (e: Exception) {
                listError = e.message ?: "Unknown error"
            }
            refreshing = false
        }
    }

    LaunchedEffect(resumeTick) { refresh() }

    // The live conversation, if the AI is talking to a caller right now.
    var live by remember { mutableStateOf<LiveCall?>(null) }

    // Ask the server once a second, but only while the app is on screen AND
    // there is a reason to: the user tapped "Send to AI" in the last three
    // minutes, or the last answer said a call is live. Every time the app
    // comes back on screen it asks once, which also covers opening the app
    // part way through a call. This block restarts whenever either of the two
    // values in the brackets changes, and stops by itself when the app is hidden.
    LaunchedEffect(onScreen, LiveWatch.expectedUntil) {
        if (!onScreen) {
            live = null
            return@LaunchedEffect
        }
        var wasActive = false
        while (true) {
            val now = try {
                CallsApi.live()
            } catch (e: Exception) {
                null // No signal, or a server without this feature: show nothing.
            }
            live = now
            val active = now?.active == true
            if (wasActive && !active) {
                // The conversation has just ended. Stop looking, and reload the
                // list: the finished call will be in it shortly.
                LiveWatch.done()
                refresh()
            }
            wasActive = active
            if (!active && !LiveWatch.expecting) {
                // Three minutes have passed with nothing live: stop waiting.
                LiveWatch.done()
                break
            }
            delay(1_000)
        }
    }

    // After "Send to AI", bring the list forward: the live card sits on top of it.
    LaunchedEffect(LiveWatch.expectedUntil) {
        if (LiveWatch.expecting) {
            openId = null
            openCall = null
            showSetup = false
        }
    }

    LaunchedEffect(openId) {
        val id = openId ?: return@LaunchedEffect
        detailError = null
        try {
            openCall = CallsApi.detail(id)
        } catch (e: Exception) {
            detailError = e.message ?: "Unknown error"
        }
    }

    fun close() {
        openId = null
        openCall = null
    }

    Scaffold(containerColor = Paper) { padding ->
        if (showSetup) {
            BackHandler { showSetup = false }
            SetupScreen(resumeTick = resumeTick, onBack = { showSetup = false }, padding = padding)
        } else if (openId == null) {
            CallListScreen(
                setupComplete = setup.complete,
                onSetup = { showSetup = true },
                live = live?.takeIf { it.active },
                waitingForLive = LiveWatch.expecting,
                calls = calls,
                error = listError,
                refreshing = refreshing,
                onRefresh = ::refresh,
                onOpen = { call -> openCall = null; openId = call.id },
                padding = padding,
            )
        } else {
            BackHandler(onBack = ::close)
            CallDetailScreen(call = openCall, error = detailError, onBack = ::close, padding = padding)
        }
    }
}
