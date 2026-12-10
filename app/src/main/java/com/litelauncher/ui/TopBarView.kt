package com.litelauncher.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.litelauncher.R
import com.litelauncher.model.QuickButtonType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TopBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    sealed class TopBarAction {
        data class Quick(val type: QuickButtonType) : TopBarAction()
        object AppDrawer : TopBarAction()
        object Settings : TopBarAction()
    }

    private val txtClock: TextView
    private val txtDate: TextView
    private val txtBattery: TextView
    private val buttonsContainer: LinearLayout

    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val dateFormat = SimpleDateFormat("EEE d MMM", Locale.getDefault())

    private var actions: List<TopBarAction> = emptyList()
    private var buttonViews: List<View> = emptyList()
    private var notifDotView: View? = null
    private var hasUnreadNotifications: Boolean = false
    private var focusedIndex: Int? = null
    private var onActionClick: ((TopBarAction, Int) -> Unit)? = null

    init {
        LayoutInflater.from(context).inflate(R.layout.view_top_bar, this, true)
        txtClock = findViewById(R.id.txtClock)
        txtDate = findViewById(R.id.txtDate)
        txtBattery = findViewById(R.id.txtBattery)
        buttonsContainer = findViewById(R.id.quickButtonsContainer)
        refreshClock()
    }

    val buttonCount: Int get() = actions.size

    fun actionAt(index: Int): TopBarAction? = actions.getOrNull(index)

    fun setOnActionClickListener(listener: (TopBarAction, Int) -> Unit) {
        onActionClick = listener
    }

    fun refreshClock() {
        val now = Date()
        txtClock.text = timeFormat.format(now)
        txtDate.text = dateFormat.format(now).uppercase(Locale.getDefault())
    }

    fun updateBattery(percent: Int, isCharging: Boolean) {
        txtBattery.text = if (isCharging) "$percent%⚡" else "$percent%"
    }

    fun setHasUnreadNotifications(hasUnread: Boolean) {
        hasUnreadNotifications = hasUnread
        notifDotView?.visibility = if (hasUnread) View.VISIBLE else View.GONE
    }

    fun renderButtons(quickButtons: List<QuickButtonType>, focusedButtonIndex: Int?) {
        val builtActions = buildList {
            quickButtons.distinct().sortedBy { it.ordinal }.forEach { add(TopBarAction.Quick(it)) }
            add(TopBarAction.AppDrawer)
            add(TopBarAction.Settings)
        }
        actions = builtActions
        focusedIndex = focusedButtonIndex

        buttonsContainer.removeAllViews()
        notifDotView = null
        val density = resources.displayMetrics.density
        val compact = builtActions.size >= 6
        val sizePx = if (compact) (30 * density).toInt() else resources.getDimensionPixelSize(R.dimen.quick_button_size)
        val spacingPx = if (compact) (5 * density).toInt() else resources.getDimensionPixelSize(R.dimen.quick_button_spacing)
        val iconPad = (sizePx * 0.22f).toInt()
        val dotSizePx = (7 * density).toInt()

        val views = ArrayList<View>(builtActions.size)
        builtActions.forEachIndexed { idx, action ->
            val wrapper = FrameLayout(context).apply {
                layoutParams = LayoutParams(sizePx, sizePx).apply {
                    if (idx > 0) marginStart = spacingPx
                }
                clipChildren = false
                clipToPadding = false
                isClickable = true
                contentDescription = descriptionFor(action)
                setOnClickListener { onActionClick?.invoke(action, idx) }
            }
            val icon = ImageView(context).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
                setPadding(iconPad, iconPad, iconPad, iconPad)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageResource(iconFor(action))
            }
            wrapper.addView(icon)

            if (action is TopBarAction.Quick && action.type == QuickButtonType.NOTIFICATIONS) {
                val dot = View(context).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(context.getColor(R.color.accent_teal))
                    }
                    layoutParams = FrameLayout.LayoutParams(dotSizePx, dotSizePx).apply {
                        gravity = Gravity.TOP or Gravity.END
                        topMargin = (3 * density).toInt()
                        marginEnd = (3 * density).toInt()
                    }
                    visibility = if (hasUnreadNotifications) View.VISIBLE else View.GONE
                }
                wrapper.addView(dot)
                notifDotView = dot
            }

            applyButtonFocusStyle(wrapper, idx == focusedButtonIndex)
            buttonsContainer.addView(wrapper)
            views.add(wrapper)
        }
        buttonViews = views
    }

    fun updateFocus(focusedButtonIndex: Int?) {
        if (focusedIndex == focusedButtonIndex) return
        focusedIndex = focusedButtonIndex
        buttonViews.forEachIndexed { idx, view ->
            applyButtonFocusStyle(view, idx == focusedButtonIndex)
        }
    }

    private fun applyButtonFocusStyle(view: View, focused: Boolean) {
        view.setBackgroundResource(if (focused) R.drawable.bg_quick_button_focused else R.drawable.bg_quick_button)
        val scale = if (focused) 1.12f else 1.0f
        view.animate().scaleX(scale).scaleY(scale).setDuration(120L).start()
    }

    private fun iconFor(action: TopBarAction): Int = when (action) {
        is TopBarAction.Quick -> when (action.type) {
            QuickButtonType.NOTIFICATIONS -> R.drawable.ic_notifications
            QuickButtonType.QUICK_SETTINGS -> R.drawable.ic_quick_settings
            QuickButtonType.WIFI -> R.drawable.ic_wifi
            QuickButtonType.BLUETOOTH -> R.drawable.ic_bluetooth
            QuickButtonType.ANDROID_SETTINGS -> R.drawable.ic_android_settings
        }
        TopBarAction.AppDrawer -> R.drawable.ic_app_drawer
        TopBarAction.Settings -> R.drawable.ic_settings
    }

    private fun descriptionFor(action: TopBarAction): String = when (action) {
        is TopBarAction.Quick -> when (action.type) {
            QuickButtonType.NOTIFICATIONS -> "Notifications"
            QuickButtonType.QUICK_SETTINGS -> "Quick Settings"
            QuickButtonType.WIFI -> "Wi-Fi"
            QuickButtonType.BLUETOOTH -> "Bluetooth"
            QuickButtonType.ANDROID_SETTINGS -> "Android Settings"
        }
        TopBarAction.AppDrawer -> context.getString(R.string.app_drawer_title)
        TopBarAction.Settings -> context.getString(R.string.settings_title)
    }
}
