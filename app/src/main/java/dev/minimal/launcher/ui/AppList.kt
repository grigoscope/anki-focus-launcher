package dev.minimal.launcher.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.minimal.launcher.data.AppInfo
import dev.minimal.launcher.data.Apps
import dev.minimal.launcher.data.Store
import dev.minimal.launcher.service.FocusService
import kotlinx.coroutines.launch

private sealed interface Entry {
    val label: String
    data class App(val app: AppInfo) : Entry { override val label get() = app.label }
    data class Folder(val name: String) : Entry { override val label get() = name }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppListScreen(visible: Boolean, onClose: () -> Unit, onMenu: (AppInfo) -> Unit, openSettings: () -> Unit, openStats: () -> Unit) {
    val ctx = LocalContext.current
    val t = LocalT.current
    var q by remember { mutableStateOf("") }
    var openFolder by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val kb = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(visible) {
        if (visible && Store.autoKeyboard) {
            try { focus.requestFocus(); kb?.show() } catch (_: Exception) {}
        }
        if (!visible) { q = ""; kb?.hide(); listState.scrollToItem(0) }
    }
    // Pulling down while the list is already at the top closes the drawer.
    val pullDown = remember {
        object : NestedScrollConnection {
            var pulled = 0f
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0) {
                    pulled += available.y
                    if (pulled > 180f) { pulled = 0f; kb?.hide(); onClose() }
                } else if (consumed.y != 0f) pulled = 0f
                return Offset.Zero
            }
            override suspend fun onPreFling(available: Velocity): Velocity { pulled = 0f; return Velocity.Zero }
        }
    }

    val all = Apps.all.value
    val entries: List<Entry> = if (q.isNotBlank()) {
        all.filter { it.label.contains(q.trim(), true) }
            .sortedBy { if (it.label.startsWith(q.trim(), true)) 0 else 1 }
            .map { Entry.App(it) }
    } else {
        val visibleApps = all.filter { it.key !in Store.hidden }
        val folderNames = visibleApps.mapNotNull { Store.folders[it.key] }.distinct()
        (visibleApps.filter { Store.folders[it.key] == null }.map { Entry.App(it) } + folderNames.map { Entry.Folder(it) })
            .sortedBy { it.label.lowercase() }
    }

    fun open(e: Entry) {
        when (e) {
            is Entry.App -> { Apps.launch(ctx, e.app); kb?.hide() }
            is Entry.Folder -> openFolder = e.name
        }
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()
            .pointerInput(Unit) {
                var dy = 0f
                detectVerticalDragGestures(onDragStart = { dy = 0f }, onDragEnd = { if (dy > 150) { kb?.hide(); onClose() } }) { _, d -> dy += d }
            },
    ) {
        Row(Modifier.padding(start = 24.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).padding(vertical = 10.dp)) {
                BasicTextField(
                    q, { q = it }, singleLine = true, cursorBrush = SolidColor(t.fg),
                    textStyle = TextStyle(color = t.fg, fontSize = sz(18)),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { entries.firstOrNull()?.let { open(it) } }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            Icon(Icons.Default.Search, null, tint = t.dim)
        }
        HorizontalDivider(Modifier.padding(start = 24.dp, end = 24.dp), color = t.dim)
        Box(Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize().padding(end = 28.dp).nestedScroll(pullDown), state = listState) {
                item { Spacer(Modifier.height(8.dp)) }
                items(entries, key = { if (it is Entry.App) it.app.key else "folder:" + it.label }) { e ->
                    val left = (e as? Entry.App)?.let { FocusService.remainingMs(it.app.pkg) }
                    Text(
                        if (e is Entry.Folder) e.label + "  ›"
                        else if (left != null) e.label + "  · ${(left + 59_999) / 60_000} min left"
                        else e.label,
                        fontSize = sz(18),
                        color = if (e is Entry.App && e.app.key in Store.hidden) t.dim else t.fg,
                        modifier = Modifier.fillMaxWidth()
                            .combinedClickable(onLongClick = { if (e is Entry.App) onMenu(e.app) }) { open(e) }
                            .padding(horizontal = 24.dp, vertical = 11.dp),
                    )
                }
                item { Spacer(Modifier.height(80.dp)) }
            }
            if (q.isBlank()) {
                val letters = entries.map { it.label.firstOrNull()?.uppercaseChar()?.let { c -> if (c.isLetter()) c else '#' } ?: '#' }
                val distinct = letters.distinct()
                FastScroller(distinct, Modifier.align(Alignment.CenterEnd)) { ch ->
                    val idx = letters.indexOf(ch)
                    if (idx >= 0) scope.launch { listState.scrollToItem(idx + 1) }
                }
            }
            Row(Modifier.align(Alignment.BottomEnd).padding(12.dp).background(t.bg, RoundedCornerShape(50))) {
                IconButton(onClick = openStats) { Icon(Icons.Default.BarChart, "Screen time", tint = t.fg) }
                IconButton(onClick = openSettings) { Icon(Icons.Outlined.Settings, "Settings", tint = t.fg) }
            }
        }
    }

    openFolder?.let { name ->
        val apps = Apps.all.value.filter { Store.folders[it.key] == name && it.key !in Store.hidden }
        PanelDialog({ openFolder = null }) {
            Text(name, Modifier.padding(horizontal = 20.dp, vertical = 12.dp), fontSize = sz(14), color = t.dim)
            HorizontalDivider(color = t.faint)
            apps.forEach { a ->
                Text(
                    a.label, fontSize = sz(18),
                    modifier = Modifier.fillMaxWidth()
                        .combinedClickable(onLongClick = { openFolder = null; onMenu(a) }) { openFolder = null; Apps.launch(ctx, a) }
                        .padding(horizontal = 20.dp, vertical = 11.dp),
                )
            }
        }
    }
}

@Composable
private fun FastScroller(letters: List<Char>, modifier: Modifier, onPick: (Char) -> Unit) {
    val t = LocalT.current
    var h by remember { mutableStateOf(1) }
    Column(
        modifier.fillMaxHeight(0.7f).width(28.dp).onSizeChanged { h = it.height }
            .pointerInput(letters) {
                fun pick(y: Float) {
                    if (letters.isEmpty()) return
                    val i = (y / h * letters.size).toInt().coerceIn(0, letters.size - 1)
                    onPick(letters[i])
                }
                detectVerticalDragGestures(onDragStart = { pick(it.y) }) { c, _ -> pick(c.position.y) }
            }
            .pointerInput(letters) {
                detectTapGestures { o ->
                    if (letters.isNotEmpty()) onPick(letters[(o.y / h * letters.size).toInt().coerceIn(0, letters.size - 1)])
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly,
    ) {
        letters.forEach { Text(it.toString(), fontSize = sz(10), color = t.dim) }
    }
}

// ---------------- long-press menu ----------------

@Composable
fun AppMenu(app: AppInfo, onDismiss: () -> Unit, go: (String) -> Unit) {
    val ctx = LocalContext.current
    val t = LocalT.current
    var mode by remember { mutableStateOf("menu") }
    PanelDialog(onDismiss) {
        when (mode) {
            "menu" -> {
                Text(app.label, Modifier.padding(horizontal = 20.dp, vertical = 12.dp), fontSize = sz(18))
                HorizontalDivider(color = t.fg)
                SwitchRow("In-app time reminder", app.pkg in Store.reminderApps,
                    sub = if (app.pkg in Store.reminderApps && !FocusService.running.value) "Not working: focus service is off" else null) {
                    Store.reminderApps = if (it) Store.reminderApps + app.pkg else Store.reminderApps - app.pkg
                }
                val fav = app.key in Store.favorites
                MenuItem(if (fav) "Remove from favorites" else "Add to favorites") {
                    Store.favorites = if (fav) Store.favorites - app.key else Store.favorites + app.key
                    onDismiss()
                }
                if (fav && Store.favorites.indexOf(app.key) > 0) MenuItem("Move up in favorites") {
                    val l = Store.favorites.toMutableList(); val i = l.indexOf(app.key)
                    l.removeAt(i); l.add(i - 1, app.key); Store.favorites = l; onDismiss()
                }
                MenuItem("Block") { onDismiss(); go("blocknow:" + app.pkg) }
                MenuItem("Rename") { mode = "rename" }
                val hid = app.key in Store.hidden
                MenuItem(if (hid) "Unhide" else "Hide") {
                    Store.hidden = if (hid) Store.hidden - app.key else Store.hidden + app.key
                    if (!hid) Store.favorites = Store.favorites - app.key
                    onDismiss()
                }
                MenuItem("Move to folder") { mode = "folder" }
                MenuItem("Uninstall") { onDismiss(); Apps.uninstall(ctx, app) }
                MenuItem("App info") { onDismiss(); Apps.appInfo(ctx, app) }
            }
            "rename" -> {
                var name by remember { mutableStateOf(app.label) }
                Text("Rename ${app.origLabel}", Modifier.padding(20.dp, 12.dp), fontSize = sz(16), color = t.dim)
                SearchField(name, { name = it }, app.origLabel, onDone = {})
                HorizontalDivider(color = t.faint)
                Row(Modifier.fillMaxWidth().padding(12.dp)) {
                    OutlineBtn("Reset") { Store.renamed = Store.renamed - app.key; Apps.load(ctx); onDismiss() }
                    Spacer(Modifier.weight(1f))
                    OutlineBtn("Save", filled = true) {
                        Store.renamed = if (name.isBlank() || name == app.origLabel) Store.renamed - app.key else Store.renamed + (app.key to name.trim())
                        Apps.load(ctx); onDismiss()
                    }
                }
            }
            "folder" -> {
                var name by remember { mutableStateOf("") }
                val existing = Store.folders.values.distinct().sorted()
                Text("Move ${app.label} to folder", Modifier.padding(20.dp, 12.dp), fontSize = sz(16), color = t.dim)
                existing.forEach { f ->
                    MenuItem((if (Store.folders[app.key] == f) "✓ " else "") + f) { Store.folders = Store.folders + (app.key to f); onDismiss() }
                }
                SearchField(name, { name = it }, "New folder name", onDone = {
                    if (name.isNotBlank()) { Store.folders = Store.folders + (app.key to name.trim()); onDismiss() }
                })
                Row(Modifier.fillMaxWidth().padding(12.dp)) {
                    if (Store.folders[app.key] != null) OutlineBtn("Remove from folder") { Store.folders = Store.folders - app.key; onDismiss() }
                    Spacer(Modifier.weight(1f))
                    OutlineBtn("Create", filled = true, enabled = name.isNotBlank()) {
                        Store.folders = Store.folders + (app.key to name.trim()); onDismiss()
                    }
                }
            }
        }
    }
}

@Composable
fun MenuItem(text: String, onClick: () -> Unit) {
    Text(
        text, fontSize = sz(17),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 11.dp),
    )
}
