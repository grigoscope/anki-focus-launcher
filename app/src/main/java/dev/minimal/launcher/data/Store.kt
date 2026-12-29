package dev.minimal.launcher.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Persistent settings. Every property is Compose state, so UI recomposes when a service changes it. */
object Store {
    lateinit var prefs: SharedPreferences
        private set

    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        prefs = ctx.applicationContext.getSharedPreferences("store", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("seeded", false)) {
            schedules = listOf(
                Schedule(1, "Mindful morning", 6 * 60 + 30, 9 * 60, 0b1111111, emptySet(), false, false),
                Schedule(2, "No screen evening", 22 * 60 + 15, 60, 0b1111111, emptySet(), false, false),
            )
            prefs.edit().putBoolean("seeded", true).apply()
        }
    }

    const val YOUTUBE = "com.google.android.youtube"

    var setupDone by bool("setupDone", false)

    // Launcher
    var favorites by strList("favorites")
    var hidden by strSet("hidden")
    var renamed by strMap("renamed")
    var folders by strMap("folders") // app key -> folder name

    // In-app time reminder
    var reminderOn by bool("reminderOn", true)
    var reminderApps by strSet("reminderApps", setOf(YOUTUBE))
    var floatingBar by bool("floatingBar", true)
    var launchDelay by bool("launchDelay", false)
    var launchDelaySec by int("launchDelaySec", 15)
    var whenOver by int("whenOver", 0) // 0 extension delay, 1 exit and block, 2 only remind
    var exitBlockMin by int("exitBlockMin", 15)
    var nudgeOn by bool("nudgeOn", true) // long scrolling in a limited app → suggest a leisure app
    var nudgeSec by int("nudgeSec", 45)
    var autoLimitMin by int("autoLimitMin", 5) // start this limit without asking; 0 = ask every time
    var sessionLeft by strMap("sessionLeft") // package -> "yyyyMMdd:leftMs:lenMs"

    // Unlock challenges
    var challengeOn by bool("challengeOn", true)
    var challengeStep by int("challengeStep", 2) // questions added per overrun
    var overruns by strMap("overruns") // package -> "yyyyMMdd:count"
    var ankiDeckId by long("ankiDeckId", 0L)
    var ankiDeckName by str("ankiDeckName", "")
    var wordDirection by int("wordDirection", 2) // 0 English → Russian, 1 Russian → English, 2 both, at random
    var ankiSaved by str("ankiSaved", "") // "yyyyMMdd:count" reviews written to AnkiDroid today
    var ankiLastError by str("ankiLastError", "")

    // Free time suggestions (from the phone's calendar)
    var leisureOn by bool("leisureOn", true)
    var leisureApps by strSet("leisureApps")
    var leisureMinFree by int("leisureMinFree", 15) // minutes
    var leisureFrom by int("leisureFrom", 0) // hour; from == to = around the clock
    var leisureTo by int("leisureTo", 0)
    var leisureIgnoreAllDay by bool("leisureIgnoreAllDay", true)
    var leisureSkipCals by strSet("leisureSkipCals") // calendar ids that don't count

    // Blocking
    var blockUntil by longMap("blockUntil") // package -> epoch millis
    var schedules: List<Schedule>
        get() = schedulesState.value
        set(v) {
            schedulesState.value = v
            prefs.edit().putString("schedules", JSONArray(v.map { it.toJson() }).toString()).apply()
        }
    private val schedulesState: MutableState<List<Schedule>> by lazy {
        mutableStateOf(parseList(prefs.getString("schedules", null)) { Schedule.fromJson(it) })
    }

    // Notification filter
    var notifFilterOn by bool("notifFilterOn", false)
    var notifMuted by strSet("notifMuted")
    var filtered: List<FilteredNotif>
        get() = filteredState.value
        set(v) {
            val trimmed = v.takeLast(300)
            filteredState.value = trimmed
            prefs.edit().putString("filtered", JSONArray(trimmed.map { it.toJson() }).toString()).apply()
        }
    private val filteredState: MutableState<List<FilteredNotif>> by lazy {
        mutableStateOf(parseList(prefs.getString("filtered", null)) { FilteredNotif.fromJson(it) })
    }

    // Monochrome & shorts
    var monoOn by bool("monoOn", false)
    var monoApps by strSet("monoApps", setOf(YOUTUBE))
    var shortsBlock by bool("shortsBlock", false)

    // Home screen ("" = system default, "-" = hidden, else app key)
    var phoneApp by str("phoneApp", "")
    var cameraApp by str("cameraApp", "") // swipe left
    var galleryApp by str("galleryApp", "") // swipe right
    var alarmApp by str("alarmApp", "")
    var micOn by bool("micOn", true)
    var radioOn by bool("radioOn", true)
    var radioUrl by str("radioUrl", "https://boxradio-edge-00.streamafrica.net/lofi")
    var voiceLang by str("voiceLang", "ru-RU")
    var voiceOnDevice by bool("voiceOnDevice", true)
    var voiceEngine by str("voiceEngine", "") // the recognizer that last worked on this phone
    var micTarget by str("micTarget", "") // "" auto, "assist", "pkg:<package>", "sc:<package>|<shortcut id>"
    var timeFormat by int("timeFormat", 0)
    var dateFormat by int("dateFormat", 0)
    var chargingAnim by bool("chargingAnim", true)
    var autoKeyboard by bool("autoKeyboard", false)

    // Display
    var theme by int("theme", 0)
    var customBg by int("customBg", 0xFF000000.toInt())
    var customDarkText by bool("customDarkText", false)
    var fontSize by int("fontSize", 1)
    var font by int("font", 0)
    var lockWallpaper by bool("lockWallpaper", false)
    var bgVersion by long("bgVersion", 0L) // 0 = no background picture; else when it was set
    var bgDim by int("bgDim", 40) // % of black over the picture

    // Gestures ("" = search apps, "web" = web search, else app key)
    var swipeUpOn by bool("swipeUpOn", true)
    var swipeUpTarget by str("swipeUpTarget", "")
    var swipeDownOn by bool("swipeDownOn", true)
    var swipeLeftOn by bool("swipeLeftOn", true)
    var swipeRightOn by bool("swipeRightOn", true)
    var doubleTapOn by bool("doubleTapOn", true)

    // ---------- helpers ----------
    fun isBlockedNow(pkg: String, now: Long = System.currentTimeMillis()): Boolean =
        (blockUntil[pkg] ?: 0L) > now || schedules.any { it.enabled && pkg in it.apps && it.isActive(now) }

    fun blockedUntilText(pkg: String, now: Long = System.currentTimeMillis()): Long {
        var until = blockUntil[pkg] ?: 0L
        schedules.filter { it.enabled && pkg in it.apps && it.isActive(now) }.forEach { until = maxOf(until, it.endAfter(now)) }
        return until
    }

    private fun <T> parseList(s: String?, f: (JSONObject) -> T): List<T> = try {
        if (s.isNullOrEmpty()) emptyList() else JSONArray(s).let { a -> (0 until a.length()).map { f(a.getJSONObject(it)) } }
    } catch (e: Exception) { emptyList() }

    private class Pref<T>(
        val key: String, val def: T,
        val read: (SharedPreferences, String, T) -> T,
        val write: (SharedPreferences.Editor, String, T) -> Unit,
    ) : ReadWriteProperty<Any?, T> {
        private var state: MutableState<T>? = null
        private fun st() = state ?: mutableStateOf(read(prefs, key, def)).also { state = it }
        override fun getValue(thisRef: Any?, property: KProperty<*>): T = st().value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            st().value = value
            prefs.edit().also { write(it, key, value) }.apply()
        }
    }

    private fun bool(k: String, d: Boolean) = Pref(k, d, { p, key, def -> p.getBoolean(key, def) }, { e, key, v -> e.putBoolean(key, v) })
    private fun int(k: String, d: Int) = Pref(k, d, { p, key, def -> p.getInt(key, def) }, { e, key, v -> e.putInt(key, v) })
    private fun long(k: String, d: Long) = Pref(k, d, { p, key, def -> p.getLong(key, def) }, { e, key, v -> e.putLong(key, v) })
    private fun str(k: String, d: String) = Pref(k, d, { p, key, def -> p.getString(key, def) ?: def }, { e, key, v -> e.putString(key, v) })
    private fun strList(k: String, d: List<String> = emptyList()) = Pref(k, d,
        { p, key, def -> p.getString(key, null)?.let { s -> JSONArray(s).let { a -> (0 until a.length()).map { a.getString(it) } } } ?: def },
        { e, key, v -> e.putString(key, JSONArray(v).toString()) })
    private fun strSet(k: String, d: Set<String> = emptySet()) = Pref(k, d,
        { p, key, def -> p.getString(key, null)?.let { s -> JSONArray(s).let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } } ?: def },
        { e, key, v -> e.putString(key, JSONArray(v.toList()).toString()) })
    private fun strMap(k: String) = Pref(k, emptyMap<String, String>(),
        { p, key, def -> p.getString(key, null)?.let { s -> JSONObject(s).let { o -> o.keys().asSequence().associateWith { o.getString(it) } } } ?: def },
        { e, key, v -> e.putString(key, JSONObject(v).toString()) })
    private fun longMap(k: String) = Pref(k, emptyMap<String, Long>(),
        { p, key, def -> p.getString(key, null)?.let { s -> JSONObject(s).let { o -> o.keys().asSequence().associateWith { o.getLong(it) } } } ?: def },
        { e, key, v -> e.putString(key, JSONObject(v).toString()) })
}

/** days: bit 0 = Sunday … bit 6 = Saturday. start/end in minutes of the day; end <= start means overnight. */
data class Schedule(
    val id: Long, val name: String, val start: Int, val end: Int, val days: Int,
    val apps: Set<String>, val notify: Boolean, val enabled: Boolean,
) {
    fun isActive(now: Long): Boolean {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        val m = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        val d = c.get(Calendar.DAY_OF_WEEK) - 1
        val yd = (d + 6) % 7
        return if (start < end) dayOn(d) && m in start until end
        else (dayOn(d) && m >= start) || (dayOn(yd) && m < end)
    }

    fun dayOn(d: Int) = days and (1 shl d) != 0

    /** End of the currently active window, as epoch millis. */
    fun endAfter(now: Long): Long {
        val c = Calendar.getInstance().apply {
            timeInMillis = now; set(Calendar.HOUR_OF_DAY, end / 60); set(Calendar.MINUTE, end % 60)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        if (c.timeInMillis <= now) c.add(Calendar.DAY_OF_YEAR, 1)
        return c.timeInMillis
    }

    fun toJson() = JSONObject().put("id", id).put("name", name).put("start", start).put("end", end).put("days", days)
        .put("apps", JSONArray(apps.toList())).put("notify", notify).put("enabled", enabled)

    companion object {
        fun fromJson(o: JSONObject) = Schedule(
            o.getLong("id"), o.getString("name"), o.getInt("start"), o.getInt("end"), o.getInt("days"),
            o.getJSONArray("apps").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() },
            o.optBoolean("notify"), o.optBoolean("enabled"),
        )
    }
}

data class FilteredNotif(val id: Long, val pkg: String, val title: String, val text: String, val time: Long) {
    fun toJson() = JSONObject().put("id", id).put("pkg", pkg).put("title", title).put("text", text).put("time", time)

    companion object {
        fun fromJson(o: JSONObject) = FilteredNotif(o.getLong("id"), o.getString("pkg"), o.optString("title"), o.optString("text"), o.getLong("time"))
    }
}
