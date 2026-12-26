package com.screenerai.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.screenerai.data.LiveCall
import com.screenerai.data.ScreenedCall
import com.screenerai.data.Turn

private val Side = 24.dp

/** The filters above the list. Each is a rule a call either passes or does not. */
private val Filters: List<Pair<String, (ScreenedCall) -> Boolean>> = listOf(
    "All" to { _ -> true },
    "Needs you" to { c -> c.priority == "high" },
    "Personal" to { c -> c.verdict == "personal" },
    "Delivery" to { c -> c.verdict == "delivery" },
    "Sales" to { c -> c.verdict == "sales" },
    "Spam" to { c -> c.verdict == "spam" },
)

/** The Calls tab: what the assistant has handled, newest first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallsScreen(
    ready: Boolean,
    live: LiveCall?,
    waitingForLive: Boolean,
    calls: List<ScreenedCall>?,
    error: String?,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onOpen: (ScreenedCall) -> Unit,
    onFinishSetup: () -> Unit,
    onTryPopup: () -> Unit,
    padding: PaddingValues,
) {
    var filter by rememberSaveable { mutableStateOf(0) }

    PullToRefreshBox(isRefreshing = refreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize().padding(padding)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.padding(start = Side, end = Side, top = 20.dp)) {
                    Text("Calls", style = TitleXL)
                    Text(headline(calls, ready), style = BodyText, modifier = Modifier.padding(top = 4.dp))
                }
            }

            if (!ready) item { SetupNudge(onFinishSetup) }
            if (live != null || waitingForLive) item { LiveBlock(live) }

            when {
                calls == null && error != null -> item {
                    Blank(Glyph.Help, "Can't reach your calls", "Check your connection and try again.", "Try again", onRefresh)
                }
                calls == null -> items(5) { SkeletonRow() }
                calls.isEmpty() -> item {
                    Column(Modifier.padding(horizontal = Side, vertical = 40.dp)) {
                        PopupSketch(Modifier.fillMaxWidth())
                        Text("No calls yet", style = TitleM, modifier = Modifier.padding(top = 28.dp))
                        Text("This shows up when an unknown number rings.", style = BodyText, modifier = Modifier.padding(top = 6.dp))
                    }
                }
                else -> {
                    item { FilterBar(calls, filter) { filter = it } }
                    val shown = calls.filter(Filters[filter].second)
                    if (shown.isEmpty()) item {
                        Blank(Glyph.Check, "Nothing here", "No calls of this kind so far.")
                    }
                    shown.groupBy { dayLabel(it.createdAt) }.forEach { (day, group) ->
                        item(key = "day-$day") {
                            Text(day, style = Small, modifier = Modifier.padding(start = Side, top = 24.dp, bottom = 4.dp))
                        }
                        items(group, key = { it.id }) { call ->
                            CallRow(call, Modifier.animateItem()) { onOpen(call) }
                        }
                    }
                }
            }
        }
    }
}

/** One sentence under the title that says what today looked like. */
private fun headline(calls: List<ScreenedCall>?, ready: Boolean): String {
    if (calls == null) return "Checking with your assistant"
    val today = calls.filter { dayLabel(it.createdAt) == "Today" }
    val need = today.count { it.priority == "high" }
    return when {
        today.isEmpty() && ready -> "Your assistant is on. Nothing screened today."
        today.isEmpty() -> "Nothing screened today."
        need > 0 -> "$need of today's ${today.size} need${if (need == 1) "s" else ""} you."
        today.size == 1 -> "1 call handled today. Nothing needs you."
        else -> "${today.size} calls handled today. Nothing needs you."
    }
}

/** Shown until the four switches are on: the one place the Calls tab mentions setup. */
@Composable
private fun SetupNudge(onClick: () -> Unit) {
    Row(
        Modifier
            .padding(start = Side, end = Side, top = 20.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Surface1)
            .press(onClick)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Finish setting up", style = RowTitle)
            Text("Screening is off until the last steps are done.", style = BodyText.copy(fontSize = 14.sp, lineHeight = 20.sp))
        }
        androidx.compose.material3.Icon(Glyph.Chevron, contentDescription = null, tint = Muted, modifier = Modifier.size(20.dp))
    }
}

/** The conversation the assistant is having right now, line by line. */
@Composable
private fun LiveBlock(live: LiveCall?) {
    Column(
        Modifier
            .padding(start = Side, end = Side, top = 20.dp)
            .fillMaxWidth()
            .border(1.dp, BrandSweep, RoundedCornerShape(24.dp))
            .clip(RoundedCornerShape(24.dp))
            .background(Surface1)
            .animateContentSize()
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LiveDot()
            Text("Live", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
        }
        val lines = live?.lines.orEmpty()
        if (lines.isEmpty()) {
            Text("Connecting the caller", style = BodyText, modifier = Modifier.padding(top = 14.dp))
        } else {
            Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                lines.takeLast(6).forEach { Bubble(it) }
            }
        }
    }
}

/** One line of a conversation. The caller sits on the left, the assistant on the right. */
@Composable
fun Bubble(turn: Turn) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (turn.fromCaller) Arrangement.Start else Arrangement.End) {
        Text(
            turn.message,
            color = if (turn.fromCaller) Ink else Body,
            fontSize = 15.sp, lineHeight = 21.sp,
            modifier = Modifier
                .widthIn(max = 280.dp)
                .background(
                    if (turn.fromCaller) Surface2 else androidx.compose.ui.graphics.Color.Transparent,
                    RoundedCornerShape(18.dp),
                )
                .then(if (turn.fromCaller) Modifier else Modifier.border(1.dp, Line, RoundedCornerShape(18.dp)))
                .padding(horizontal = 14.dp, vertical = 9.dp),
        )
    }
}

@Composable
private fun FilterBar(calls: List<ScreenedCall>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.padding(top = 20.dp).horizontalScroll(rememberScrollState()).padding(horizontal = Side - 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Filters.forEachIndexed { index, (label, rule) ->
            // A filter with nothing in it is left out, apart from "All".
            if (index != 0 && calls.none(rule)) return@forEachIndexed
            val on = index == selected
            Text(
                label,
                color = if (on) Paper else Body,
                fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (on) Ink else androidx.compose.ui.graphics.Color.Transparent)
                    .press { onSelect(index) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

/** One call in the list. Urgent calls are bright; spam and sales are dimmed, so the eye skips them. */
@Composable
private fun CallRow(call: ScreenedCall, modifier: Modifier, onClick: () -> Unit) {
    val urgent = call.priority == "high"
    val quiet = call.verdict == "spam" || call.verdict == "sales"
    Row(modifier.fillMaxWidth().press(onClick).padding(horizontal = Side, vertical = 14.dp)) {
        Avatar(call.verdict, urgent, 44.dp, call.callerName)
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    call.title, style = RowTitle, color = if (quiet) Body else Ink,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                Text(clockTime(call.createdAt), style = Small, modifier = Modifier.padding(start = 12.dp))
            }
            Text(
                if (call.ready) (call.nextStep ?: call.shortLine) else "Your assistant is writing this up",
                style = BodyText.copy(fontSize = 14.sp, lineHeight = 20.sp), color = if (quiet) Muted else Body,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp),
            )
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (urgent) {
                    Box(Modifier.size(6.dp).background(Urgent, CircleShape))
                    Text("Needs you", color = Urgent, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 6.dp, end = 8.dp))
                }
                Text(verdictLabel(call.verdict), style = Small)
            }
        }
    }
}

@Composable
private fun SkeletonRow() {
    Row(Modifier.fillMaxWidth().padding(horizontal = Side, vertical = 14.dp)) {
        Skeleton(Modifier.size(44.dp).clip(CircleShape))
        Column(Modifier.padding(start = 14.dp)) {
            Skeleton(Modifier.width(150.dp).height(14.dp))
            Skeleton(Modifier.padding(top = 10.dp).fillMaxWidth().height(12.dp))
            Skeleton(Modifier.padding(top = 8.dp).width(90.dp).height(12.dp))
        }
    }
}
