package dev.minimal.launcher.service

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.minimal.launcher.data.Apps
import dev.minimal.launcher.data.Store
import dev.minimal.launcher.ui.LocalT
import dev.minimal.launcher.ui.OutlineBtn
import dev.minimal.launcher.ui.sz
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun OverlayPanel(kind: String, pkg: String, lastLen: Long?) {
    val s = FocusService.instance ?: return
    val t = LocalT.current
    val label = Apps.labelOf(pkg)
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable(enabled = false) {}
            .windowInsetsPadding(WindowInsets.systemBars),
        contentAlignment = if (kind == "nudge") Alignment.Center else Alignment.BottomCenter,
    ) {
        // Long questions (e.g. Anki cards) scroll inside the panel instead of pushing the buttons off screen.
        Column(
            Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 16.dp).fillMaxWidth()
                .background(t.bg, RoundedCornerShape(24.dp)).border(1.dp, t.fg, RoundedCornerShape(24.dp))
                .clip(RoundedCornerShape(24.dp))
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
        ) {
            Text(label, fontSize = sz(12), color = t.dim)
            Spacer(Modifier.height(4.dp))
            when (kind) {
                "picker" -> Picker(label) { m -> s.startSession(pkg, m) }
                "delay" -> Delay(label) { s.toPicker(pkg) }
                "timeup" -> TimeUp(label, lastLen, pkg)
                "blocked" -> Blocked(label, pkg)
                "nudge" -> Nudge(label)
                "challenge" -> dev.minimal.launcher.ui.ChallengeView(
                    label, dev.minimal.launcher.data.Challenge.questionsFor(pkg), dev.minimal.launcher.data.Challenge.overrunsToday(pkg),
                    onSolved = { s.afterChallenge(pkg) }, onGiveUp = { s.closeApp() },
                )
            }
        }
    }
}

@Composable
private fun Picker(label: String, onPick: (Int) -> Unit) {
    val s = FocusService.instance ?: return
    val t = LocalT.current
    var custom by remember { mutableStateOf(false) }
    var minutes by remember { mutableIntStateOf(60) }
    Text("How much time do you want to spend on $label now?", fontSize = sz(17), fontWeight = FontWeight.Medium)
    Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(5, 10, 15).forEach { m ->
            Column(
                Modifier.weight(1f).background(t.card, RoundedCornerShape(12.dp)).clickable { onPick(m) }.padding(vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("$m", fontSize = sz(20), fontWeight = FontWeight.Medium)
                Text("MIN", fontSize = sz(10), color = t.dim)
            }
        }
    }
    Box(Modifier.fillMaxWidth().clickable { custom = !custom }.padding(8.dp), contentAlignment = Alignment.Center) {
        Icon(if (custom) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, "Custom time", tint = t.fg)
    }
    if (custom) {
        Text("Custom time", Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontSize = sz(13))
        Spacer(Modifier.height(8.dp))
        Row(Modifier.border(1.dp, t.faint, RoundedCornerShape(12.dp)).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlineBtn("–") { minutes = (minutes - 5).coerceAtLeast(1) }
            Column(Modifier.width(80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$minutes", fontSize = sz(20), fontWeight = FontWeight.Medium)
                Text("MINUTES", fontSize = sz(10), color = t.dim)
            }
            OutlineBtn("+") { minutes = (minutes + 5).coerceAtMost(600) }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.weight(1f).border(1.dp, t.fg, RoundedCornerShape(12.dp)).clickable { onPick(minutes) }.padding(12.dp),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.AutoMirrored.Filled.ArrowForward, "Start", tint = t.fg) }
        }
    }
    Spacer(Modifier.height(12.dp))
    OutlineBtn("Close app", Modifier.fillMaxWidth()) { s.closeApp() }
}

@Composable
private fun Delay(label: String, onDone: () -> Unit) {
    val s = FocusService.instance ?: return
    val t = LocalT.current
    val total = Store.launchDelaySec.coerceAtLeast(1)
    val progress = remember { Animatable(0f) }
    var left by remember { mutableIntStateOf(total) }
    LaunchedEffect(Unit) {
        val start = System.currentTimeMillis()
        kotlinx.coroutines.coroutineScope {
            launch { progress.animateTo(1f, tween(total * 1000, easing = LinearEasing)) }
            while (left > 0) {
                delay(200)
                left = total - ((System.currentTimeMillis() - start) / 1000).toInt()
            }
        }
        onDone()
    }
    Text("Are you sure you want to open $label?", fontSize = sz(17), fontWeight = FontWeight.Medium)
    Spacer(Modifier.height(20.dp))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(110.dp)) {
            val sw = 3.dp.toPx()
            drawArc(t.faint, 0f, 360f, false, style = Stroke(sw))
            drawArc(t.fg, -90f, 360f * progress.value, false, style = Stroke(sw))
        }
        Text("${left.coerceAtLeast(0)}", fontSize = sz(28))
    }
    Spacer(Modifier.height(20.dp))
    OutlineBtn("Close", Modifier.fillMaxWidth()) { s.closeApp() }
}

@Composable
private fun TimeUp(label: String, lastLen: Long?, pkg: String) {
    val s = FocusService.instance ?: return
    val mins = ((lastLen ?: 0L) / 60_000).toInt()
    Text(
        if (mins > 0) "Your $mins min on $label are over." else "Your time on $label is over.",
        fontSize = sz(17), fontWeight = FontWeight.Medium,
    )
    Spacer(Modifier.height(16.dp))
    OutlineBtn("Close app", Modifier.fillMaxWidth(), filled = true) { s.closeApp() }
    Spacer(Modifier.height(8.dp))
    if (Store.whenOver == 2) {
        OutlineBtn("Remind me in 5 min", Modifier.fillMaxWidth()) { s.remindLater(pkg) }
    } else {
        OutlineBtn("I need more time", Modifier.fillMaxWidth()) { s.moreTime(pkg) }
    }
}

/** Shown over a feed after a long scrolling streak: one random leisure app instead. */
@Composable
private fun Nudge(label: String) {
    val s = FocusService.instance ?: return
    val t = LocalT.current
    val apps = remember { Apps.packages().filter { it.pkg in Store.leisureApps }.shuffled() }
    var i by remember { mutableIntStateOf(0) }
    Text("You've been scrolling $label for a while", fontSize = sz(13), color = t.dim)
    Spacer(Modifier.height(6.dp))
    if (apps.isEmpty()) {
        Text("Maybe do something else for a bit?", fontSize = sz(19), fontWeight = FontWeight.Medium)
        Text("Pick leisure apps in Settings → Free time suggestions, and they'll be suggested here.", fontSize = sz(12), color = t.dim)
        Spacer(Modifier.height(14.dp))
        OutlineBtn("Close $label", Modifier.fillMaxWidth(), filled = true) { s.closeApp() }
    } else {
        val a = apps[i % apps.size]
        Text("How about ${a.label} instead?", fontSize = sz(21), fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(16.dp))
        OutlineBtn("Open ${a.label}", Modifier.fillMaxWidth(), filled = true) { s.openInstead(a) }
        if (apps.size > 1) {
            Spacer(Modifier.height(8.dp))
            OutlineBtn("Something else", Modifier.fillMaxWidth()) { i++ }
        }
    }
    Spacer(Modifier.height(8.dp))
    OutlineBtn("Keep scrolling", Modifier.fillMaxWidth()) { s.dismissPanel() }
}

@Composable
private fun Blocked(label: String, pkg: String) {
    val s = FocusService.instance ?: return
    val until = Store.blockedUntilText(pkg)
    val fmt = if (until - System.currentTimeMillis() > 20 * 3600_000L) "EEE d MMM, HH:mm" else "HH:mm"
    Text("$label is blocked", fontSize = sz(19), fontWeight = FontWeight.Medium)
    if (until > 0) Text("until " + SimpleDateFormat(fmt, Locale.getDefault()).format(Date(until)), fontSize = sz(14), color = LocalT.current.dim)
    Spacer(Modifier.height(16.dp))
    OutlineBtn("OK", Modifier.fillMaxWidth()) { s.dismissPanel() }
}
