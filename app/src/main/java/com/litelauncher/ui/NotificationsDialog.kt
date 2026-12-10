package com.litelauncher.ui

import android.app.Activity
import android.app.ActivityOptions
import android.app.Dialog
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.litelauncher.R
import com.litelauncher.core.DisplayRouter
import com.litelauncher.data.IconCache
import com.litelauncher.model.NotificationItem
import com.litelauncher.system.LiteNotificationListener
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class NotificationsDialog(
    private val hostActivity: Activity,
    private val iconCache: IconCache,
    private val displayRouter: DisplayRouter,
    private val showButtonHints: Boolean,
    private val onNotificationsChanged: () -> Unit
) : Dialog(hostActivity, R.style.Theme_LiteLauncher_Dialog) {

    private val listContainer: LinearLayout
    private val btnClearAll: TextView
    private val btnClose: TextView
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val density = hostActivity.resources.displayMetrics.density
    private val iconPx = (36 * density).toInt()

    init {
        val view = LayoutInflater.from(hostActivity).inflate(R.layout.dialog_notifications, null)
        setContentView(view)
        setCanceledOnTouchOutside(true)

        val dm = hostActivity.resources.displayMetrics
        window?.setLayout((dm.widthPixels * 0.88f).toInt(), (dm.heightPixels * 0.84f).toInt())

        listContainer = view.findViewById(R.id.notificationsListContainer)
        btnClearAll = view.findViewById(R.id.btnClearAllNotifications)
        btnClose = view.findViewById(R.id.btnCloseNotifications)

        btnClose.setOnClickListener { dismiss() }
        btnClearAll.setOnClickListener {
            LiteNotificationListener.dismissAllClearable(hostActivity)
            listContainer.postDelayed({
                rebuildList()
                onNotificationsChanged()
            }, 150L)
        }

        val hintBar = view.findViewById<ButtonHintBar>(R.id.notificationsHintBar)
        if (showButtonHints) {
            hintBar.visibility = View.VISIBLE
            hintBar.setHints(listOf("A" to "Open", "X" to "Dismiss", "B" to "Back"))
        } else {
            hintBar.visibility = View.GONE
        }

        rebuildList()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> {
                    dismiss()
                    return true
                }
                KeyEvent.KEYCODE_BUTTON_A -> {
                    currentFocus?.performClick()
                    return true
                }
                KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_MENU -> {
                    currentFocus?.performLongClick()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun rebuildList() {
        listContainer.removeAllViews()

        if (!LiteNotificationListener.isPermissionGranted(hostActivity) || !LiteNotificationListener.isConnected) {
            btnClearAll.visibility = View.GONE
            renderPermissionPrompt()
            return
        }

        val items = LiteNotificationListener.getActiveItems(hostActivity)
        btnClearAll.visibility = if (items.any { it.isClearable }) View.VISIBLE else View.GONE

        if (items.isEmpty()) {
            val empty = TextView(hostActivity).apply {
                text = hostActivity.getString(R.string.notifications_empty)
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(hostActivity.getColor(R.color.text_muted))
                setPadding(dp(16), dp(40), dp(16), dp(40))
            }
            listContainer.addView(empty)
            btnClose.requestFocus()
            return
        }

        var firstCard: View? = null
        items.forEachIndexed { idx, item ->
            val card = LayoutInflater.from(hostActivity).inflate(R.layout.item_notification, listContainer, false)
            card.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                if (idx > 0) topMargin = dp(8)
            }

            val iconView = card.findViewById<ImageView>(R.id.notifAppIcon)
            val cached = iconCache.getCached(item.packageName, iconPx)
            if (cached != null) {
                iconView.setImageBitmap(cached.bitmap)
            } else {
                iconCache.loadAsync(item.packageName, iconPx) { loaded ->
                    iconView.setImageBitmap(loaded.bitmap)
                }
            }

            card.findViewById<TextView>(R.id.notifAppName).text = item.appLabel
            card.findViewById<TextView>(R.id.notifTime).text = timeFormat.format(Date(item.postTimeMs))
            val titleTv = card.findViewById<TextView>(R.id.notifTitle)
            val textTv = card.findViewById<TextView>(R.id.notifText)
            titleTv.text = item.title.ifEmpty { item.appLabel }
            textTv.text = item.text
            textTv.visibility = if (item.text.isNotEmpty()) View.VISIBLE else View.GONE

            card.setOnClickListener {
                dismiss()
                openNotificationOnCurrentDisplay(item)
            }
            card.setOnLongClickListener {
                if (item.isClearable) {
                    LiteNotificationListener.dismiss(item.key)
                    listContainer.postDelayed({
                        rebuildList()
                        onNotificationsChanged()
                    }, 120L)
                }
                true
            }

            if (firstCard == null) firstCard = card
            listContainer.addView(card)
        }

        listContainer.post { firstCard?.requestFocus() }
    }

    private fun renderPermissionPrompt() {
        val title = TextView(hostActivity).apply {
            text = hostActivity.getString(R.string.notifications_permission_title)
            textSize = 15f
            setTextColor(hostActivity.getColor(R.color.text_primary))
            setPadding(dp(4), dp(12), dp(4), dp(6))
        }
        val body = TextView(hostActivity).apply {
            text = hostActivity.getString(R.string.notifications_permission_body)
            textSize = 13f
            setTextColor(hostActivity.getColor(R.color.text_secondary))
            setPadding(dp(4), 0, dp(4), dp(16))
        }
        val btnGrant = TextView(hostActivity).apply {
            text = hostActivity.getString(R.string.grant_notification_access)
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(hostActivity.getColor(R.color.accent_teal))
            setBackgroundResource(R.drawable.bg_option_item)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            isFocusable = true
            isClickable = true
            setOnClickListener {
                dismiss()
                runCatching {
                    hostActivity.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
            }
        }
        listContainer.addView(title)
        listContainer.addView(body)
        listContainer.addView(btnGrant)
        listContainer.post { btnGrant.requestFocus() }
    }

    private fun openNotificationOnCurrentDisplay(item: NotificationItem) {
        val pi = item.contentIntent
        if (pi != null) {
            val sent = runCatching {
                val displayId = displayRouter.getCurrentDisplayId(hostActivity)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val opts = ActivityOptions.makeBasic().setLaunchDisplayId(displayId).toBundle()
                    pi.send(hostActivity, 0, null, null, null, null, opts)
                } else {
                    pi.send()
                }
                true
            }.getOrDefault(false)
            if (sent) return
        }
        displayRouter.launchOnCurrentDisplay(hostActivity, item.packageName)
    }

    private fun dp(v: Int): Int = (v * density).toInt()
}
