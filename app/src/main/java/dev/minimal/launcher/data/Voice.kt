package dev.minimal.launcher.data

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import dev.minimal.launcher.service.FocusService
import dev.minimal.launcher.service.Radio

/** Word boundary that also understands Cyrillic (plain \b is ASCII-only on some JVMs). */
private const val WB = "(?:(?<![\\p{L}\\d])(?=[\\p{L}\\d])|(?<=[\\p{L}\\d])(?![\\p{L}\\d]))"
private fun rx(p: String) = Regex(p.replace("\\b", WB))

/** Spoken phrase → command. Russian and English. Pure parsing here; [run] does it. */
sealed interface Cmd {
    data class Open(val query: String) : Cmd
    data class Call(val query: String) : Cmd
    data class Radio(val on: Boolean) : Cmd
    data class Torch(val on: Boolean?) : Cmd
    data class Alarm(val hour: Int, val minute: Int) : Cmd
    data class Timer(val seconds: Int) : Cmd
    data class Block(val query: String, val minutes: Int) : Cmd
    data class Global(val action: Int, val name: String) : Cmd
}

object Voice {
    data class Result(val text: String, val ok: Boolean, val close: Boolean = ok)

    // ---------------- text helpers ----------------

    fun norm(s: String) = s.lowercase().replace('ё', 'е').replace(rx("[^\\p{L}\\d: ]"), " ").replace(rx("\\s+"), " ").trim()

    private val units = mapOf(
        "ноль" to 0, "один" to 1, "одна" to 1, "одну" to 1, "два" to 2, "две" to 2, "три" to 3, "четыре" to 4, "пять" to 5,
        "шесть" to 6, "семь" to 7, "восемь" to 8, "девять" to 9, "десять" to 10, "одиннадцать" to 11, "двенадцать" to 12,
        "тринадцать" to 13, "четырнадцать" to 14, "пятнадцать" to 15, "шестнадцать" to 16, "семнадцать" to 17,
        "восемнадцать" to 18, "девятнадцать" to 19,
        "zero" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8,
        "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fourteen" to 14, "fifteen" to 15,
        "sixteen" to 16, "seventeen" to 17, "eighteen" to 18, "nineteen" to 19,
    )
    private val tens = mapOf(
        "двадцать" to 20, "тридцать" to 30, "сорок" to 40, "пятьдесят" to 50,
        "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50,
    )

    /** "двадцать пять минут" → "25 минут". */
    fun numbersToDigits(s: String): String {
        val w = s.split(' ')
        val out = ArrayList<String>()
        var i = 0
        while (i < w.size) {
            val t = tens[w[i]]
            if (t != null) {
                val u = w.getOrNull(i + 1)?.let { units[it] }
                if (u != null && u in 1..9) { out += (t + u).toString(); i += 2 } else { out += t.toString(); i++ }
                continue
            }
            out += units[w[i]]?.toString() ?: w[i]
            i++
        }
        return out.joinToString(" ")
    }

    private val cyr = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "i",
        'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u",
        'ф' to "f", 'х' to "h", 'ц' to "ts", 'ч' to "ch", 'ш' to "sh", 'щ' to "sch", 'ъ' to "", 'ы' to "i", 'ь' to "", 'э' to "e",
        'ю' to "iu", 'я' to "ia",
    )

    /**
     * A rough "sounds like" key, so "телеграм" meets "Telegram", "ютуб" meets "YouTube", "маме" meets "Мама":
     * transliterate, fold letters that sound alike, collapse doubles, drop the ending vowels (Russian cases).
     */
    fun key(s: String): String {
        var k = norm(s).map { c -> cyr[c] ?: c.toString() }.joinToString("").replace(" ", "")
        k = k.replace("ph", "f").replace("ck", "k").replace("c", "k").replace("q", "k").replace("w", "v")
            .replace("x", "ks").replace("y", "i").replace("kh", "h").replace("j", "zh")
        k = k.replace(rx("(.)\\1+"), "$1")
        if (k.length >= 4) k = k.trimEnd('a', 'e', 'i', 'o', 'u').let { if (it.length >= 3) it else k }
        return k
    }

    private fun lev(a: String, b: String): Int {
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = d[0]; d[0] = i
            for (j in 1..b.length) {
                val tmp = d[j]
                d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return d[b.length]
    }

    /** 0..1, how well a spoken name matches a label. */
    fun similarity(spoken: String, label: String): Double {
        val a = key(spoken); val b = key(label)
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        if (a.length >= 3 && (b.startsWith(a) || a.startsWith(b))) return 0.92
        // any word of the label ("Google Maps" ← "карты"? no; "Anki Droid" ← "анки")
        val words = norm(label).split(' ').filter { it.length >= 3 }
        val best = words.maxOfOrNull { w -> key(w).let { kw -> if (kw == a) 0.9 else 1.0 - lev(a, kw).toDouble() / maxOf(a.length, kw.length) } } ?: 0.0
        val whole = 1.0 - lev(a, b).toDouble() / maxOf(a.length, b.length)
        return maxOf(best * 0.97, whole)
    }

    fun findApp(query: String): Pair<AppInfo, Double>? =
        Apps.all.value.map { it to similarity(query, it.label) }.maxByOrNull { it.second }?.takeIf { it.second >= 0.6 }

    // ---------------- time ----------------

    /** "7:30", "7 30", "7 утра", "в 9 вечера", "6 часов 15 минут", "7 pm". */
    fun parseTime(s: String): Pair<Int, Int>? {
        val t = numbersToDigits(norm(s))
        var h: Int; var m = 0
        val hm = rx("(\\d{1,2})[: ](\\d{2})\\b").find(t)
        val hWords = rx("(\\d{1,2}) ?(час|часа|часов|h|hours?)\\b(?: ?(\\d{1,2}) ?(мин|минут|минуты|minutes?))?").find(t)
        val bare = rx("(?:на|в|at|for) (\\d{1,2})\\b").find(t) ?: rx("\\b(\\d{1,2})\\b").find(t)
        when {
            hm != null -> { h = hm.groupValues[1].toInt(); m = hm.groupValues[2].toInt() }
            hWords != null -> { h = hWords.groupValues[1].toInt(); m = hWords.groupValues[3].toIntOrNull() ?: 0 }
            bare != null -> h = bare.groupValues[1].toInt()
            else -> return null
        }
        if (rx("вечера|дня|pm\\b|p m").containsMatchIn(t) && h in 1..11) h += 12
        if (rx("ночи").containsMatchIn(t) && h == 12) h = 0
        if (h !in 0..23 || m !in 0..59) return null
        return h to m
    }

    /** "10 минут", "полчаса", "час", "1 час 20 минут", "30 секунд", "2 hours". Seconds. */
    fun parseDuration(s: String): Int? {
        val t = numbersToDigits(norm(s))
        if (rx("полчаса|half an hour|half hour").containsMatchIn(t)) return 30 * 60
        var total = 0
        rx("(\\d+) ?(час|часа|часов|h|hours?)\\b").find(t)?.let { total += it.groupValues[1].toInt() * 3600 }
        rx("(\\d+) ?(мин|минут|минуту|минуты|m|minutes?|mins?)\\b").find(t)?.let { total += it.groupValues[1].toInt() * 60 }
        rx("(\\d+) ?(сек|секунд|секунду|секунды|s|seconds?|secs?)\\b").find(t)?.let { total += it.groupValues[1].toInt() }
        if (total == 0 && rx("\\b(час|hour|an hour)\\b").containsMatchIn(t)) total = 3600
        if (total == 0 && rx("\\b(минуту|a minute)\\b").containsMatchIn(t)) total = 60
        if (total == 0) rx("\\b(\\d+)\\b").find(t)?.let { total = it.groupValues[1].toInt() * 60 } // bare number = minutes
        return total.takeIf { it > 0 }
    }

    // ---------------- parsing ----------------

    private fun has(t: String, re: String) = rx(re).containsMatchIn(t)
    private fun after(t: String, re: String) = rx(re).find(t)?.let { t.substring(it.range.last + 1).trim() }

    fun parse(raw: String): Cmd? {
        val t = norm(raw)
        if (t.isEmpty()) return null
        val off = has(t, "\\b(выключи|выруби|отключи|останови|стоп|хватит|убери|stop|turn off|switch off|pause)")
        val radio = has(t, "(радио|музык|лофай|лоуфай|lo ?fi|radio|music)")
        if (radio && !has(t, "^(открой|open)")) return Cmd.Radio(!off)
        if (has(t, "(фонар|flashlight|torch)")) return Cmd.Torch(if (off) false else if (has(t, "(включи|turn on|switch on)")) true else null)
        if (has(t, "(будильник|разбуди|alarm|wake me)")) return parseTime(t)?.let { Cmd.Alarm(it.first, it.second) }
        if (has(t, "(таймер|засеки|timer)")) return parseDuration(t)?.let { Cmd.Timer(it) }
        if (has(t, "(заблокируй|заблокировать|блокируй|lock) (экран|телефон|the screen|screen|phone)") || t == "блокировка" || t == "lock")
            return Cmd.Global(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN, "Screen locked")
        if (has(t, "^(заблокируй|блокируй|block)\\b")) {
            val rest = after(t, "^(заблокируй|блокируй|block)\\b") ?: return null
            val name = rest.split(rx("\\b(на|for)\\b"))[0].trim()
            val minutes = (parseDuration(rest.substringAfter(name)) ?: 3600) / 60
            return if (name.isEmpty()) null else Cmd.Block(name, minutes.coerceAtLeast(1))
        }
        if (has(t, "^(позвони|набери|звони|call|dial|phone)\\b")) {
            val who = after(t, "^(позвони|набери|звони|call|dial|phone)\\b")?.removePrefix("to ")?.trim().orEmpty()
            return if (who.isEmpty()) null else Cmd.Call(who)
        }
        if (has(t, "(уведомлен|notification)")) return Cmd.Global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, "Notifications")
        if (has(t, "(недавн|последние приложения|recent)")) return Cmd.Global(AccessibilityService.GLOBAL_ACTION_RECENTS, "Recent apps")
        if (has(t, "^(назад|back|go back)$")) return Cmd.Global(AccessibilityService.GLOBAL_ACTION_BACK, "Back")
        if (has(t, "^(домой|на главную|главный экран|home|go home)$")) return Cmd.Global(AccessibilityService.GLOBAL_ACTION_HOME, "Home")
        val openRe = "^(открой|открыть|запусти|запустить|включи|покажи|зайди в|перейди в|open|launch|start|run|go to|show)\\b"
        after(t, openRe)?.takeIf { it.isNotEmpty() }?.let { return Cmd.Open(it.removePrefix("приложение ").removePrefix("app ").trim()) }
        // Just an app name on its own.
        return findApp(t)?.takeIf { it.second >= 0.75 }?.let { Cmd.Open(t) }
    }

    // ---------------- doing it ----------------

    private var torchOn = false
    private var torchWatch = false

    private fun torch(ctx: Context, on: Boolean?): Result {
        val cm = ctx.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            ?: return Result("No flashlight on this phone", false)
        if (!torchWatch) {
            torchWatch = true
            cm.registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) { if (cameraId == id) torchOn = enabled }
            }, null)
        }
        val target = on ?: !torchOn
        return try { cm.setTorchMode(id, target); torchOn = target; Result(if (target) "Flashlight on" else "Flashlight off", true) }
        catch (e: Exception) { Result("Can't switch the flashlight", false) }
    }

    private fun contact(ctx: Context, query: String): Pair<String, String>? {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        val all = ArrayList<Pair<String, String>>()
        try {
            ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null,
            )?.use { c -> while (c.moveToNext()) all += (c.getString(0) ?: "") to (c.getString(1) ?: "") }
        } catch (_: Exception) {}
        return all.filter { it.second.isNotBlank() }.map { it to similarity(query, it.first) }.maxByOrNull { it.second }
            ?.takeIf { it.second >= 0.6 }?.first
    }

    fun run(ctx: Context, cmd: Cmd): Result = when (cmd) {
        is Cmd.Open -> findApp(cmd.query)?.let { (a, _) -> Apps.launch(ctx, a); Result("Opening ${a.label}", true) }
            ?: Result("No app like “${cmd.query}”", false)
        is Cmd.Radio -> { Radio.set(ctx, cmd.on); Result(if (cmd.on) "Radio on · ${Radio.stationName()}" else "Radio off", true) }
        is Cmd.Torch -> torch(ctx, cmd.on)
        is Cmd.Alarm -> try {
            ctx.startActivity(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, cmd.hour).putExtra(AlarmClock.EXTRA_MINUTES, cmd.minute)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            Result("Alarm set for %02d:%02d".format(cmd.hour, cmd.minute), true, close = false)
        } catch (e: Exception) { Result("No alarm app found", false) }
        is Cmd.Timer -> try {
            ctx.startActivity(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, cmd.seconds)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            val m = cmd.seconds / 60; val s = cmd.seconds % 60
            Result("Timer: " + listOfNotNull(if (m > 0) "$m min" else null, if (s > 0) "$s s" else null).joinToString(" "), true, close = false)
        } catch (e: Exception) { Result("No timer app found", false) }
        is Cmd.Block -> findApp(cmd.query)?.let { (a, _) ->
            Store.blockUntil = Store.blockUntil + (a.pkg to System.currentTimeMillis() + cmd.minutes * 60_000L)
            Result("${a.label} blocked for " + if (cmd.minutes % 60 == 0) "${cmd.minutes / 60} h" else "${cmd.minutes} min", true, close = false)
        } ?: Result("No app like “${cmd.query}”", false)
        is Cmd.Call -> {
            val c = contact(ctx, cmd.query)
            if (c == null) Result(
                if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED)
                    "Allow contacts in Settings → Voice commands" else "No contact like “${cmd.query}”", false,
            ) else {
                val canCall = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
                try {
                    ctx.startActivity(Intent(if (canCall) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(c.second))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    Result("Calling ${c.first}", true)
                } catch (e: Exception) { Result("Can't call ${c.first}", false) }
            }
        }
        is Cmd.Global -> if (FocusService.instance?.performGlobalAction(cmd.action) == true) Result(cmd.name, true)
            else Result("Needs the accessibility service (Settings → Permissions)", false)
    }

    /** Try every alternative the recognizer heard, take the first that makes sense. */
    fun handle(ctx: Context, heard: List<String>): Result {
        for (h in heard) parse(h)?.let { cmd ->
            val r = run(ctx, cmd)
            if (r.ok || cmd !is Cmd.Open) return r
        }
        return Result("Didn't get “${heard.firstOrNull().orEmpty()}”", false, close = false)
    }
}
