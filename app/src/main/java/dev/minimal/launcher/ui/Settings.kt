package dev.minimal.launcher.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.minimal.launcher.Nav
import dev.minimal.launcher.data.Apps
import dev.minimal.launcher.data.Assistant
import dev.minimal.launcher.data.Store
import dev.minimal.launcher.data.Usage
import dev.minimal.launcher.service.FocusService
import dev.minimal.launcher.service.NotifService
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

@Composable
fun RouteScreen(route: String) {
    val back = { Nav.back() }
    when {
        route == "settings" -> SettingsMain(back)
        route == "reminder" -> ReminderScreen(back)
        route == "challenge" -> ChallengeSettings(back)
        route == "leisure" -> LeisureSettings(back)
        route == "voice" -> VoiceSettings(back)
        route.startsWith("blocknow") -> BlockNowScreen(route.substringAfter(':', ""), back)
        route == "schedules" -> SchedulesScreen(back)
        route.startsWith("schedule:") -> ScheduleEdit(route.substringAfter(':').toLong(), back)
        route == "notif" -> NotifFilterScreen(back)
        route == "mono" -> MonochromeScreen(back)
        route == "shorts" -> ShortsScreen(back)
        route == "hidden" -> HiddenAppsScreen(back)
        route == "theme" -> ColorThemeScreen(back)
        route == "screentime" -> ScreenTimeScreen(back)
        route == "setup" -> SetupScreen(back)
    }
}

@Composable
fun SettingsMain(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var chooser by remember { mutableStateOf<String?>(null) }
    var radio by remember { mutableStateOf<String?>(null) }
    var micPicker by remember { mutableStateOf(false) }
    var radioPicker by remember { mutableStateOf(false) }
    Screen("Settings", onBack) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            NavRow("In-app time reminder") { Nav.go("reminder") }
            NavRow("Free time suggestions", if (Store.leisureOn) "A break button when the calendar is free" else "Off") { Nav.go("leisure") }
            NavRow("Unlock challenges", if (Store.challengeOn) "AnkiDroid words after the limit runs out" else "Off") { Nav.go("challenge") }
            NavRow("Block now") { Nav.go("blocknow") }
            NavRow("Blocking schedules") { Nav.go("schedules") }
            NavRow("Notification filter") { Nav.go("notif") }
            NavRow("Monochrome mode") { Nav.go("mono") }
            NavRow("Block opening short videos") { Nav.go("shorts") }
            ExpandRow("Home screen") {
                NavRow("Phone dialer shortcut", shortcutName(Store.phoneApp), 20) { chooser = "phone" }
                NavRow("Alarm clock app shortcut", shortcutName(Store.alarmApp), 20) { chooser = "alarm" }
                SwitchRow("Mic button", Store.micOn, sub = "Voice chat with Claude or ChatGPT", indent = 20) { Store.micOn = it }
                if (Store.micOn) NavRow("Mic button opens…", "Tap: " + Assistant.title(ctx), 40) { micPicker = true }
                if (Store.micOn) NavRow("Voice commands", "Long-press the mic", 40) { Nav.go("voice") }
                SwitchRow("Radio button", Store.radioOn, sub = "Background lofi radio, bottom right", indent = 20) { Store.radioOn = it }
                if (Store.radioOn) NavRow("Radio station…", dev.minimal.launcher.service.Radio.stationName(), 40) { radioPicker = true }
                NavRow("Time format", timeFormatNames[Store.timeFormat], 20) { radio = "time" }
                NavRow("Date format", dateFormatNames[Store.dateFormat], 20) { radio = "date" }
                SwitchRow("Charging animation", Store.chargingAnim, indent = 20) { Store.chargingAnim = it }
                NavRow("Hidden apps", "${Store.hidden.size} hidden", 20) { Nav.go("hidden") }
                SwitchRow("Automatically open keyboard", Store.autoKeyboard, sub = "In the app list", indent = 20) { Store.autoKeyboard = it }
            }
            ExpandRow("Display") {
                NavRow("Color theme & background", indent = 20) { Nav.go("theme") }
                NavRow("Font size", fontSizeNames[Store.fontSize], 20) { radio = "size" }
                NavRow("Font", fontNames[Store.font], 20) { radio = "font" }
                SwitchRow("Automatically set matching lock screen background", Store.lockWallpaper, indent = 20) { Store.lockWallpaper = it }
            }
            ExpandRow("Gestures") {
                SwitchRow("Swipe up", Store.swipeUpOn, sub = swipeUpName(), indent = 20) { Store.swipeUpOn = it }
                if (Store.swipeUpOn) NavRow("Swipe up opens…", swipeUpName(), 40) { chooser = "swipe" }
                SwitchRow("Swipe left", Store.swipeLeftOn, sub = shortcutName(Store.cameraApp, "Camera"), indent = 20) { Store.swipeLeftOn = it }
                if (Store.swipeLeftOn) NavRow("Swipe left opens…", shortcutName(Store.cameraApp, "Camera"), 40) { chooser = "camera" }
                SwitchRow("Swipe right", Store.swipeRightOn, sub = shortcutName(Store.galleryApp, "Gallery"), indent = 20) { Store.swipeRightOn = it }
                if (Store.swipeRightOn) NavRow("Swipe right opens…", shortcutName(Store.galleryApp, "Gallery"), 40) { chooser = "gallery" }
                SwitchRow("Swipe down to see notifications", Store.swipeDownOn, indent = 20) { Store.swipeDownOn = it }
                SwitchRow("Double-tap to lock", Store.doubleTapOn, sub = if (FocusService.running.value) null else "Needs the accessibility service", indent = 20) { Store.doubleTapOn = it }
            }
            ExpandRow("More") {
                NavRow("Permissions & setup", indent = 20) { Nav.go("setup") }
                NavRow("Change default launcher", indent = 20) {
                    ctx.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                NavRow("About", "Minimal launcher 1.0 · personal build, no ads, no payments", 20) {}
            }
            NavRow("Device settings") { ctx.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            Spacer(Modifier.height(40.dp))
        }
    }

    if (micPicker) MicPicker { micPicker = false }
    if (radioPicker) RadioPicker { radioPicker = false }
    chooser?.let { which ->
        AppChooser(
            title = when (which) { "phone" -> "Phone dialer shortcut"; "camera" -> "Swipe left opens"; "gallery" -> "Swipe right opens"; "alarm" -> "Alarm clock app"; else -> "Swipe up opens" },
            extra = when (which) {
                "swipe" -> listOf("" to "App list", "web" to "Web search")
                "camera" -> listOf("" to "Camera (system default)")
                "gallery" -> listOf("" to "Gallery (system default)")
                else -> listOf("" to "System default", "-" to "Hide button")
            },
            onDismiss = { chooser = null },
        ) { v ->
            when (which) {
                "phone" -> Store.phoneApp = v
                "camera" -> Store.cameraApp = v
                "gallery" -> Store.galleryApp = v
                "alarm" -> Store.alarmApp = v
                else -> Store.swipeUpTarget = v
            }
            chooser = null
        }
    }
    radio?.let { which ->
        val (title, opts, cur) = when (which) {
            "time" -> Triple("Time format", timeFormatNames, Store.timeFormat)
            "date" -> Triple("Date format", dateFormatNames, Store.dateFormat)
            "size" -> Triple("Font size", fontSizeNames, Store.fontSize)
            else -> Triple("Font", fontNames, Store.font)
        }
        PanelDialog({ radio = null }) {
            Text(title, Modifier.padding(20.dp, 12.dp), fontSize = sz(17))
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                opts.forEachIndexed { i, o ->
                    val style = if (which == "font") fontFamily(i) else null
                    androidx.compose.foundation.layout.Row(
                        Modifier.fillMaxWidth().clickable {
                            when (which) { "time" -> Store.timeFormat = i; "date" -> Store.dateFormat = i; "size" -> Store.fontSize = i; else -> Store.font = i }
                            radio = null
                        }.padding(start = 8.dp, end = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.RadioButton(i == cur, null)
                        Text(o, style = if (style != null) TextStyle(fontFamily = style.first, fontWeight = style.second) else TextStyle.Default, fontSize = sz(16))
                    }
                }
            }
        }
    }
}

private fun shortcutName(v: String, def: String = "System default") = when (v) {
    "" -> def
    "-" -> "Hidden"
    else -> Apps.byKey(v)?.label ?: "System default"
}

private fun swipeUpName() = when (val v = Store.swipeUpTarget) {
    "" -> "App list"
    "web" -> "Web search"
    else -> Apps.byKey(v)?.label ?: "App list"
}

@Composable
fun AppChooser(title: String, extra: List<Pair<String, String>>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var q by remember { mutableStateOf("") }
    val t = LocalT.current
    PanelDialog(onDismiss) {
        Text(title, Modifier.padding(20.dp, 12.dp), fontSize = sz(17))
        extra.forEach { (k, v) -> MenuItem(v) { onPick(k) } }
        HorizontalDivider(color = t.faint)
        SearchField(q, { q = it }, "Search apps")
        LazyColumn(Modifier.heightIn(max = 380.dp)) {
            items(Apps.all.value.filter { q.isBlank() || it.label.contains(q, true) }, key = { it.key }) { a -> MenuItem(a.label) { onPick(a.key) } }
        }
    }
}

@Composable
fun HiddenAppsScreen(onBack: () -> Unit) {
    val t = LocalT.current
    var picking by remember { mutableStateOf(false) }
    val hidden = Apps.all.value.filter { it.key in Store.hidden }
    Screen("Hidden apps", onBack) {
        Text("Out of sight, out of mind. Hide apps to use them less and keep your home screen clean. Hidden apps still show up when you search.",
            Modifier.padding(20.dp), fontSize = sz(13), color = t.dim)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (hidden.isEmpty()) Text("No hidden apps", Modifier.fillMaxWidth().padding(40.dp), fontSize = sz(15), color = t.dim,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            hidden.forEach { a ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(a.label, Modifier.weight(1f), fontSize = sz(17))
                    OutlineBtn("Unhide") { Store.hidden = Store.hidden - a.key }
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { OutlineBtn("+  Hide more apps") { picking = true } }
    }
    if (picking) AppChooser("Hide app", emptyList(), { picking = false }) { k ->
        Store.hidden = Store.hidden + k; Store.favorites = Store.favorites - k; picking = false
    }
}

@Composable
fun ColorThemeScreen(onBack: () -> Unit) {
    val t = LocalT.current
    var bg by remember { mutableStateOf(Color(Store.customBg)) }
    var darkText by remember { mutableStateOf(Store.customDarkText) }
    var hex by remember { mutableStateOf("%06X".format(Store.customBg and 0xFFFFFF)) }
    Screen("Color theme & background", onBack) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
            presetThemes.chunked(4).forEachIndexed { r, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEachIndexed { c, th ->
                        val idx = r * 4 + c
                        Box(
                            Modifier.weight(1f).aspectRatio(1.3f).background(th.bg, RoundedCornerShape(10.dp))
                                .border(if (Store.theme == idx) 3.dp else 1.dp, if (Store.theme == idx) t.fg else t.faint, RoundedCornerShape(10.dp))
                                .clickable { Store.theme = idx },
                            contentAlignment = Alignment.Center,
                        ) { Text("Ab", color = th.fg, fontSize = sz(16)) }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            OutlineBtn("E-Ink color" + if (Store.theme == THEME_EINK) "  ✓" else "", Modifier.fillMaxWidth()) { Store.theme = THEME_EINK }
            Spacer(Modifier.height(12.dp))
            OutlineBtn("Use system theme" + if (Store.theme == THEME_SYSTEM) "  ✓" else "", Modifier.fillMaxWidth()) { Store.theme = THEME_SYSTEM }
            Spacer(Modifier.height(20.dp))
            Text("Custom theme" + if (Store.theme == THEME_CUSTOM) "  ✓" else "", fontSize = sz(16))
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlineBtn("Light text", Modifier.weight(1f), filled = !darkText) { darkText = false }
                OutlineBtn("Dark text", Modifier.weight(1f), filled = darkText) { darkText = true }
            }
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                ColorWheel(Modifier.size(220.dp)) { c -> bg = c; hex = "%06X".format(c.toArgb() and 0xFFFFFF) }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).background(bg, CircleShape).border(1.dp, t.fg, CircleShape))
                Spacer(Modifier.width(12.dp))
                Text("#", fontSize = sz(16))
                SearchField(hex, { v ->
                    hex = v.uppercase().filter { it in "0123456789ABCDEF" }.take(6)
                    if (hex.length == 6) bg = Color(0xFF000000 or hex.toLong(16))
                }, "000000", Modifier.weight(1f))
            }
            Spacer(Modifier.height(16.dp))
            Box(
                Modifier.fillMaxWidth().background(bg, RoundedCornerShape(10.dp)).border(1.dp, t.faint, RoundedCornerShape(10.dp)).padding(16.dp),
            ) { Text("Preview: 3:43  Calendar  Chrome", color = if (darkText) Color.Black else Color.White, fontSize = sz(16)) }
            Spacer(Modifier.height(16.dp))
            OutlineBtn("SAVE", Modifier.fillMaxWidth(), filled = true) {
                Store.customBg = bg.toArgb(); Store.customDarkText = darkText; Store.theme = THEME_CUSTOM
            }
            Spacer(Modifier.height(28.dp))
            BackgroundPictureSettings()
            Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
private fun ColorWheel(modifier: Modifier, onColor: (Color) -> Unit) {
    var sel by remember { mutableStateOf<Offset?>(null) }
    var value by remember { mutableFloatStateOf(1f) }
    fun pick(o: Offset, w: Float) {
        val c = Offset(w / 2, w / 2)
        val d = o - c
        val r = min(hypot(d.x, d.y), w / 2)
        val ang = atan2(d.y, d.x)
        val p = Offset(c.x + r * cos(ang), c.y + r * sin(ang))
        sel = p
        val hue = ((Math.toDegrees(ang.toDouble()) + 360) % 360).toFloat()
        onColor(Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, r / (w / 2), value))))
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(
            modifier
                .pointerInput(Unit) { detectTapGestures { pick(it, size.width.toFloat()) } }
                .pointerInput(Unit) { detectDragGestures { ch, _ -> pick(ch.position, size.width.toFloat()) } },
        ) {
            val r = size.minDimension / 2
            drawCircle(Brush.sweepGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)), r)
            drawCircle(Brush.radialGradient(listOf(Color.White, Color.Transparent), center, r), r)
            drawCircle(Color.Black.copy(alpha = 1 - value), r)
            sel?.let { drawCircle(Color.White, 8.dp.toPx(), it); drawCircle(Color.Black, 8.dp.toPx(), it, style = androidx.compose.ui.graphics.drawscope.Stroke(2f)) }
        }
        Text("Brightness", fontSize = sz(12), color = LocalT.current.dim)
        Slider(value, { value = it }, Modifier.width(220.dp), onValueChangeFinished = { sel?.let { /* re-pick at same point */ } })
    }
}

// ---------------- setup / permissions ----------------

@Composable
fun SetupScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val t = LocalT.current
    @Suppress("UNUSED_VARIABLE") val tick = Nav.resumeTick // re-read statuses on resume
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { Nav.resumeTick++ }
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { Nav.resumeTick++ }
    val rm = ctx.getSystemService(RoleManager::class.java)
    val isHome = rm.isRoleHeld(RoleManager.ROLE_HOME)
    val access = FocusService.isEnabled(ctx)
    val notif = NotifService.isEnabled(ctx)
    val usage = Usage.hasAccess(ctx)
    val post = ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val secure = ContextCompat.checkSelfPermission(ctx, "android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED
    val adb = "adb shell pm grant ${ctx.packageName} android.permission.WRITE_SECURE_SETTINGS"

    Screen("Permissions & setup", { Store.setupDone = true; onBack() }) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Everything is free and stays on your phone. Grant what you want to use.", Modifier.padding(20.dp), fontSize = sz(14), color = t.dim)
            PermRow("Default home app", "Makes this your launcher", isHome) {
                roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_HOME))
            }
            val bound = FocusService.running.value
            PermRow(
                "Accessibility service",
                if (access && !bound) "Turned on but not running. Turn it off and on again, and allow background work below"
                else "Time reminder, progress bar, blocking, short videos, monochrome, double-tap to lock",
                access && bound,
            ) {
                ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PermRow("Notification access", "Notification filter", notif) {
                ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PermRow("Usage access", "Screen time statistics", usage) { Usage.openSettings(ctx) }
            val pm = ctx.getSystemService(android.os.PowerManager::class.java)
            PermRow("Run in background", "Without it some phones (Xiaomi, realme, OPPO, Samsung) stop the focus service", pm.isIgnoringBatteryOptimizations(ctx.packageName)) {
                try {
                    ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: Exception) {
                    ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            PermRow("Notifications", "Reminders 10 minutes before a schedule", post) { notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS) }
            PermRow("Monochrome (via adb, once)", if (secure) "Granted" else "Tap to copy: $adb", secure) {
                ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("adb", adb))
                Toast.makeText(ctx, "Command copied", Toast.LENGTH_SHORT).show()
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "If Android says “Restricted setting” when you turn on the accessibility service or notification access: " +
                    "open App info → ⋮ (top right) → “Allow restricted settings”, then try again.\n\n" +
                    "realme / OPPO / OnePlus (ColorOS): App info → Battery usage → allow background activity and auto launch. " +
                    "Also lock Minimal in recent apps if your phone offers it.",
                Modifier.padding(horizontal = 20.dp), fontSize = sz(13), color = t.dim,
            )
            Box(Modifier.fillMaxWidth().padding(20.dp)) {
                OutlineBtn("Open App info") {
                    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            Box(Modifier.fillMaxWidth().padding(20.dp)) {
                OutlineBtn("Done", Modifier.fillMaxWidth(), filled = true) { Store.setupDone = true; onBack() }
            }
        }
    }
}

@Composable
private fun PermRow(title: String, sub: String, ok: Boolean, onClick: () -> Unit) {
    val t = LocalT.current
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = sz(17))
            Text(sub, fontSize = sz(12), color = t.dim)
        }
        Text(if (ok) "✓" else "Grant", fontSize = sz(if (ok) 20 else 14), fontWeight = FontWeight.Medium, color = if (ok) t.fg else t.dim)
    }
}

fun Context.toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
