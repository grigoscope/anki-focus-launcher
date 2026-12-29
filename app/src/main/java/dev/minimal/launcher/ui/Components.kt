package dev.minimal.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.minimal.launcher.data.AppInfo

@Composable
fun Screen(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val t = LocalT.current
    BackHandler(onBack = onBack)
    Column(
        Modifier.fillMaxSize().background(t.bg).statusBarsPadding().navigationBarsPadding().imePadding()
            .clickable(remember { MutableInteractionSource() }, null) {},
    ) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = t.fg) }
            Text(title, Modifier.weight(1f), fontSize = sz(18), textAlign = TextAlign.Center)
            Row(Modifier.width(48.dp), horizontalArrangement = Arrangement.End, content = actions)
        }
        HorizontalDivider(color = t.faint)
        content()
    }
}

@Composable
fun NavRow(text: String, sub: String? = null, indent: Int = 0, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = (20 + indent).dp, end = 20.dp, top = 12.dp, bottom = 12.dp)) {
        Text(text, fontSize = sz(17))
        if (sub != null) Text(sub, fontSize = sz(12), color = LocalT.current.dim)
    }
}

@Composable
fun ExpandRow(text: String, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable(text) { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), fontSize = sz(17))
        Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null, tint = LocalT.current.dim)
    }
    if (open) Column(content = content)
}

@Composable
fun SwitchRow(title: String, checked: Boolean, sub: String? = null, enabled: Boolean = true, indent: Int = 0, onChange: (Boolean) -> Unit) {
    val t = LocalT.current
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) }
            .padding(start = (20 + indent).dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = sz(17), color = if (enabled) t.fg else t.dim)
            if (sub != null) Text(sub, fontSize = sz(12), color = t.dim)
        }
        LSwitch(checked, enabled, onChange)
    }
}

@Composable
fun LSwitch(checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val t = LocalT.current
    Switch(
        checked, onChange, enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = t.bg, checkedTrackColor = t.fg, checkedBorderColor = t.fg,
            uncheckedThumbColor = t.dim, uncheckedTrackColor = t.bg, uncheckedBorderColor = t.dim,
        ),
    )
}

@Composable
fun RadioRow(text: String, selected: Boolean, indent: Int = 0, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = (8 + indent).dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick)
        Text(text, fontSize = sz(16))
    }
}

@Composable
fun OutlineBtn(text: String, modifier: Modifier = Modifier, filled: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val t = LocalT.current
    Box(
        modifier.border(1.dp, if (enabled) t.fg else t.faint, RoundedCornerShape(50))
            .background(if (filled) t.fg else t.bg.copy(alpha = 0f), RoundedCornerShape(50))
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, fontSize = sz(14), color = if (filled) t.bg else if (enabled) t.fg else t.dim) }
}

/** Rounded bordered panel on a dimmed background, like the original's popups. */
@Composable
fun PanelDialog(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val t = LocalT.current
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(horizontal = 20.dp).fillMaxWidth()
                .background(t.bg, RoundedCornerShape(14.dp)).border(1.dp, t.fg, RoundedCornerShape(14.dp))
                .padding(vertical = 6.dp),
            content = content,
        )
    }
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String = "", modifier: Modifier = Modifier, onDone: (() -> Unit)? = null) {
    val t = LocalT.current
    Row(modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, color = t.dim, fontSize = sz(16))
            BasicTextField(
                value, onChange, singleLine = true, cursorBrush = SolidColor(t.fg),
                textStyle = TextStyle(color = t.fg, fontSize = sz(16)),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onDone?.invoke() }, onGo = { onDone?.invoke() }),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Go),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Icon(Icons.Default.Search, null, tint = t.dim, modifier = Modifier.size(20.dp))
    }
}

/** Searchable list of apps with a switch each. */
@Composable
fun AppToggleList(apps: List<AppInfo>, isOn: (AppInfo) -> Boolean, title: String? = null, extra: ((AppInfo) -> String?)? = null, onToggle: (AppInfo, Boolean) -> Unit) {
    var q by remember { mutableStateOf("") }
    val t = LocalT.current
    val shown = apps.filter { q.isBlank() || it.label.contains(q, true) }
        .sortedWith(compareByDescending<AppInfo> { isOn(it) }.thenBy { it.label.lowercase() })
    if (title != null) Text(title, Modifier.padding(start = 20.dp, top = 12.dp), fontSize = sz(17))
    SearchField(q, { q = it }, "Search apps")
    HorizontalDivider(color = t.faint)
    LazyColumn(Modifier.fillMaxWidth()) {
        items(shown, key = { it.key }) { a -> SwitchRow(a.label, isOn(a), sub = extra?.invoke(a)) { onToggle(a, it) } }
        item { Spacer(Modifier.height(40.dp)) }
    }
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(horizontal = 20.dp, vertical = 8.dp), fontSize = sz(13), color = LocalT.current.dim)
}
