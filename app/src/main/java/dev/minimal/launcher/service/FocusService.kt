package dev.minimal.launcher.service

import android.accessibilityservice.AccessibilityService
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.core.app.NotificationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.minimal.launcher.R
import dev.minimal.launcher.data.Apps
import dev.minimal.launcher.data.Challenge
import dev.minimal.launcher.data.Store
import dev.minimal.launcher.ui.AppTheme
import java.util.Calendar

class FocusService : AccessibilityService() {
    companion object {
        var instance: FocusService? = null
            private set
        val running = mutableStateOf(false)
        /*
         * Sessions are a budget of minutes, not an end time on the clock: the time left is saved
         * (Store.sessionLeft, "yyyyMMdd:leftMs:lenMs") and only counts down while the app is in front
         * and the screen is on. Leaving and coming back resumes where it stopped; a new day starts fresh.
         */
        private var activePkg: String? = null
        private var activeSince = 0L

        private fun day() = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())

        private fun stored(pkg: String): Pair<Long, Long>? = Store.sessionLeft[pkg]?.split(':')?.let {
            if (it.size == 3 && it[0] == day()) (it[1].toLongOrNull() ?: 0L) to (it[2].toLongOrNull() ?: 1L) else null
        }

        /** Raw time left (can be <= 0), or null when there's no session today. */
        private fun rawLeft(pkg: String, now: Long = System.currentTimeMillis()): Long? =
            stored(pkg)?.first?.let { it - if (activePkg == pkg) now - activeSince else 0L }

        private fun lenOf(pkg: String) = stored(pkg)?.second ?: 1L

        private fun save(pkg: String, left: Long, len: Long) {
            Store.sessionLeft = Store.sessionLeft.filterValues { it.startsWith(day()) } + (pkg to "${day()}:$left:$len")
        }

        private fun clear(pkg: String) {
            Store.sessionLeft = Store.sessionLeft - pkg
            if (activePkg == pkg) activePkg = null
        }

        /** Stop the countdown and write down what's left. */
        private fun pause() {
            val p = activePkg ?: return
            val left = rawLeft(p) ?: 0L
            activePkg = null
            save(p, left.coerceAtLeast(0L), lenOf(p))
        }

        private fun resume(pkg: String) {
            if (activePkg == pkg) return
            pause()
            activePkg = pkg; activeSince = System.currentTimeMillis()
        }

        /** Time left in this app's session today, or null if none. */
        fun remainingMs(pkg: String): Long? = rawLeft(pkg)?.takeIf { it > 0 }

        fun isEnabled(ctx: Context): Boolean {
            val s = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            val me = ComponentName(ctx, FocusService::class.java)
            return s.split(':').any { ComponentName.unflattenFromString(it) == me }
        }

        val SHORTS_IDS = mapOf(
            "com.google.android.youtube" to listOf("reel_recycler", "reel_player_page_container", "reel_watch_player"),
            "com.instagram.android" to listOf("clips_viewer_view_pager", "clips_viewer_container", "clips_swipe_refresh_container"),
            "com.facebook.katana" to listOf("reels_viewer_container", "video_reels_viewer"),
            "com.snapchat.android" to listOf("spotlight_container", "spotlight_view_pager"),
        )
    }

    private val handler = Handler(Looper.getMainLooper())
    private val wm by lazy { getSystemService(WindowManager::class.java) }

    var fgPkg = ""
        private set
    private val activityCache = HashMap<String, Boolean>()
    private var monoApplied: Boolean? = null
    private var lastShortsCheck = 0L
    private var lastShortsBack = 0L
    private var lastMinute = -1L
    private val notified = HashSet<String>()

    // overlays
    private var panel: ComposeView? = null
    private var panelOwner: OverlayOwner? = null
    private var panelKind = ""
    private var panelPkg = ""
    private var bar: BarView? = null

    override fun onServiceConnected() {
        instance = this
        running.value = true
        Store.init(this)
        if (Apps.all.value.isEmpty()) Apps.load(this)
        handler.post(ticker)
        registerReceiver(screen, android.content.IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_USER_PRESENT)
        })
        // An app may already be open when the service (re)starts.
        handler.postDelayed({ rootInActiveWindow?.packageName?.toString()?.let { if (it != "com.android.systemui") onForeground(it) } }, 500)
    }

    private val screen = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_SCREEN_OFF) pause()
            else if (fgPkg.isNotEmpty() && remainingMs(fgPkg) != null && Store.reminderOn && fgPkg in Store.reminderApps) resume(fgPkg)
        }
    }

    override fun onDestroy() {
        try { unregisterReceiver(screen) } catch (_: Exception) {}
        pause()
        instance = null
        running.value = false
        handler.removeCallbacksAndMessages(null)
        hidePanel(); hideBar(); setMono(false)
        super.onDestroy()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null; running.value = false
        return super.onUnbind(intent)
    }

    override fun onInterrupt() {}

    fun lock(): Boolean = performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        val pkg = e.packageName?.toString() ?: return
        when (e.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val cls = e.className?.toString() ?: ""
                if (isActivity(pkg, cls) || isAppWindow(pkg)) onForeground(pkg)
                checkShorts(pkg, force = true)
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> checkShorts(pkg, force = false)
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> onScroll(pkg)
        }
    }

    /** Fallback for ROMs whose events name a view class, not the activity: is pkg's app window in front? */
    private fun isAppWindow(pkg: String): Boolean {
        if (pkg == "com.android.systemui") return false
        return try {
            val root = rootInActiveWindow ?: return false
            root.packageName?.toString() == pkg && root.window?.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION
        } catch (e: Exception) { false }
    }

    private fun isActivity(pkg: String, cls: String): Boolean {
        if (cls.isEmpty()) return false
        val k = "$pkg/$cls"
        return activityCache.getOrPut(k) {
            try { packageManager.getActivityInfo(ComponentName(pkg, cls), 0); true } catch (e: Exception) { false }
        }
    }

    private fun onForeground(pkg: String) {
        if (pkg == fgPkg) return
        pause()
        fgPkg = pkg
        applyMono()
        if (panelKind in setOf("picker", "delay", "timeup", "challenge", "nudge") && panelPkg != pkg) hidePanel()
        scrollStart = 0L
        if (pkg == packageName) { hideBar(); return }
        check(pkg)
    }

    private fun check(pkg: String) {
        val now = System.currentTimeMillis()
        if (pkg != packageName && Store.isBlockedNow(pkg, now)) { blockedNow(pkg); return }
        if (Store.reminderOn && pkg in Store.reminderApps) {
            val left = rawLeft(pkg, now)
            if (left != null && left > 0) { resume(pkg); showBar(pkg) }
            else if (left != null) timeUp(pkg) // ran out right at the moment you left
            else if (panelPkg != pkg || panel == null) {
                hideBar()
                if (Challenge.questionsFor(pkg) > 0) showPanel("challenge", pkg)
                else if (Store.launchDelay) showPanel("delay", pkg) else begin(pkg)
            }
        } else hideBar()
    }

    // ---------- scroll nudge ----------
    // A streak of scroll events with pauses under 15 s, in an app with a time limit, means feed scrolling.
    private var scrollStart = 0L
    private var lastScroll = 0L
    private var nudgeAgainAt = 0L

    private fun onScroll(pkg: String) {
        if (!Store.nudgeOn || pkg != fgPkg || pkg == packageName || pkg !in Store.reminderApps) return
        val now = System.currentTimeMillis()
        if (scrollStart == 0L || now - lastScroll > 15_000) scrollStart = now
        lastScroll = now
        if (panel == null && now >= nudgeAgainAt && now - scrollStart >= Store.nudgeSec * 1000L) {
            scrollStart = 0L
            nudgeAgainAt = now + 5 * 60_000L // "keep scrolling" means at most one nudge per 5 minutes
            showPanel("nudge", pkg)
        }
    }

    fun openInstead(app: dev.minimal.launcher.data.AppInfo) {
        hidePanel()
        Apps.launch(this, app)
    }

    private fun blockedNow(pkg: String) {
        hideBar()
        performGlobalAction(GLOBAL_ACTION_HOME)
        showPanel("blocked", pkg)
    }

    // ---------- called from overlay UI ----------
    fun startSession(pkg: String, minutes: Int) {
        val len = minutes * 60_000L
        if (activePkg == pkg) activePkg = null
        save(pkg, len, len)
        hidePanel()
        if (fgPkg == pkg) { resume(pkg); showBar(pkg) }
    }

    /** Start the default limit right away, or ask how long when it's set to "ask". */
    private fun begin(pkg: String) = if (Store.autoLimitMin > 0) startSession(pkg, Store.autoLimitMin) else showPanel("picker", pkg)

    fun closeApp() {
        hidePanel(); hideBar()
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    fun toPicker(pkg: String) = begin(pkg)
    fun afterChallenge(pkg: String) = if (Store.launchDelay) showPanel("delay", pkg) else begin(pkg)
    /** "I need more time": a challenge if they're on, else the mindful countdown. */
    fun moreTime(pkg: String) = if (Challenge.questionsFor(pkg) > 0) showPanel("challenge", pkg) else showPanel("delay", pkg)
    fun toDelay(pkg: String) = showPanel("delay", pkg)
    fun dismissPanel() = hidePanel()

    // ---------- ticker ----------
    private val ticker = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            val p = activePkg
            val left = p?.let { rawLeft(it, now) }
            if (p != null && left != null) {
                if (left <= 0) timeUp(p) else bar?.let { b ->
                    b.progress = (left.toFloat() / lenOf(p)).coerceIn(0f, 1f); b.leftMs = left; b.invalidate()
                }
            }
            val minute = now / 60_000
            if (minute != lastMinute) {
                lastMinute = minute
                if (fgPkg.isNotEmpty() && fgPkg != packageName && Store.isBlockedNow(fgPkg, now) && panelKind != "blocked") blockedNow(fgPkg)
                scheduleNotifications(now)
            }
            handler.postDelayed(this, if (p != null || bar != null) 1000 else 5000)
        }
    }

    private val lastLen = HashMap<String, Long>()

    private fun timeUp(pkg: String) {
        lastLen[pkg] = lenOf(pkg)
        clear(pkg)
        hideBar()
        Challenge.addOverrun(pkg)
        when (Store.whenOver) {
            1 -> {
                Store.blockUntil = Store.blockUntil + (pkg to System.currentTimeMillis() + Store.exitBlockMin * 60_000L)
                blockedNow(pkg)
            }
            else -> showPanel("timeup", pkg)
        }
    }

    fun remindLater(pkg: String) = startSession(pkg, 5)

    private fun scheduleNotifications(now: Long) {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        val m = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        Store.schedules.filter { it.enabled && it.notify }.forEach { s ->
            val target = (s.start - 10 + 1440) % 1440
            if (m != target) return@forEach
            // Day of the start: tomorrow if the start crosses midnight from here.
            val startDay = if (s.start < 10) (c.get(Calendar.DAY_OF_WEEK)) % 7 else c.get(Calendar.DAY_OF_WEEK) - 1
            if (!s.dayOn(startDay)) return@forEach
            val key = "${s.id}-${now / 3_600_000}"
            if (!notified.add(key)) return@forEach
            notify(s.id.toInt(), "${s.name} starts in 10 minutes", "${s.apps.size} apps will be blocked")
        }
    }

    private fun notify(id: Int, title: String, text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("schedules", "Blocking schedules", NotificationManager.IMPORTANCE_DEFAULT))
        try {
            nm.notify(id, NotificationCompat.Builder(this, "schedules").setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title).setContentText(text).setAutoCancel(true).build())
        } catch (_: SecurityException) {}
    }

    // ---------- monochrome ----------
    private fun applyMono() = setMono(Store.monoOn && fgPkg in Store.monoApps)

    fun refreshMono() { monoApplied = null; applyMono() }

    private fun setMono(on: Boolean) {
        if (monoApplied == on) return
        try {
            val cr = contentResolver
            if (on) Settings.Secure.putInt(cr, "accessibility_display_daltonizer", 0)
            Settings.Secure.putInt(cr, "accessibility_display_daltonizer_enabled", if (on) 1 else 0)
            monoApplied = on
        } catch (e: SecurityException) {
            monoApplied = on
        }
    }

    // ---------- shorts ----------
    private fun checkShorts(pkg: String, force: Boolean) {
        if (!Store.shortsBlock) return
        val ids = SHORTS_IDS[pkg] ?: return
        val now = System.currentTimeMillis()
        if (!force && now - lastShortsCheck < 400) return
        if (now - lastShortsBack < 1200) return
        lastShortsCheck = now
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != pkg) return
        val hit = ids.any { id -> root.findAccessibilityNodeInfosByViewId("$pkg:id/$id").any { it.isVisibleToUser } }
        if (hit) {
            lastShortsBack = now
            performGlobalAction(GLOBAL_ACTION_BACK)
            Toast.makeText(this, "Short videos are blocked", Toast.LENGTH_SHORT).show()
        }
    }

    // ---------- overlay windows ----------
    private fun showPanel(kind: String, pkg: String) {
        hidePanel()
        panelKind = kind; panelPkg = pkg
        val owner = OverlayOwner().also { it.start() }
        val v = ComposeView(this).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent { AppTheme { OverlayPanel(kind, pkg, lastLen[pkg]) } }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )
        try { wm.addView(v, lp); panel = v; panelOwner = owner } catch (e: Exception) { owner.stop() }
    }

    private fun hidePanel() {
        panel?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        panelOwner?.stop()
        panel = null; panelOwner = null; panelKind = ""; panelPkg = ""
    }

    private fun showBar(pkg: String) {
        if (!Store.floatingBar) { hideBar(); return }
        if (bar == null) {
            val b = BarView(this)
            val h = (22 * resources.displayMetrics.density).toInt()
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, h,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP
                // Sit right under the status bar on every ROM.
                val id = resources.getIdentifier("status_bar_height", "dimen", "android")
                y = if (id > 0) resources.getDimensionPixelSize(id) else 0
                flags = flags or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                if (android.os.Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
            }
            try { wm.addView(b, lp); bar = b } catch (_: Exception) {}
        }
        val left = rawLeft(pkg) ?: return
        bar?.progress = (left.toFloat() / lenOf(pkg)).coerceIn(0f, 1f)
        bar?.leftMs = left
        bar?.invalidate()
    }

    private fun hideBar() {
        bar?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        bar = null
    }

    private class BarView(ctx: Context) : View(ctx) {
        var progress = 1f
        var leftMs = 0L
        private val d = ctx.resources.displayMetrics.density
        private val barH = 3 * d
        private val track = Paint().apply { color = 0x55FFFFFF }
        private val fill = Paint().apply { color = 0xFFFFFFFF.toInt() }
        private val edge = Paint().apply { color = 0xFF000000.toInt() }
        private val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCC000000.toInt() }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 11 * d }
        override fun onDraw(c: Canvas) {
            c.drawRect(0f, 0f, width.toFloat(), barH, track)
            c.drawRect(0f, 0f, width * progress, barH, fill)
            c.drawRect(width * progress, 0f, width * progress + 2, barH, edge)
            val m = (leftMs + 59_999) / 60_000
            val label = if (leftMs < 60_000) "<1 min left" else "$m min left"
            val tw = text.measureText(label)
            val r = width - 8 * d
            c.drawRoundRect(r - tw - 12 * d, barH + 2 * d, r, height.toFloat() - 1 * d, 8 * d, 8 * d, pill)
            c.drawText(label, r - tw - 6 * d, height - 6 * d, text)
        }
    }
}

/** Minimal lifecycle for Compose views living in a service window. */
class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val ssrc = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = ssrc.savedStateRegistry
    fun start() {
        ssrc.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }
    fun stop() { registry.currentState = Lifecycle.State.DESTROYED }
}
