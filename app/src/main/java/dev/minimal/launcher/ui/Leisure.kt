package dev.minimal.launcher.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.minimal.launcher.Nav
import dev.minimal.launcher.data.Apps
import dev.minimal.launcher.data.FreeTime
import dev.minimal.launcher.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun timeText(ms: Long): String {
    val day = 24 * 3600_000L
    val sameDay = SimpleDateFormat("yyyyMMdd", Locale.US).let { it.format(Date(ms)) == it.format(Date()) }
    val f = if (sameDay || ms - System.currentTimeMillis() < day / 2) "HH:mm" else "EEE HH:mm"
    return SimpleDateFormat(f, Locale.getDefault()).format(Date(ms))
}

private fun freeText(s: FreeTime.State) = if (s.until == null) "Free for the rest of the day" else "Free until ${timeText(s.until)}"

/** Small pill under the top of the home screen, only while the calendar is free. */
@Composable
fun LeisureChip(now: Date) {
    val ctx = LocalContext.current.applicationContext
    val tick = Nav.resumeTick
    val state by produceState<FreeTime.State?>(null, now, tick, Store.leisureOn, Store.leisureMinFree, Store.leisureFrom, Store.leisureTo, Store.leisureIgnoreAllDay, Store.leisureSkipCals) {
        value = withContext(Dispatchers.IO) { FreeTime.suggestion(ctx, now.time) }
    }
    var open by remember { mutableStateOf(false) }
    val t = LocalT.current
    val s = state ?: return
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(
            Modifier.border(1.dp, t.faint, RoundedCornerShape(50)).clickable { open = true }.padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Spa, null, tint = t.fg, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text("${freeText(s)} · take a break", fontSize = sz(13))
        }
    }
    if (open) LeisurePicker(s) { open = false }
}

@Composable
private fun LeisurePicker(s: FreeTime.State, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val t = LocalT.current
    val apps = Apps.packages().filter { it.pkg in Store.leisureApps }
    PanelDialog(onClose) {
        Text(freeText(s), Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp), fontSize = sz(12), color = t.dim)
        Text("Something good for the break?", Modifier.padding(horizontal = 20.dp, vertical = 4.dp), fontSize = sz(18))
        Spacer(Modifier.height(6.dp))
        if (apps.isEmpty()) Hint("No leisure apps yet. Pick the ones for reading, languages, music…")
        apps.forEach { a ->
            Text(
                a.label, Modifier.fillMaxWidth().clickable { onClose(); Apps.launch(ctx, a) }.padding(horizontal = 20.dp, vertical = 11.dp),
                fontSize = sz(18),
            )
        }
        Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlineBtn(if (apps.isEmpty()) "Choose apps" else "Edit list", Modifier.weight(1f)) { onClose(); Nav.go("leisure") }
            OutlineBtn("Not now", Modifier.weight(1f)) { onClose() }
        }
    }
}

@Composable
fun LeisureSettings(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var permTick by remember { mutableIntStateOf(0) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permTick++ }
    @Suppress("UNUSED_VARIABLE") val tick = Nav.resumeTick
    val allowed = remember(permTick, tick) { FreeTime.allowed(ctx) }
    var cals by remember { mutableStateOf<List<FreeTime.Cal>>(emptyList()) }
    val status by produceState<String?>(null, allowed, Store.leisureIgnoreAllDay, Store.leisureSkipCals) {
        value = if (!allowed) null else withContext(Dispatchers.IO) {
            val st = FreeTime.state(ctx)
            if (st.free) freeText(st) else "Busy: ${st.busy?.title} until ${timeText(st.busy!!.end)}"
        }
    }
    LaunchedEffect(allowed) { if (allowed) cals = withContext(Dispatchers.IO) { FreeTime.calendars(ctx) } }

    ToggleListScreen(
        "Free time suggestions", onBack, "Leisure apps", Apps.packages(),
        isOn = { it.pkg in Store.leisureApps },
        onToggle = { a, on -> Store.leisureApps = if (on) Store.leisureApps + a.pkg else Store.leisureApps - a.pkg },
    ) {
        item {
            SwitchRow(
                "Suggest a break when I'm free", Store.leisureOn,
                sub = "When your calendar has nothing on, a \"Free until …\" button appears on the home screen. Tap it to pick one of your leisure apps.",
            ) { Store.leisureOn = it }
            if (!allowed) {
                Hint("The launcher reads the phone's calendar, which Google Calendar syncs into. No Google sign-in needed.")
                Box(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    OutlineBtn("Allow calendar access", filled = true) { perm.launch(Manifest.permission.READ_CALENDAR) }
                }
            } else {
                status?.let { Hint("Now: $it") }
            }

            Text("Show it when the free window is at least", Modifier.padding(start = 20.dp, top = 14.dp), fontSize = sz(17))
            Row(Modifier.padding(start = 20.dp, top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15, 30, 60).forEach { m -> OutlineBtn("$m min", filled = Store.leisureMinFree == m) { Store.leisureMinFree = m } }
            }

            Text("When", Modifier.padding(start = 20.dp, top = 14.dp), fontSize = sz(17))
            RadioRow("Around the clock", Store.leisureFrom == Store.leisureTo, 8) { Store.leisureFrom = 0; Store.leisureTo = 0 }
            RadioRow("08:00 – 03:00", Store.leisureFrom == 8 && Store.leisureTo == 3, 8) { Store.leisureFrom = 8; Store.leisureTo = 3 }
            RadioRow("08:00 – 23:00", Store.leisureFrom == 8 && Store.leisureTo == 23, 8) { Store.leisureFrom = 8; Store.leisureTo = 23 }

            SwitchRow("Ignore all-day events", Store.leisureIgnoreAllDay, sub = "Birthdays, holidays and day-long reminders don't make you busy.") {
                Store.leisureIgnoreAllDay = it
            }
            Hint("Events marked \"Free\" in Google Calendar and events you declined don't count either.")

            if (cals.isNotEmpty()) {
                Text("Calendars that count", Modifier.padding(start = 20.dp, top = 14.dp), fontSize = sz(17))
                cals.forEach { c ->
                    SwitchRow(c.name, c.id.toString() !in Store.leisureSkipCals, sub = c.account.takeIf { it.isNotBlank() && it != c.name }, indent = 8) { on ->
                        Store.leisureSkipCals = if (on) Store.leisureSkipCals - c.id.toString() else Store.leisureSkipCals + c.id.toString()
                    }
                }
            }
        }
    }
}
