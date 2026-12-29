package dev.minimal.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.minimal.launcher.Nav
import dev.minimal.launcher.data.Apps
import dev.minimal.launcher.data.Usage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ScreenTimeScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val t = LocalT.current
    @Suppress("UNUSED_VARIABLE") val tick = Nav.resumeTick
    val access = Usage.hasAccess(ctx)
    var days by remember { mutableStateOf<List<Pair<Long, Long>>>(emptyList()) }
    var range by remember { mutableIntStateOf(0) }
    var top by remember { mutableStateOf<List<Pair<String, Long>>>(emptyList()) }
    var selDay by remember { mutableIntStateOf(6) }

    LaunchedEffect(access, Nav.resumeTick) {
        if (access) days = withContext(Dispatchers.IO) { Usage.perDay(ctx, 7) }
    }
    LaunchedEffect(access, range) {
        if (!access) return@LaunchedEffect
        top = withContext(Dispatchers.IO) {
            when (range) {
                0 -> Usage.perApp(ctx, Usage.startOfDay(0))
                1 -> Usage.perApp(ctx, Usage.startOfDay(6))
                else -> Usage.perAppAggregate(ctx, Usage.startOfDay(29))
            }.toList().sortedByDescending { it.second }.filter { it.second >= 60_000 }
        }
    }

    Screen("Screen time", onBack) {
        if (!access) {
            Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("To show your screen time, allow usage access for Minimal.", textAlign = TextAlign.Center, fontSize = sz(16))
                Spacer(Modifier.height(16.dp))
                OutlineBtn("Allow usage access") { Usage.openSettings(ctx) }
            }
            return@Screen
        }
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Text("Usage trends", Modifier.padding(20.dp, 16.dp, 20.dp, 4.dp), fontSize = sz(22))
                val sel = days.getOrNull(selDay)
                if (sel != null) Text(
                    SimpleDateFormat("EEEE, d MMM", Locale.getDefault()).format(Date(sel.first)) + " · " + Usage.fmt(sel.second),
                    Modifier.padding(horizontal = 20.dp), fontSize = sz(14), color = t.dim,
                )
                val avg = if (days.isEmpty()) 0L else days.sumOf { it.second } / days.size
                Text("Daily average: ${Usage.fmt(avg)}", Modifier.padding(horizontal = 20.dp), fontSize = sz(14), color = t.dim)
                Spacer(Modifier.height(12.dp))
                val maxV = (days.maxOfOrNull { it.second } ?: 1L).coerceAtLeast(60_000L)
                Row(Modifier.fillMaxWidth().height(180.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.Bottom) {
                    days.forEachIndexed { i, (_, v) ->
                        Column(Modifier.weight(1f).clickable { selDay = i }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(Usage.fmt(v), fontSize = sz(9), color = t.dim)
                            Canvas(Modifier.fillMaxWidth().height(140.dp).padding(horizontal = 6.dp)) {
                                val h = size.height * (v.toFloat() / maxV)
                                drawRoundRect(
                                    if (i == selDay) t.fg else t.fg.copy(alpha = 0.45f),
                                    Offset(0f, size.height - h), Size(size.width, h), CornerRadius(6f, 6f),
                                )
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    days.forEach { (d, _) ->
                        Text(SimpleDateFormat("EEE", Locale.getDefault()).format(Date(d)), Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = sz(11), color = t.dim)
                    }
                }
                HorizontalDivider(Modifier.padding(top = 16.dp), color = t.faint)
                Text("Most used apps", Modifier.padding(20.dp, 16.dp, 20.dp, 4.dp), fontSize = sz(22))
                Row(Modifier.padding(horizontal = 12.dp)) {
                    listOf("Today", "7d", "30d").forEachIndexed { i, s ->
                        Column(Modifier.clickable { range = i }.padding(horizontal = 10.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(s, fontSize = sz(15), fontWeight = if (range == i) FontWeight.Bold else FontWeight.Normal)
                            Box(Modifier.width(36.dp).height(2.dp).background(if (range == i) t.fg else t.bg))
                        }
                    }
                }
                Text("Total: " + Usage.fmt(top.sumOf { it.second }), Modifier.padding(horizontal = 20.dp, vertical = 6.dp), fontSize = sz(14), color = t.dim)
            }
            val maxApp = top.firstOrNull()?.second ?: 1L
            items(top, key = { it.first }) { (pkg, ms) ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Row {
                        Text(Apps.labelOf(pkg), Modifier.weight(1f), fontSize = sz(16))
                        Text(Usage.fmt(ms), fontSize = sz(14), color = t.dim)
                    }
                    Spacer(Modifier.height(4.dp))
                    Box(Modifier.fillMaxWidth(ms.toFloat() / maxApp).height(3.dp).background(t.fg.copy(alpha = 0.6f)))
                }
            }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }
}
