package dev.minimal.launcher

import android.app.WallpaperManager
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.platform.LocalFocusManager
import androidx.core.view.WindowInsetsCompat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import dev.minimal.launcher.data.AppInfo
import dev.minimal.launcher.data.Apps
import dev.minimal.launcher.data.Store
import dev.minimal.launcher.ui.AppListScreen
import dev.minimal.launcher.ui.AppMenu
import dev.minimal.launcher.ui.AppTheme
import dev.minimal.launcher.ui.HomeScreen
import dev.minimal.launcher.ui.LocalT
import dev.minimal.launcher.ui.RouteScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object Nav {
    val stack = mutableStateListOf<String>()
    var homeTick by mutableIntStateOf(0)
    var resumeTick by mutableIntStateOf(0)
    var drawerOpen by mutableStateOf(false)
    fun go(r: String) { stack.add(r) }
    fun back() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        Apps.load(this)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(0, 0),
            navigationBarStyle = SystemBarStyle.auto(0, 0),
        )
        if (!Store.setupDone && Nav.stack.isEmpty()) Nav.go("setup")
        setContent { AppTheme { Root() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) {
            Nav.stack.clear()
            Nav.drawerOpen = false
            Nav.homeTick++
            hideKeyboard()
        }
    }

    override fun onStop() {
        super.onStop()
        // Leaving the launcher (app opened, screen off): come back to a clean home screen.
        Nav.drawerOpen = false
        hideKeyboard()
    }

    private fun hideKeyboard() {
        currentFocus?.clearFocus()
        WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.ime())
    }

    override fun onResume() {
        super.onResume()
        Nav.resumeTick++
    }
}

@Composable
fun Root() {
    val t = LocalT.current
    val view = LocalView.current
    val ctx = LocalContext.current
    SideEffect {
        val w = (view.context as ComponentActivity).window
        WindowCompat.getInsetsController(w, view).apply {
            isAppearanceLightStatusBars = t.isLight
            isAppearanceLightNavigationBars = t.isLight
        }
    }
    LaunchedEffect(t.bg, Store.lockWallpaper) {
        if (Store.lockWallpaper) withContext(Dispatchers.IO) {
            try {
                val bmp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(t.bg.toArgb()) }
                WallpaperManager.getInstance(ctx).setBitmap(bmp, null, true, WallpaperManager.FLAG_LOCK)
            } catch (_: Exception) {}
        }
    }

    var menuFor by remember { mutableStateOf<AppInfo?>(null) }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(Nav.homeTick) { if (Nav.homeTick > 0) menuFor = null }
    LaunchedEffect(Nav.drawerOpen, Nav.stack.size, menuFor) {
        if (!Nav.drawerOpen || Nav.stack.isNotEmpty() || menuFor != null) focusManager.clearFocus(force = true)
    }

    // Registered first = lowest priority: back on the bare home screen does nothing.
    BackHandler(enabled = true) {}
    Box(Modifier.fillMaxSize().background(t.bg)) {
        dev.minimal.launcher.ui.HomeBackground()
        HomeScreen(openDrawer = { Nav.drawerOpen = true }, onMenu = { menuFor = it })
        AnimatedVisibility(
            Nav.drawerOpen,
            enter = slideInVertically(tween(220)) { it / 3 } + fadeIn(tween(220)),
            exit = slideOutVertically(tween(180)) { it / 3 } + fadeOut(tween(180)),
        ) {
            Box(Modifier.fillMaxSize().background(t.bg)) {
                AppListScreen(
                    visible = Nav.drawerOpen,
                    onClose = { Nav.drawerOpen = false },
                    onMenu = { menuFor = it },
                    openSettings = { Nav.go("settings") },
                    openStats = { Nav.go("screentime") },
                )
            }
        }
        BackHandler(enabled = Nav.drawerOpen && Nav.stack.isEmpty()) { Nav.drawerOpen = false }
        Nav.stack.lastOrNull()?.let { RouteScreen(it) }
    }

    menuFor?.let { a -> AppMenu(a, { menuFor = null }) { Nav.go(it) } }
}
