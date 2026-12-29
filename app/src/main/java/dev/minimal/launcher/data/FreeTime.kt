package dev.minimal.launcher.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.util.Calendar

/**
 * Free windows from the phone's calendar. Google Calendar syncs into the system calendar
 * provider, so this needs only READ_CALENDAR: no Google sign-in inside the launcher.
 */
object FreeTime {
    data class Cal(val id: Long, val name: String, val account: String)
    data class Busy(val title: String, val start: Long, val end: Long)

    /** now: free until [until] (null = nothing in the next 24 h); or busy with [busy]. */
    data class State(val free: Boolean, val until: Long?, val busy: Busy?)

    fun allowed(ctx: Context) = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun calendars(ctx: Context): List<Cal> = try {
        ctx.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, CalendarContract.Calendars.ACCOUNT_NAME),
            "${CalendarContract.Calendars.VISIBLE} = 1", null, null,
        )?.use { c -> buildList { while (c.moveToNext()) add(Cal(c.getLong(0), c.getString(1) ?: "Calendar", c.getString(2) ?: "")) } } ?: emptyList()
    } catch (e: Exception) { emptyList() }

    /** Events that make you busy, from now-12h to now+24h, in the chosen calendars. */
    fun busyBlocks(ctx: Context, now: Long = System.currentTimeMillis()): List<Busy> {
        if (!allowed(ctx)) return emptyList()
        val skip = Store.leisureSkipCals
        val out = ArrayList<Busy>()
        try {
            CalendarContract.Instances.query(
                ctx.contentResolver,
                arrayOf(
                    CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY,
                    CalendarContract.Instances.CALENDAR_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.AVAILABILITY,
                    CalendarContract.Instances.SELF_ATTENDEE_STATUS, CalendarContract.Instances.STATUS, CalendarContract.Instances.VISIBLE,
                ),
                now - 12 * 3600_000L, now + 24 * 3600_000L,
            )?.use { c ->
                while (c.moveToNext()) {
                    if (c.getInt(8) == 0) continue // hidden calendar
                    if (c.getLong(3).toString() in skip) continue
                    if (c.getInt(2) == 1 && Store.leisureIgnoreAllDay) continue // birthdays, holidays, day-long reminders
                    if (c.getInt(5) == CalendarContract.Events.AVAILABILITY_FREE) continue // marked "Free" in Google Calendar
                    if (c.getInt(6) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                    if (c.getInt(7) == CalendarContract.Events.STATUS_CANCELED) continue
                    out += Busy(c.getString(4) ?: "Busy", c.getLong(0), c.getLong(1))
                }
            }
        } catch (_: Exception) {}
        return out.sortedBy { it.start }
    }

    fun state(ctx: Context, now: Long = System.currentTimeMillis()): State {
        val blocks = busyBlocks(ctx, now)
        blocks.firstOrNull { it.start <= now && it.end > now }?.let { cur ->
            // Back-to-back events count as one busy stretch.
            var end = cur.end
            blocks.filter { it.start <= end + 60_000 && it.end > end }.sortedBy { it.start }.forEach { if (it.start <= end + 60_000) end = maxOf(end, it.end) }
            return State(false, null, cur.copy(end = end))
        }
        return State(true, blocks.firstOrNull { it.start > now }?.start, null)
    }

    fun inActiveHours(now: Long = System.currentTimeMillis()): Boolean {
        val from = Store.leisureFrom; val to = Store.leisureTo
        if (from == to) return true // around the clock
        val h = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
        return if (from < to) h in from until to else h >= from || h < to
    }

    /** Show the suggestion now? Free, in active hours, and the window is long enough. */
    fun suggestion(ctx: Context, now: Long = System.currentTimeMillis()): State? {
        if (!Store.leisureOn || !allowed(ctx) || !inActiveHours(now)) return null
        val s = state(ctx, now)
        if (!s.free) return null
        if (s.until != null && s.until - now < Store.leisureMinFree * 60_000L) return null
        return s
    }
}
