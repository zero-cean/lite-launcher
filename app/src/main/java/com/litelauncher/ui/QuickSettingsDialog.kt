package com.litelauncher.ui

import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import com.litelauncher.R
import com.litelauncher.model.QuickSettingItemType
import com.litelauncher.system.QuickSettingsController

class QuickSettingsDialog(
    context: Context,
    private val enabledItems: List<QuickSettingItemType>,
    private val showButtonHints: Boolean,
    private val controller: QuickSettingsController
) : Dialog(context, R.style.Theme_LiteLauncher_Dialog) {

    private var lastFocusedTag: String? = null
    private val scrollView: ScrollView
    private val container: LinearLayout
    private val density = context.resources.displayMetrics.density

    init {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_quick_settings, null)
        setContentView(view)
        setCanceledOnTouchOutside(true)

        val dm = context.resources.displayMetrics
        window?.setLayout((dm.widthPixels * 0.88f).toInt(), (dm.heightPixels * 0.84f).toInt())

        view.findViewById<TextView>(R.id.btnCloseQuickSettings).setOnClickListener { dismiss() }
        scrollView = view.findViewById(R.id.quickSettingsScrollView)
        container = view.findViewById(R.id.quickSettingsContainer)

        val hintBar = view.findViewById<ButtonHintBar>(R.id.quickSettingsHintBar)
        if (showButtonHints) {
            hintBar.visibility = View.VISIBLE
            hintBar.setHints(listOf("✚" to "Adjust", "A" to "Select", "B" to "Back"))
        } else {
            hintBar.visibility = View.GONE
        }

        rebuildControls()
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
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun rebuildControls() {
        val prevScrollY = scrollView.scrollY
        val targetTag = lastFocusedTag ?: (currentFocus?.tag as? String)
        container.removeAllViews()
        val state = controller.readState()
        val itemsToShow = enabledItems.ifEmpty { listOf(QuickSettingItemType.DEVICE_SETTINGS) }

        itemsToShow.forEach { item ->
            when (item) {
                QuickSettingItemType.BRIGHTNESS -> addSliderRow(
                    title = "Brightness",
                    initialPercent = state.brightnessPercent,
                    step = 10
                ) { pct ->
                    if (!controller.setBrightnessPercent(pct)) {
                        promptWriteSettings()
                    }
                }
                QuickSettingItemType.AUTO_BRIGHTNESS -> addActionRow(
                    title = "Auto-Brightness",
                    value = if (state.autoBrightness) "On" else "Off"
                ) {
                    if (!controller.toggleAutoBrightness()) {
                        promptWriteSettings()
                    } else {
                        rebuildControls()
                    }
                }
                QuickSettingItemType.VOLUME -> addSliderRow(
                    title = "Media Volume",
                    initialPercent = state.volumePercent,
                    step = 10
                ) { pct ->
                    controller.setVolumePercent(pct)
                }
                QuickSettingItemType.MUTE -> addActionRow(
                    title = "Audio Mute",
                    value = if (state.isMuted) "Muted" else "On"
                ) {
                    controller.toggleMute()
                    rebuildControls()
                }
                QuickSettingItemType.WIFI -> addActionRow(title = "Wi-Fi", value = "Open") {
                    dismiss()
                    controller.openWifiPanel()
                }
                QuickSettingItemType.BLUETOOTH -> addActionRow(title = "Bluetooth", value = "Open") {
                    dismiss()
                    controller.openBluetoothSettings()
                }
                QuickSettingItemType.DND -> addActionRow(title = "Do Not Disturb", value = "Open") {
                    dismiss()
                    controller.openDndSettings()
                }
                QuickSettingItemType.DEVICE_SETTINGS -> addActionRow(title = "Device Settings", value = "Open") {
                    dismiss()
                    controller.openDeviceSettings()
                }
            }
        }

        container.post {
            scrollView.scrollTo(0, prevScrollY)
            val focusables = ArrayList<View>()
            container.addFocusables(focusables, View.FOCUS_DOWN)
            val matched = if (targetTag != null) focusables.firstOrNull { it.tag == targetTag } else null
            (matched ?: focusables.firstOrNull())?.requestFocus()
        }
    }

    private fun addSliderRow(title: String, initialPercent: Int, step: Int, onChange: (Int) -> Unit) {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_option_item)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }
        val label = TextView(context).apply {
            text = "$title: $initialPercent%"
            textSize = 13.5f
            setTextColor(context.getColor(R.color.text_primary))
        }
        val seek = SeekBar(context).apply {
            max = 100
            progress = initialPercent.coerceIn(0, 100)
            keyProgressIncrement = step
            isFocusable = true
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    label.text = "$title: $value%"
                    if (fromUser) onChange(value)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        box.addView(label)
        box.addView(seek)
        container.addView(box)
    }

    private fun addActionRow(title: String, value: String, onClick: () -> Unit) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_option_item)
            setPadding(dp(12), dp(11), dp(12), dp(11))
            isFocusable = true
            isClickable = true
            tag = title
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
            setOnClickListener {
                lastFocusedTag = title
                onClick()
            }
        }
        val txtTitle = TextView(context).apply {
            text = title
            textSize = 13.5f
            setTextColor(context.getColor(R.color.text_primary))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val txtVal = TextView(context).apply {
            text = value
            textSize = 12.5f
            setTextColor(context.getColor(R.color.accent_teal))
        }
        row.addView(txtTitle)
        row.addView(txtVal)
        container.addView(row)
    }

    private fun promptWriteSettings() {
        AlertDialog.Builder(context)
            .setTitle(R.string.write_settings_prompt_title)
            .setMessage(R.string.write_settings_prompt_body)
            .setPositiveButton(R.string.open_accessibility_settings) { _, _ ->
                controller.openWriteSettingsPermission()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun dp(v: Int): Int = (v * density).toInt()
}
