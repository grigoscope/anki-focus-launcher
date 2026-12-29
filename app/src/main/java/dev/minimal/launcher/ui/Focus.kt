package dev.minimal.launcher.ui

import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.minimal.launcher.Nav
import dev.minimal.launcher.data.AppInfo
import dev.minimal.launcher.data.Apps
import dev.minimal.launcher.data.Schedule
import dev.minimal.launcher.data.Store
import dev.minimal.launcher.data.Usage
import dev.minimal.launcher.service.FocusService
import dev.minimal.launcher.service.NotifService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val unblockable = setOf("com.android.settings")

@Composable
fun rememberUsage7d(): Map<String, Long> {
    val ctx = LocalContext.current
    var m by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    LaunchedEffect(Unit) { m = withContext(Dispatchers.IO) { Usage.perApp(ctx, Usage.startOfDay(6)) } }
    return m
}

@Composable
fun ServiceBanner() {
    if (FocusService.running.value) return
    val t = LocalT.current
    Text(
        "The accessibility service is off, so this won't work yet. Tap to set it up.",
        Modifier.fillMaxWidth().clickable { Nav.go("setup") }.background(t.card).padding(16.dp),
        fontSize = sz(13),
    )
}

/** Settings rows on top, then a searchable app list with switches, all in one scroll. */
@Composable
fun ToggleListScreen(
    title: String, onBack: () -> Unit, listTitle: String, apps: List<AppInfo>,
    isOn: (AppInfo) -> Boolean, extra: ((AppInfo) -> String?)? = null, onToggle: (AppInfo, Boolean) -> Unit,
    header: LazyListScope.() -> Unit,
) {
    var q by remember { mutableStateOf("") }
    val t = LocalT.current
    // Keep order stable while the screen is open: selected first at entry.
    val initialOn = remember { apps.filter(isOn).map { it.pkg }.toSet() }
    val shown = apps.filter { q.isBlank() || it.label.contains(q, true) }
        .sortedWith(compareByDescending<AppInfo> { it.pkg in initialOn }.thenBy { it.label.lowercase() })
    Screen(title, onBack) {
        LazyColumn(Modifier.fillMaxSize()) {
            header()
            item {
                Text(listTitle, Modifier.padding(start = 20.dp, top = 16.dp), fontSize = sz(17))
                SearchField(q, { q = it }, "Search apps")
                HorizontalDivider(color = t.faint)
            }
            items(shown, key = { it.key }) { a -> SwitchRow(a.label, isOn(a), sub = extra?.invoke(a), indent = 8) { onToggle(a, it) } }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }
}

// ---------------- In-app time reminder ----------------

@Composable
fun ReminderScreen(onBack: () -> Unit) {
    val t = LocalT.current
    ToggleListScreen(
        "In-app time reminder", onBack, "Apply to following apps", Apps.packages(),
        isOn = { it.pkg in Store.reminderApps },
        onToggle = { a, on -> Store.reminderApps = if (on) Store.reminderApps + a.pkg else Store.reminderApps - a.pkg },
    ) {
        item {
            ServiceBanner()
            SwitchRow("In-app time reminder active", Store.reminderOn, sub = "Limits how long you stay when you open these apps") { Store.reminderOn = it }
            Text("Time limit", Modifier.padding(start = 20.dp, top = 8.dp), fontSize = sz(17))
            Row(Modifier.padding(start = 20.dp, top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 15, 0).forEach { m -> OutlineBtn(if (m == 0) "Ask" else "$m min", filled = Store.autoLimitMin == m) { Store.autoLimitMin = m } }
            }
            Hint(
                if (Store.autoLimitMin == 0) "Asks how long each time you open the app."
                else "Starts a ${Store.autoLimitMin}-minute limit right away. The time only runs while the app is open: leave and come back, and it continues from what was left. Resets at midnight."
            )
            SwitchRow(
                "Nudge when I keep scrolling", Store.nudgeOn,
                sub = "After a long scrolling streak in these apps, a popup suggests one of your leisure apps (Settings → Free time suggestions). At most once per 5 min.",
            ) { Store.nudgeOn = it }
            if (Store.nudgeOn) Row(Modifier.padding(start = 28.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(20, 45, 90, 180).forEach { s -> OutlineBtn(if (s < 60) "$s s" else "${s / 60} min", filled = Store.nudgeSec == s) { Store.nudgeSec = s } }
            }
            SwitchRow("Floating progress bar", Store.floatingBar, sub = "Thin bar on top of the app with the time left") { Store.floatingBar = it }
            SwitchRow("Mindful launch delay", Store.launchDelay, sub = "Countdown before the app opens") { Store.launchDelay = it }
            if (Store.launchDelay) Row(Modifier.padding(start = 28.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 15, 30).forEach { s -> OutlineBtn("$s s", filled = Store.launchDelaySec == s) { Store.launchDelaySec = s } }
            }
            Text("When time is over", Modifier.padding(start = 20.dp, top = 12.dp), fontSize = sz(17))
            RadioRow("Mindful extension delay", Store.whenOver == 0, 8) { Store.whenOver = 0 }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { RadioRow("Exit and block for ${Store.exitBlockMin} min", Store.whenOver == 1, 8) { Store.whenOver = 1 } }
                OutlineBtn("–") { Store.exitBlockMin = (Store.exitBlockMin - 5).coerceAtLeast(5) }
                Spacer(Modifier.size(6.dp))
                OutlineBtn("+") { Store.exitBlockMin = (Store.exitBlockMin + 5).coerceAtMost(240) }
                Spacer(Modifier.size(16.dp))
            }
            RadioRow("Only remind", Store.whenOver == 2, 8) { Store.whenOver = 2 }
            HorizontalDivider(Modifier.padding(top = 8.dp), color = t.faint)
        }
    }
}

// ---------------- Block now ----------------

private val blockSteps = listOf(1, 2, 3, 4, 6, 8, 12, 24, 48, 72, 168, 336, 720) // hours

private fun hoursText(h: Int) = when {
    h < 24 -> if (h == 1) "1 hour" else "$h hours"
    h % 24 == 0 -> (h / 24).let { if (it == 1) "24 hours" else "$it days" }
    else -> "$h hours"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BlockNowScreen(prePkg: String, onBack: () -> Unit) {
    val t = LocalT.current
    val ctx = LocalContext.current
    var sel by remember { mutableStateOf(if (prePkg.isNotEmpty()) setOf(prePkg) else emptySet()) }
    var step by remember { mutableFloatStateOf(7f) }
    val usage = rememberUsage7d()
    val hours = blockSteps[step.roundToInt().coerceIn(0, blockSteps.lastIndex)]
    val now = System.currentTimeMillis()
    val blocked = Store.blockUntil.filter { it.value > now }
    val candidates = Apps.packages().filter { it.pkg !in sel && it.pkg !in unblockable }
        .sortedWith(compareByDescending<AppInfo> { usage[it.pkg] ?: 0L }.thenBy { it.label.lowercase() })

    Screen("Block now", onBack) {
        LazyColumn(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            item {
                ServiceBanner()
                val spent = sel.sumOf { usage[it] ?: 0L }
                Text("You spent ${Usage.fmt(spent)} on these apps in the last 7 days.", Modifier.padding(20.dp), textAlign = TextAlign.Center, fontSize = sz(17))
                Text("Block for", fontSize = sz(17))
                Text(hoursText(hours), Modifier.padding(8.dp), fontSize = sz(20), fontWeight = FontWeight.Medium)
                Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("1h", fontSize = sz(13))
                    Slider(step, { step = it }, Modifier.weight(1f).padding(horizontal = 8.dp), valueRange = 0f..blockSteps.lastIndex.toFloat(), steps = blockSteps.size - 2)
                    Text("30d", fontSize = sz(13))
                }
                FlowRow(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    sel.forEach { p ->
                        OutlineBtn("${Apps.labelOf(p)} ${Usage.fmt(usage[p] ?: 0L)}  ✕") { sel = sel - p }
                    }
                    if (sel.isEmpty()) Text("Pick apps below", color = t.dim, fontSize = sz(14))
                }
                SlideToConfirm("SLIDE TO BLOCK", enabled = sel.isNotEmpty()) {
                    val until = System.currentTimeMillis() + hours * 3_600_000L
                    Store.blockUntil = Store.blockUntil.filterValues { it > System.currentTimeMillis() } +
                        sel.associateWith { maxOf(until, Store.blockUntil[it] ?: 0L) }
                    ctx.toast("Blocked ${sel.size} app(s) for ${hoursText(hours)}")
                    sel = emptySet()
                }
                Spacer(Modifier.height(12.dp))
                OutlineBtn("See also: Blocking schedules  ›") { Nav.go("schedules") }
                if (blocked.isNotEmpty()) {
                    Text("Blocked right now", Modifier.fillMaxWidth().padding(start = 20.dp, top = 20.dp), fontSize = sz(17))
                    blocked.forEach { (p, u) ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
                            Text(Apps.labelOf(p), Modifier.weight(1f), fontSize = sz(16))
                            Text("until " + SimpleDateFormat(if (u - now > 20 * 3_600_000L) "d MMM HH:mm" else "HH:mm", Locale.getDefault()).format(Date(u)),
                                fontSize = sz(14), color = t.dim)
                        }
                    }
                }
                Text("Other apps you may want to block (screen time in the last 7 days)", Modifier.fillMaxWidth().padding(20.dp), fontSize = sz(16))
            }
            items(candidates, key = { it.key }) { a ->
                Row(Modifier.fillMaxWidth().clickable { sel = sel + a.pkg }.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(a.label, Modifier.weight(1f), fontSize = sz(16))
                    usage[a.pkg]?.let { Text(Usage.fmt(it), fontSize = sz(13), color = t.dim) }
                    Icon(Icons.Default.Add, "Add", Modifier.padding(start = 8.dp), tint = t.fg)
                }
            }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }
}

@Composable
fun SlideToConfirm(text: String, enabled: Boolean, onDone: () -> Unit) {
    val t = LocalT.current
    val density = LocalDensity.current
    BoxWithConstraints(
        Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(56.dp)
            .border(1.dp, if (enabled) t.fg else t.faint, RoundedCornerShape(50)),
    ) {
        val thumb = 48.dp
        val maxPx = with(density) { (maxWidth - thumb - 8.dp).toPx() }
        var x by remember { mutableFloatStateOf(0f) }
        Text(text, Modifier.align(Alignment.Center), fontSize = sz(14), fontWeight = FontWeight.Medium, color = if (enabled) t.fg else t.dim)
        Box(
            Modifier.offset { IntOffset(x.roundToInt(), 0) }.padding(4.dp).size(thumb)
                .background(if (enabled) t.fg else t.faint, CircleShape)
                .pointerInput(enabled, maxPx) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragEnd = { if (x > maxPx * 0.85f) onDone(); x = 0f },
                        onDragCancel = { x = 0f },
                    ) { _, d -> x = (x + d).coerceIn(0f, maxPx) }
                },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = t.bg) }
    }
}

// ---------------- Blocking schedules ----------------

private val dayLetters = listOf("S", "M", "T", "W", "T", "F", "S")

@Composable
fun SchedulesScreen(onBack: () -> Unit) {
    val t = LocalT.current
    val ctx = LocalContext.current
    Screen("Blocking schedules", onBack, actions = {
        IconButton(onClick = { Nav.go("schedule:0") }) { Icon(Icons.Default.Add, "New schedule", tint = t.fg) }
    }) {
        LazyColumn(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { ServiceBanner() }
            items(Store.schedules, key = { it.id }) { s ->
                Column(
                    Modifier.fillMaxWidth().background(t.card, RoundedCornerShape(8.dp)).clickable { Nav.go("schedule:${s.id}") }.padding(14.dp),
                ) {
                    Text("${hhmm(s.start)} – ${hhmm(s.end)}" + (if (s.notify) "   🔔" else ""), fontSize = sz(12), color = t.dim)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.name, fontSize = sz(19))
                            Text(if (s.apps.isEmpty()) "No apps chosen" else s.apps.joinToString { Apps.labelOf(it) }, fontSize = sz(12), color = t.dim, maxLines = 1)
                        }
                        Row {
                            dayLetters.forEachIndexed { i, l ->
                                Text(l, Modifier.padding(horizontal = 2.dp), fontSize = sz(11), color = if (s.dayOn(i)) t.fg else t.faint,
                                    fontWeight = if (s.dayOn(i)) FontWeight.Bold else FontWeight.Normal)
                            }
                        }
                        Spacer(Modifier.size(8.dp))
                        LSwitch(s.enabled) { on ->
                            if (!on && s.isActive(System.currentTimeMillis())) ctx.toast("Can't switch off a running schedule")
                            else Store.schedules = Store.schedules.map { if (it.id == s.id) it.copy(enabled = on) else it }
                        }
                    }
                }
            }
            item {
                Hint("While a schedule is active, its apps can't be opened. You can't switch a schedule off or change it while it's running.")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleEdit(id: Long, onBack: () -> Unit) {
    val t = LocalT.current
    val ctx = LocalContext.current
    val orig = Store.schedules.firstOrNull { it.id == id }
    var s by remember { mutableStateOf(orig ?: Schedule(System.currentTimeMillis(), "My schedule", 20 * 60, 23 * 60, 0b1111111, emptySet(), false, true)) }
    var timeFor by remember { mutableStateOf<String?>(null) }
    val usage = rememberUsage7d()
    val running = orig != null && orig.enabled && orig.isActive(System.currentTimeMillis())

    ToggleListScreen(
        if (orig == null) "New schedule" else "Edit schedule", onBack, "Choose apps (screen time in the last 7 days)",
        Apps.packages().filter { it.pkg !in unblockable },
        isOn = { it.pkg in s.apps },
        extra = { a -> usage[a.pkg]?.let { Usage.fmt(it) } },
        onToggle = { a, on -> s = s.copy(apps = if (on) s.apps + a.pkg else s.apps - a.pkg) },
    ) {
        item {
            if (running) Text("This schedule is running now: you can add apps or rename it, other changes are locked until it ends.",
                Modifier.fillMaxWidth().background(t.card).padding(16.dp), fontSize = sz(13))
            SearchField(s.name, { s = s.copy(name = it) }, "Name")
            HorizontalDivider(color = t.faint)
            Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                TimeBox("Start", s.start) { timeFor = "start" }
                TimeBox("End", s.end) { timeFor = "end" }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                dayLetters.forEachIndexed { i, l ->
                    val on = s.dayOn(i)
                    Box(
                        Modifier.size(38.dp).background(if (on) t.fg else t.bg, CircleShape).border(1.dp, t.fg, CircleShape)
                            .clickable { s = s.copy(days = s.days xor (1 shl i)) },
                        contentAlignment = Alignment.Center,
                    ) { Text(l, color = if (on) t.bg else t.fg, fontSize = sz(14)) }
                }
            }
            Spacer(Modifier.height(8.dp))
            SwitchRow("Notify me 10 min before start", s.notify) { on ->
                s = s.copy(notify = on)
                if (on && ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                    ctx.toast("Allow notifications in Settings → More → Permissions")
            }
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (orig != null) IconButton(onClick = {
                    if (running) ctx.toast("Can't delete a running schedule") else { Store.schedules = Store.schedules.filter { it.id != id }; onBack() }
                }) { Icon(Icons.Default.Delete, "Delete", tint = t.fg) }
                OutlineBtn("CANCEL", Modifier.weight(1f)) { onBack() }
                OutlineBtn("SAVE", Modifier.weight(1f), filled = true, enabled = s.days != 0) {
                    val fixed = if (running) s.copy(enabled = true, apps = s.apps + orig!!.apps, start = orig.start, end = orig.end, days = orig.days or s.days) else s
                    Store.schedules = if (orig == null) Store.schedules + fixed else Store.schedules.map { if (it.id == id) fixed else it }
                    onBack()
                }
            }
        }
    }

    timeFor?.let { which ->
        val init = if (which == "start") s.start else s.end
        val st = rememberTimePickerState(init / 60, init % 60, is24Hour = true)
        PanelDialog({ timeFor = null }) {
            Text(if (which == "start") "Start time" else "End time", Modifier.padding(20.dp, 12.dp), fontSize = sz(17))
            Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                TimePicker(st, colors = TimePickerDefaults.colors(
                    clockDialColor = t.card, selectorColor = t.fg, clockDialSelectedContentColor = t.bg, clockDialUnselectedContentColor = t.fg,
                    timeSelectorSelectedContainerColor = t.faint, timeSelectorUnselectedContainerColor = t.card,
                    timeSelectorSelectedContentColor = t.fg, timeSelectorUnselectedContentColor = t.fg,
                ))
            }
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlineBtn("Cancel", Modifier.weight(1f)) { timeFor = null }
                OutlineBtn("OK", Modifier.weight(1f), filled = true) {
                    val v = st.hour * 60 + st.minute
                    s = if (which == "start") s.copy(start = v) else s.copy(end = v)
                    timeFor = null
                }
            }
        }
    }
}

@Composable
private fun TimeBox(label: String, minutes: Int, onClick: () -> Unit) {
    val t = LocalT.current
    Column(
        Modifier.border(1.dp, t.fg, RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 28.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, fontSize = sz(12), color = t.dim)
        Text(hhmm(minutes), fontSize = sz(26))
    }
}

// ---------------- Notification filter ----------------

@Composable
fun NotifFilterScreen(onBack: () -> Unit) {
    val t = LocalT.current
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(if (Store.notifFilterOn) 0 else 1) }
    @Suppress("UNUSED_VARIABLE") val tick = Nav.resumeTick
    val enabled = NotifService.isEnabled(ctx)
    Screen("Notifications", onBack) {
        Row(Modifier.fillMaxWidth()) {
            listOf("FILTERED NOTIFICATIONS", "SETTINGS").forEachIndexed { i, s ->
                Column(Modifier.weight(1f).clickable { tab = i }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(s, Modifier.padding(12.dp), fontSize = sz(12), fontWeight = if (tab == i) FontWeight.Bold else FontWeight.Normal)
                    Box(Modifier.fillMaxWidth().height(2.dp).background(if (tab == i) t.fg else t.bg))
                }
            }
        }
        if (!enabled) Text("Notification access is off. Tap to allow it.",
            Modifier.fillMaxWidth().clickable { Nav.go("setup") }.background(t.card).padding(16.dp), fontSize = sz(13))
        if (tab == 0) {
            val list = Store.filtered.reversed()
            LazyColumn(Modifier.weight(1f)) {
                if (list.isEmpty()) item {
                    Text("Filtered notifications from apps that are not allowed will appear here.", Modifier.fillMaxWidth().padding(32.dp),
                        textAlign = TextAlign.Center, fontSize = sz(14))
                }
                items(list, key = { it.id }) { n ->
                    Column(Modifier.fillMaxWidth().clickable {
                        val pi = NotifService.intents.remove(n.id)
                        try {
                            if (pi != null) pi.send() else Apps.all.value.firstOrNull { it.pkg == n.pkg }?.let { Apps.launch(ctx, it) }
                        } catch (_: Exception) { Apps.all.value.firstOrNull { it.pkg == n.pkg }?.let { Apps.launch(ctx, it) } }
                        Store.filtered = Store.filtered.filter { it.id != n.id }
                    }.padding(horizontal = 20.dp, vertical = 10.dp)) {
                        Text("${Apps.labelOf(n.pkg)} · ${SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(Date(n.time))}", fontSize = sz(12), color = t.dim)
                        if (n.title.isNotEmpty()) Text(n.title, fontSize = sz(16))
                        if (n.text.isNotEmpty()) Text(n.text, fontSize = sz(14), color = t.dim, maxLines = 3)
                    }
                }
            }
            HorizontalDivider(color = t.faint)
            Row(Modifier.fillMaxWidth().clickable { Store.filtered = emptyList(); NotifService.intents.clear() }.padding(20.dp)) {
                Text("Clear all", Modifier.weight(1f), fontSize = sz(17))
                Icon(Icons.Default.Delete, null, tint = t.fg)
            }
        } else {
            var q by remember { mutableStateOf("") }
            val apps = Apps.packages().filter { q.isBlank() || it.label.contains(q, true) }
            LazyColumn(Modifier.weight(1f)) {
                item {
                    SwitchRow("Notification filter active", Store.notifFilterOn, sub = "Ongoing notifications and calls are never filtered.") { Store.notifFilterOn = it }
                    Text("Allow notifications from", Modifier.padding(start = 20.dp, top = 12.dp), fontSize = sz(17))
                    SearchField(q, { q = it }, "Search apps")
                    HorizontalDivider(color = t.faint)
                }
                items(apps, key = { it.key }) { a ->
                    SwitchRow(a.label, a.pkg !in Store.notifMuted, indent = 8) { on ->
                        Store.notifMuted = if (on) Store.notifMuted - a.pkg else Store.notifMuted + a.pkg
                    }
                }
            }
        }
    }
}

// ---------------- Monochrome ----------------

@Composable
fun MonochromeScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val t = LocalT.current
    val granted = ContextCompat.checkSelfPermission(ctx, "android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED
    ToggleListScreen(
        "Monochrome mode", onBack, "Black & white for these apps", Apps.packages(),
        isOn = { it.pkg in Store.monoApps },
        onToggle = { a, on -> Store.monoApps = if (on) Store.monoApps + a.pkg else Store.monoApps - a.pkg; FocusService.instance?.refreshMono() },
    ) {
        item {
            ServiceBanner()
            if (!granted) Text(
                "Needs a one-time permission from a computer. Tap to see the adb command.",
                Modifier.fillMaxWidth().clickable { Nav.go("setup") }.background(t.card).padding(16.dp), fontSize = sz(13),
            )
            SwitchRow(if (Store.monoOn) "Monochrome mode active" else "Monochrome mode deactivated", Store.monoOn,
                sub = "The screen turns grayscale while one of these apps is open") {
                Store.monoOn = it; FocusService.instance?.refreshMono()
            }
        }
    }
}

// ---------------- Short videos ----------------

@Composable
fun ShortsScreen(onBack: () -> Unit) {
    Screen("Block short videos", onBack) {
        ServiceBanner()
        SwitchRow("Block opening short videos", Store.shortsBlock, sub = "Goes back as soon as a short-video player opens") { Store.shortsBlock = it }
        Hint("Works with YouTube Shorts and Instagram Reels. Facebook Reels and Snapchat Spotlight are best effort: those apps change their screens often.")
        Hint("The rest of each app keeps working: you can still watch normal videos, read posts and messages.")
    }
}
