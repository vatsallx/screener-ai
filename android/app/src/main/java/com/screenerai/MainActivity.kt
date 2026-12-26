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
import com.screenerai.ui.*
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
        com.screenerai.data.Busy.sync(this)
        resumeTick++
    }
}

@Composable
private fun App(resumeTick: Int, onScreen: Boolean) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val setup = remember(resumeTick) { SetupStatus.read(context) }
    // Which tab is showing: 0 Calls, 1 Assistant, 2 Settings.
    var tab by rememberSaveable { mutableIntStateOf(0) }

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

    // After "Send to AI", close any open call so the live conversation can be seen.
    LaunchedEffect(LiveWatch.expectedUntil) {
        if (LiveWatch.expecting) {
            openId = null
            openCall = null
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

    // The first run shows the introduction. After that it is only shown on request, from Settings.
    val prefs = remember { context.getSharedPreferences("screener", android.content.Context.MODE_PRIVATE) }
    var intro by remember { mutableStateOf(!prefs.getBoolean("introduced", false) && !setup.complete) }
    fun endIntro() {
        prefs.edit().putBoolean("introduced", true).apply()
        intro = false
    }

    // After "Send to AI", bring the Calls tab forward: the live conversation sits on top of it.
    LaunchedEffect(LiveWatch.expectedUntil) {
        if (LiveWatch.expecting) {
            tab = 0
            intro = false
        }
    }

    Scaffold(
        containerColor = Paper,
        bottomBar = { if (!intro && openId == null) TabBar(tab) { tab = it } },
    ) { padding ->
        when {
            intro -> {
                BackHandler(onBack = ::endIntro)
                Onboarding(status = setup, onDone = ::endIntro, padding = padding)
            }
            openId != null -> {
                BackHandler(onBack = ::close)
                CallScreen(call = openCall, error = detailError, onBack = ::close, padding = padding)
            }
            else -> Crossfade(targetState = tab, animationSpec = tween(160), label = "tab") { shown ->
                when (shown) {
                    0 -> CallsScreen(
                        ready = setup.complete,
                        live = live?.takeIf { it.active },
                        waitingForLive = LiveWatch.expecting,
                        calls = calls,
                        error = listError,
                        refreshing = refreshing,
                        onRefresh = ::refresh,
                        onOpen = { call -> openCall = null; openId = call.id },
                        onFinishSetup = { tab = 2 },
                        onTryPopup = { tab = 1 },
                        padding = padding,
                    )
                    1 -> AssistantScreen(status = setup, padding = padding)
                    else -> SettingsScreen(status = setup, onReplayIntro = { intro = true }, padding = padding)
                }
            }
        }
    }
}

/** The three tabs along the bottom. The one you are on is white; the others are grey. */
@Composable
private fun TabBar(selected: Int, onSelect: (Int) -> Unit) {
    val tabs = listOf("Calls" to Glyph.Phone, "Assistant" to Glyph.Spark, "Settings" to Glyph.Gear)
    Column(Modifier.background(Paper)) {
        Hairline()
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(64.dp)) {
            tabs.forEachIndexed { index, (label, icon) ->
                val tint by animateColorAsState(if (index == selected) Ink else Muted, tween(160), label = "tab-tint")
                Column(
                    Modifier.weight(1f).fillMaxHeight().press { onSelect(index) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                    Text(label, color = tint, fontSize = 11.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}
