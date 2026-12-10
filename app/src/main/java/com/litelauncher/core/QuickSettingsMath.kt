package com.litelauncher.core

import kotlin.math.roundToInt

object QuickSettingsMath {

    fun brightnessRawToPercent(raw: Int): Int {
        val clamped = raw.coerceIn(0, 255)
        return ((clamped / 255f) * 100f).roundToInt().coerceIn(0, 100)
    }

    fun brightnessPercentToRaw(percent: Int): Int {
        val clamped = percent.coerceIn(0, 100)
        return ((clamped / 100f) * 255f).roundToInt().coerceIn(1, 255)
    }

    fun volumeIndexToPercent(index: Int, maxIndex: Int): Int {
        if (maxIndex <= 0) return 0
        val clamped = index.coerceIn(0, maxIndex)
        return ((clamped.toFloat() / maxIndex.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
    }

    fun volumePercentToIndex(percent: Int, maxIndex: Int): Int {
        if (maxIndex <= 0) return 0
        val clamped = percent.coerceIn(0, 100)
        return ((clamped / 100f) * maxIndex).roundToInt().coerceIn(0, maxIndex)
    }
}
