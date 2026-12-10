package com.litelauncher.system

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.litelauncher.core.NotificationMapper
import com.litelauncher.model.NotificationItem
import java.lang.ref.WeakReference

class LiteNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        instanceRef = WeakReference(this)
        notifyObserver()
    }

    override fun onListenerDisconnected() {
        if (instanceRef?.get() === this) {
            instanceRef = null
        }
        notifyObserver()
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        notifyObserver()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        notifyObserver()
    }

    override fun onDestroy() {
        if (instanceRef?.get() === this) {
            instanceRef = null
        }
        super.onDestroy()
    }

    private fun readActiveItems(pm: PackageManager): List<NotificationItem> {
        val sbns = runCatching { activeNotifications }.getOrNull() ?: return emptyList()
        val intentByKey = HashMap<String, android.app.PendingIntent?>(sbns.size)
        val raw = sbns.map { sbn ->
            val n = sbn.notification
            val extras = n?.extras
            val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            val text = (extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?: extras?.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
            val appLabel = runCatching {
                val ai = pm.getApplicationInfo(sbn.packageName, 0)
                pm.getApplicationLabel(ai).toString()
            }.getOrDefault(sbn.packageName)
            intentByKey[sbn.key] = n?.contentIntent
            NotificationMapper.RawRecord(
                key = sbn.key,
                packageName = sbn.packageName,
                appLabel = appLabel,
                title = title,
                text = text,
                postTimeMs = sbn.postTime,
                isClearable = sbn.isClearable,
                isGroupSummary = ((n?.flags ?: 0) and Notification.FLAG_GROUP_SUMMARY) != 0,
                groupKey = sbn.groupKey
            )
        }
        return NotificationMapper.mapAndSort(raw).map { item ->
            item.copy(contentIntent = intentByKey[item.key])
        }
    }

    companion object {
        @Volatile
        private var instanceRef: WeakReference<LiteNotificationListener>? = null

        @Volatile
        private var observer: (() -> Unit)? = null

        private val mainHandler = Handler(Looper.getMainLooper())

        val isConnected: Boolean
            get() = instanceRef?.get() != null

        fun isPermissionGranted(context: Context): Boolean {
            val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
                .orEmpty()
            val flat = ComponentName(context, LiteNotificationListener::class.java).flattenToString()
            return enabled.contains(flat)
        }

        fun setObserver(callback: (() -> Unit)?) {
            observer = callback
        }

        fun getActiveItems(context: Context): List<NotificationItem> {
            val svc = instanceRef?.get() ?: return emptyList()
            return svc.readActiveItems(context.packageManager)
        }

        fun hasActiveNotifications(context: Context): Boolean =
            getActiveItems(context).isNotEmpty()

        fun dismiss(key: String) {
            runCatching { instanceRef?.get()?.cancelNotification(key) }
        }

        fun dismissAllClearable(context: Context) {
            val svc = instanceRef?.get() ?: return
            getActiveItems(context).filter { it.isClearable }.forEach {
                runCatching { svc.cancelNotification(it.key) }
            }
        }

        private fun notifyObserver() {
            val cb = observer ?: return
            mainHandler.post { cb() }
        }
    }
}
