package com.litelauncher.ui

import android.content.Context
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.litelauncher.R

class ButtonHintBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    private var lastHints: List<Pair<String, String>> = emptyList()
    private val density = context.resources.displayMetrics.density

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        setBackgroundResource(R.drawable.bg_hint_pill)
        setPadding(dp(14), dp(4), dp(14), dp(4))
    }

    fun setHints(hints: List<Pair<String, String>>) {
        if (hints == lastHints) return
        lastHints = hints
        removeAllViews()

        val badgeSize = dp(18)
        hints.forEachIndexed { idx, (glyph, label) ->
            val badge = TextView(context).apply {
                text = glyph
                textSize = 10f
                gravity = Gravity.CENTER
                includeFontPadding = false
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(context.getColor(R.color.text_primary))
                setBackgroundResource(R.drawable.bg_button_badge)
                layoutParams = LayoutParams(badgeSize, badgeSize).apply {
                    if (idx > 0) marginStart = dp(14)
                }
            }
            val text = TextView(context).apply {
                text = label
                textSize = 11.5f
                includeFontPadding = false
                setTextColor(context.getColor(R.color.text_primary))
                layoutParams = LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = dp(6)
                }
            }
            addView(badge)
            addView(text)
        }
    }

    private fun dp(v: Int): Int = (v * density).toInt()
}
