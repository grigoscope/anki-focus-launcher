package dev.minimal.launcher.ui

import android.annotation.SuppressLint
import android.app.SearchManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.systemGestureExclusion
import kotlin.math.abs
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.minimal.launcher.data.AppInfo
import dev.minimal.launcher.data.Assistant
import dev.minimal.launcher.service.Radio
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Mic
import dev.minimal.launcher.data.Apps
import dev.minimal.launcher.data.Store
import dev.minimal.launcher.service.FocusService
import kotlinx.coroutines.delay
import java.util.Date

@Composable
fun rememberBattery(): Pair<Int, Boolean> {
    val ctx = LocalContext.current
    var level by remember { mutableIntStateOf(100) }
    var charging by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val s = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                if (l >= 0) level = l * 100 / s
                val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
            }
        }
        ctx.registerReceiver(r, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        onDispose { ctx.unregisterReceiver(r) }
    }
    return level to charging
}

@Composable
fun rememberNow(): Date {
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            delay(60_000L - System.currentTimeMillis() % 60_000L + 50)
        }
    }
    return now
}

@SuppressLint("WrongConstant")
fun expandNotifications(ctx: Context) {
    if (FocusService.instance?.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS) == true) return
    try {
        val sb = ctx.getSystemService("statusbar")
        Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sb)
    } catch (e: Exception) {
        Toast.makeText(ctx, "Can't open notifications", Toast.LENGTH_SHORT).show()
    }
}

fun doSwipeUp(ctx: Context, openDrawer: () -> Unit) {
    when (val t = Store.swipeUpTarget) {
        "" -> openDrawer()
        "web" -> try {
            ctx.startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, "").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { openDrawer() }
        else -> Apps.byKey(t)?.let { Apps.launch(ctx, it) } ?: openDrawer()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(openDrawer: () -> Unit, onMenu: (AppInfo) -> Unit) {
    val ctx = LocalContext.current
    val t = LocalT.current
    val now = rememberNow()
    val (level, charging) = rememberBattery()
    val favs = Store.favorites.mapNotNull { Apps.byKey(it) }
    var voice by remember { mutableStateOf(false) }
    var radioPicker by remember { mutableStateOf(false) }

    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                var dx = 0f
                var dy = 0f
                val min = 60.dp.toPx()
                detectDragGestures(
                    onDragStart = { dx = 0f; dy = 0f },
                    onDragEnd = {
                        if (abs(dy) > abs(dx)) {
                            if (dy < -min && Store.swipeUpOn) doSwipeUp(ctx, openDrawer)
                            else if (dy > min && Store.swipeDownOn) expandNotifications(ctx)
                        } else {
                            if (dx < -min && Store.swipeLeftOn) Apps.openShortcut(ctx, Store.cameraApp, Apps.cameraIntent)
                            else if (dx > min && Store.swipeRightOn) Apps.openGallery(ctx)
                        }
                    },
                ) { _, d -> dx += d.x; dy += d.y }
            }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    if (!Store.doubleTapOn) return@detectTapGestures
                    if (FocusService.instance?.lock() != true)
                        Toast.makeText(ctx, "Turn on the accessibility service (Settings → Permissions) to lock by double tap", Toast.LENGTH_LONG).show()
                })
            }
            .statusBarsPadding().navigationBarsPadding(),
    ) {
        // With gesture navigation the screen edges mean "back". Claim a 200 dp band
        // in the middle of each edge so a swipe started there reaches the launcher.
        Box(Modifier.align(Alignment.CenterStart).width(32.dp).height(200.dp).systemGestureExclusion())
        Box(Modifier.align(Alignment.CenterEnd).width(32.dp).height(200.dp).systemGestureExclusion())
        Column(Modifier.fillMaxSize()) {
            @Suppress("UNUSED_VARIABLE") val tick = dev.minimal.launcher.Nav.resumeTick
            val needsService = (Store.reminderOn && Store.reminderApps.isNotEmpty()) || Store.schedules.any { it.enabled } ||
                Store.blockUntil.values.any { it > System.currentTimeMillis() } || Store.shortsBlock || Store.monoOn
            if (needsService && !FocusService.running.value) {
                Text(
                    "Focus is off: time limits and blocking don't work. Tap to fix.",
                    Modifier.fillMaxWidth().clickable { dev.minimal.launcher.Nav.go("setup") }.padding(horizontal = 24.dp, vertical = 10.dp),
                    fontSize = sz(13), color = t.fg,
                )
            } else Spacer(Modifier.height(16.dp))
            LeisureChip(now)
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                ClockCircle(now, level, charging) {
                    if (Store.alarmApp != "-") Apps.openShortcut(ctx, Store.alarmApp, Apps.alarmIntent)
                }
            }
            Spacer(Modifier.weight(1f))
            if (favs.isEmpty()) {
                Text(
                    "Swipe up for all apps.\nLong-press an app to add it here.",
                    Modifier.padding(horizontal = 24.dp), color = t.dim, fontSize = sz(14),
                )
            }
            favs.forEach { a ->
                Text(
                    a.label, fontSize = sz(20),
                    modifier = Modifier.fillMaxWidth()
                        .combinedClickable(onLongClick = { onMenu(a) }) { Apps.launch(ctx, a) }
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                )
            }
            Spacer(Modifier.weight(0.6f))
            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                if (Store.phoneApp != "-") IconButton(onClick = { Apps.openShortcut(ctx, Store.phoneApp, Apps.dialIntent) }, Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.Default.Call, "Phone", tint = t.fg)
                }
                if (Store.micOn) Box(
                    Modifier.align(Alignment.Center).size(56.dp).clip(CircleShape).border(1.dp, t.fg, CircleShape)
                        .combinedClickable(onLongClick = { voice = true }) { Assistant.launch(ctx) },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Default.Mic, "Talk to assistant", tint = t.fg, modifier = Modifier.size(28.dp)) }
                if (Store.radioOn) Box(
                    Modifier.align(Alignment.CenterEnd).size(48.dp).clip(CircleShape)
                        .combinedClickable(onLongClick = { radioPicker = true }) { Radio.toggle(ctx) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(if (Radio.on.value) Icons.Default.GraphicEq else Icons.Outlined.Radio, if (Radio.on.value) "Stop radio" else "Play lofi radio", tint = t.fg)
                }
            }
        }
    }
    if (voice) VoiceSheet { voice = false }
    if (radioPicker) RadioPicker { radioPicker = false }
}

@Composable
fun RadioPicker(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var custom by remember { mutableStateOf(if (Radio.stations.none { it.url == Store.radioUrl }) Store.radioUrl else "") }
    PanelDialog(onDismiss) {
        Text("Radio station", Modifier.padding(20.dp, 12.dp), fontSize = sz(17))
        Radio.stations.forEach { st ->
            RadioRow(st.name, Store.radioUrl == st.url) { Store.radioUrl = st.url; Radio.restartIfOn(ctx); onDismiss() }
        }
        Hint("Or paste a stream link (mp3 / aac / m3u8):")
        SearchField(custom, { custom = it.trim() }, "https://…", onDone = {
            if (custom.startsWith("http")) { Store.radioUrl = custom; Radio.restartIfOn(ctx); onDismiss() }
        })
        Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.CenterEnd) {
            OutlineBtn("Use link", enabled = custom.startsWith("http")) { Store.radioUrl = custom; Radio.restartIfOn(ctx); onDismiss() }
        }
    }
}

@Composable
fun MicPicker(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val opts = remember { Assistant.options(ctx) }
    PanelDialog(onDismiss) {
        Text("Mic button opens", Modifier.padding(20.dp, 12.dp), fontSize = sz(17))
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
            opts.forEach { o -> RadioRow(o.title, Store.micTarget == o.key) { Store.micTarget = o.key; onDismiss() } }
        }
        if (opts.none { it.key.startsWith("pkg:") })
            Hint("Claude and ChatGPT aren't installed. Install one of them for voice chat.")
    }
}

@Composable
fun ClockCircle(now: Date, level: Int, charging: Boolean, onClick: () -> Unit) {
    val t = LocalT.current
    val ctx = LocalContext.current
    val animate = charging && Store.chargingAnim && !t.eink
    val pulse = if (animate) {
        rememberInfiniteTransition(label = "c").animateFloat(0.25f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "p").value
    } else 1f
    Box(
        Modifier.size(170.dp).clip(CircleShape).combinedClickableCompat(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize().padding(3.dp)) {
            val sw = 2.5.dp.toPx()
            val inset = sw / 2
            val s = Size(size.width - sw, size.height - sw)
            drawArc(t.faint, 0f, 360f, false, Offset(inset, inset), s, style = Stroke(sw))
            drawArc(t.fg.copy(alpha = pulse), -90f, 360f * level / 100f, false, Offset(inset, inset), s, style = Stroke(sw))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(formatTime(now, Store.timeFormat, DateFormat.is24HourFormat(ctx)), fontSize = sz(38))
            val d = formatDate(now, Store.dateFormat)
            if (d.isNotEmpty()) Text(d, fontSize = sz(10))
            if (charging) Text("$level%", fontSize = sz(10), color = t.dim)
        }
    }
}

@Composable
private fun Modifier.combinedClickableCompat(onClick: () -> Unit): Modifier =
    this.then(Modifier.pointerInput(Unit) { detectTapGestures(onTap = { onClick() }) })
