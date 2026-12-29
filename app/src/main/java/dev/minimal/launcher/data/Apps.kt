package dev.minimal.launcher.data

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.compose.runtime.mutableStateOf
import java.util.Calendar

data class AppInfo(val key: String, val pkg: String, val cls: String, val origLabel: String, val user: UserHandle) {
    val label: String get() = Store.renamed[key] ?: origLabel
}

object Apps {
    val all = mutableStateOf<List<AppInfo>>(emptyList())
    private var registered = false

    fun load(ctx: Context) {
        val la = ctx.getSystemService(LauncherApps::class.java)
        val um = ctx.getSystemService(UserManager::class.java)
        val me = Process.myUserHandle()
        val list = la.profiles.flatMap { user ->
            la.getActivityList(null, user).map { a ->
                val cn = a.componentName
                val suffix = if (user == me) "" else "@" + um.getSerialNumberForUser(user)
                AppInfo(cn.flattenToShortString() + suffix, cn.packageName, cn.className, a.label.toString(), user)
            }
        }.filter { it.pkg != ctx.packageName }
        all.value = list.sortedBy { it.label.lowercase() }
        if (!registered) {
            registered = true
            la.registerCallback(object : LauncherApps.Callback() {
                override fun onPackageRemoved(p: String, u: UserHandle) = load(ctx)
                override fun onPackageAdded(p: String, u: UserHandle) = load(ctx)
                override fun onPackageChanged(p: String, u: UserHandle) = load(ctx)
                override fun onPackagesAvailable(p: Array<out String>, u: UserHandle, r: Boolean) = load(ctx)
                override fun onPackagesUnavailable(p: Array<out String>, u: UserHandle, r: Boolean) = load(ctx)
            }, Handler(Looper.getMainLooper()))
        }
    }

    fun byKey(key: String) = all.value.firstOrNull { it.key == key }
    fun labelOf(pkg: String) = all.value.firstOrNull { it.pkg == pkg }?.label ?: pkg

    /** Apps the user sees: one entry per package for package-level pickers. */
    fun packages(): List<AppInfo> = all.value.distinctBy { it.pkg }.sortedBy { it.label.lowercase() }

    fun launch(ctx: Context, app: AppInfo) {
        try {
            ctx.getSystemService(LauncherApps::class.java)
                .startMainActivity(ComponentName(app.pkg, app.cls), app.user, null, null)
        } catch (e: Exception) {
            Toast.makeText(ctx, "Can't open ${app.label}", Toast.LENGTH_SHORT).show()
        }
    }

    fun appInfo(ctx: Context, app: AppInfo) {
        ctx.getSystemService(LauncherApps::class.java)
            .startAppDetailsActivity(ComponentName(app.pkg, app.cls), app.user, null, null)
    }

    fun uninstall(ctx: Context, app: AppInfo) {
        ctx.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:" + app.pkg)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Opens a shortcut app: chosen app key, or the system default intent. */
    fun openShortcut(ctx: Context, chosen: String, fallback: Intent) {
        if (chosen.isNotEmpty() && chosen != "-") byKey(chosen)?.let { launch(ctx, it); return }
        try { ctx.startActivity(fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) {
            Toast.makeText(ctx, "No app for this", Toast.LENGTH_SHORT).show()
        }
    }

    val dialIntent get() = Intent(Intent.ACTION_DIAL)
    val cameraIntent get() = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
    val alarmIntent get() = Intent(AlarmClock.ACTION_SHOW_ALARMS)
    const val GOOGLE_PHOTOS = "com.google.android.apps.photos"
    val galleryIntent get() = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY)

    fun openGallery(ctx: Context) {
        if (Store.galleryApp.isNotEmpty()) byKey(Store.galleryApp)?.let { launch(ctx, it); return }
        // Several apps claim "gallery" (the phone's own and Google Photos), which brings up a chooser.
        // Open the phone's own one directly; Google Photos only if it's the only gallery.
        val galleries = ctx.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY), 0)
            .map { it.activityInfo }
        val own = galleries.firstOrNull { it.packageName != GOOGLE_PHOTOS } ?: galleries.firstOrNull()
        if (own != null) {
            try {
                ctx.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY)
                    .setClassName(own.packageName, own.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: Exception) {}
        }
        try { ctx.startActivity(galleryIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) {
            // No app claims the gallery category: fall back to any image viewer.
            openShortcut(ctx, "", Intent(Intent.ACTION_VIEW).setType("image/*"))
        }
    }
}

object Usage {
    fun hasAccess(ctx: Context): Boolean {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName) == AppOpsManager.MODE_ALLOWED
    }

    fun openSettings(ctx: Context) = ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    fun startOfDay(daysAgo: Int = 0): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_YEAR, -daysAgo)
    }.timeInMillis

    private val ignored = setOf("com.android.systemui", "android")

    /** Foreground time per package in [from, to), computed from resume/pause events. */
    fun perApp(ctx: Context, from: Long, to: Long = System.currentTimeMillis()): Map<String, Long> {
        if (!hasAccess(ctx)) return emptyMap()
        val usm = ctx.getSystemService(UsageStatsManager::class.java)
        // Look back a little so an app already open at `from` is counted.
        val ev = usm.queryEvents(from - 3 * 3600_000L, to)
        val out = HashMap<String, Long>()
        var cur: String? = null
        var since = 0L
        fun close(at: Long) {
            val c = cur ?: return
            val s = maxOf(since, from)
            if (at > s) out[c] = (out[c] ?: 0L) + (at - s)
            cur = null
        }
        val e = UsageEvents.Event()
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e)
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    if (cur != e.packageName) { close(e.timeStamp); cur = e.packageName; since = e.timeStamp }
                }
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> if (cur == e.packageName) close(e.timeStamp)
                UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.DEVICE_SHUTDOWN -> close(e.timeStamp)
            }
        }
        close(to)
        return out.filterKeys { it != ctx.packageName && it !in ignored }
    }

    /** Totals for long ranges (event log may not reach that far back). */
    fun perAppAggregate(ctx: Context, from: Long, to: Long = System.currentTimeMillis()): Map<String, Long> {
        if (!hasAccess(ctx)) return emptyMap()
        val usm = ctx.getSystemService(UsageStatsManager::class.java)
        return usm.queryAndAggregateUsageStats(from, to).mapValues { it.value.totalTimeInForeground }
            .filter { it.value > 0 && it.key != ctx.packageName && it.key !in ignored }
    }

    fun perDay(ctx: Context, days: Int): List<Pair<Long, Long>> = (days - 1 downTo 0).map { d ->
        val s = startOfDay(d)
        val e = if (d == 0) System.currentTimeMillis() else startOfDay(d - 1)
        s to perApp(ctx, s, e).values.sum()
    }

    fun fmt(ms: Long): String {
        val m = ms / 60000
        return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
    }
}
