package com.litelauncher.ui

import android.app.Dialog
import android.content.Context
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.litelauncher.R

class AppOptionsDialog(
    context: Context,
    private val title: String,
    private val items: List<OptionItem>
) : Dialog(context, R.style.Theme_LiteLauncher_Dialog) {

    data class OptionItem(
        val label: String,
        val isDestructive: Boolean = false,
        val enabled: Boolean = true,
        val onSelect: () -> Unit
    )

    init {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_app_options, null)
        setContentView(view)
        setCanceledOnTouchOutside(true)

        view.findViewById<TextView>(R.id.txtOptionsTitle).text = title
        val container = view.findViewById<LinearLayout>(R.id.optionsListContainer)
        val density = context.resources.displayMetrics.density
        val padH = (14 * density).toInt()
        val padV = (11 * density).toInt()
        val gap = (6 * density).toInt()

        var firstFocusable: View? = null
        items.forEachIndexed { idx, item ->
            val btn = TextView(context).apply {
                text = item.label
                textSize = 14f
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setPadding(padH, padV, padH, padV)
                setBackgroundResource(R.drawable.bg_option_item)
                val colorRes = when {
                    !item.enabled -> R.color.text_muted
                    item.isDestructive -> R.color.danger_red
                    else -> R.color.text_primary
                }
                setTextColor(context.getColor(colorRes))
                isFocusable = item.enabled
                isFocusableInTouchMode = false
                isClickable = item.enabled
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx > 0) topMargin = gap
                }
                if (item.enabled) {
                    setOnClickListener {
                        dismiss()
                        item.onSelect()
                    }
                }
            }
            if (item.enabled && firstFocusable == null) {
                firstFocusable = btn
            }
            container.addView(btn)
        }

        setOnShowListener {
            firstFocusable?.requestFocus()
        }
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
}
