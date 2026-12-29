package dev.minimal.launcher.service

import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dev.minimal.launcher.data.FilteredNotif
import dev.minimal.launcher.data.Store

class NotifService : NotificationListenerService() {
    companion object {
        /** Tap targets of filtered notifications, alive while the process lives. */
        val intents = HashMap<Long, PendingIntent>()
        private var seq = System.currentTimeMillis()

        fun isEnabled(ctx: Context): Boolean {
            val s = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
            val me = ComponentName(ctx, NotifService::class.java)
            return s.split(':').any { ComponentName.unflattenFromString(it) == me }
        }

        private val neverFilter = setOf("android", "com.android.systemui", "com.android.phone", "com.google.android.dialer", "com.android.server.telecom")
    }

    override fun onListenerConnected() {
        Store.init(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!Store.notifFilterOn) return
        val pkg = sbn.packageName
        if (pkg == packageName || pkg in neverFilter || pkg !in Store.notifMuted) return
        val n = sbn.notification
        if (sbn.isOngoing || n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0) return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) { cancelNotification(sbn.key); return }
        if (n.category == Notification.CATEGORY_CALL || n.category == Notification.CATEGORY_ALARM) return
        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: ""
        cancelNotification(sbn.key)
        val id = ++seq
        n.contentIntent?.let { intents[id] = it }
        Store.filtered = Store.filtered + FilteredNotif(id, pkg, title, text, sbn.postTime)
    }
}
