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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { ScreenerTheme { App(resumeTick) } }
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }
}

@Composable
private fun App(resumeTick: Int) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val setup = remember(resumeTick) { SetupStatus.read(context) }
    // Open on the setup screen the first time, until the three switches are on.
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
