package com.screenerai.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The first run. Seven short pages: what the app does, the four things to
 * allow (one per page, each with its reason), call forwarding, and done.
 * A page moves on by itself once its permission has been given.
 */
@Composable
fun Onboarding(status: SetupStatus, onDone: () -> Unit, padding: PaddingValues) {
    val context = LocalContext.current
    val steps = setupSteps(status)
    val last = steps.size + 2
    var page by rememberSaveable { mutableIntStateOf(0) }

    // Coming back from an Android settings page with the permission given: move on.
    LaunchedEffect(status) {
        if (page in 1..steps.size && steps[page - 1].done) page++
    }

    Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 28.dp)) {
        // Progress: one short bar per page.
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(last + 1) { i ->
                Box(Modifier.weight(1f).height(3.dp).background(if (i <= page) Ink else Line, CircleShape))
            }
        }

        AnimatedContent(
            targetState = page,
            transitionSpec = {
                (slideInHorizontally { it / 6 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 6 } + fadeOut())
            },
            modifier = Modifier.weight(1f),
            label = "page",
        ) { p ->
            Column(Modifier.fillMaxSize()) {
                Spacer(Modifier.weight(1f))
                when {
                    p == 0 -> {
                        PopupSketch(Modifier.fillMaxWidth())
                        Text("Unknown number? Let your assistant take it.", style = TitleXL, modifier = Modifier.padding(top = 40.dp))
                        Text(
                            "One tap. Half a minute later you know who it was and what to do.",
                            style = BodyText.copy(fontSize = 17.sp, lineHeight = 26.sp), modifier = Modifier.padding(top = 16.dp),
                        )
                    }
                    p <= steps.size -> {
                        val step = steps[p - 1]
                        StepMark(listOf(Glyph.Phone, Glyph.Layers, Glyph.Block, Glyph.Bell)[p - 1])
                        Text("Step $p of ${steps.size + 1}", style = Small, modifier = Modifier.padding(top = 32.dp))
                        Text(step.title, style = TitleXL, modifier = Modifier.padding(top = 8.dp))
                        Text(step.why, style = BodyText.copy(fontSize = 17.sp, lineHeight = 26.sp), modifier = Modifier.padding(top = 16.dp))
                        if (step.done) Row(Modifier.padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Glyph.Check, contentDescription = null, tint = Good, modifier = Modifier.size(18.dp))
                            Text("Already on", color = Good, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                    p == steps.size + 1 -> {
                        StepMark(Glyph.Spark)
                        Text("Step ${steps.size + 1} of ${steps.size + 1}", style = Small, modifier = Modifier.padding(top = 32.dp))
                        Text("Send cut calls to the assistant", style = TitleXL, modifier = Modifier.padding(top = 8.dp))
                        Text(
                            "Your network does this with a code. The button types it into your dialer. Press call, then come back.",
                            style = BodyText.copy(fontSize = 17.sp, lineHeight = 26.sp), modifier = Modifier.padding(top = 16.dp),
                        )
                    }
                    else -> {
                        LogoMark(72.dp)
                        Text("You're set.", style = TitleXL, modifier = Modifier.padding(top = 32.dp))
                        Text(
                            "Next unknown number, look for Send to AI.",
                            style = BodyText.copy(fontSize = 17.sp, lineHeight = 26.sp), modifier = Modifier.padding(top = 16.dp),
                        )
                    }
                }
                Spacer(Modifier.height(40.dp))
            }
        }

        // One main button per page, and a quiet way past it.
        val step = steps.getOrNull(page - 1)
        when {
            page == 0 -> PrimaryButton("Get started", Modifier.fillMaxWidth()) { page = 1 }
            step != null && !step.done -> PrimaryButton(step.button, Modifier.fillMaxWidth(), onClick = step.ask)
            step != null -> PrimaryButton("Continue", Modifier.fillMaxWidth()) { page++ }
            page == steps.size + 1 && forwardingNumber.isNotBlank() -> PrimaryButton("Open the dialer", Modifier.fillMaxWidth()) { forwardingOn(context) }
            else -> PrimaryButton(if (page == last) "Go to my calls" else "Continue", Modifier.fillMaxWidth()) { if (page == last) onDone() else page++ }
        }
        Box(Modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.Center) {
            val quiet = when {
                page == 0 || page == last -> null
                page == steps.size + 1 -> "I've done this"
                step != null && !step.done -> "Not now"
                else -> null
            }
            if (quiet != null) Text(
                quiet, color = Body, fontSize = 15.sp,
                modifier = Modifier.press { page++ }.padding(horizontal = 20.dp, vertical = 12.dp),
            )
        }
        Spacer(Modifier.width(0.dp))
    }
}

/** The picture at the top of a step: its icon in a soft circle. */
@Composable
private fun StepMark(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Box(Modifier.size(72.dp).background(Surface1, CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = Ink, modifier = Modifier.size(30.dp))
    }
}
