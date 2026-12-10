package com.litelauncher.core

import org.junit.Assert.assertEquals
import org.junit.Test

class QuickSettingsMathTest {

    @Test
    fun brightnessConversions_clampAndRoundProperly() {
        assertEquals(0, QuickSettingsMath.brightnessRawToPercent(-10))
        assertEquals(100, QuickSettingsMath.brightnessRawToPercent(300))
        assertEquals(50, QuickSettingsMath.brightnessRawToPercent(128))
        assertEquals(1, QuickSettingsMath.brightnessPercentToRaw(0))
        assertEquals(255, QuickSettingsMath.brightnessPercentToRaw(100))
    }

    @Test
    fun volumeConversions_handleZeroMaxAndBounds() {
        assertEquals(0, QuickSettingsMath.volumeIndexToPercent(5, 0))
        assertEquals(0, QuickSettingsMath.volumePercentToIndex(50, 0))
        assertEquals(50, QuickSettingsMath.volumeIndexToPercent(8, 16))
        assertEquals(16, QuickSettingsMath.volumePercentToIndex(120, 16))
        assertEquals(0, QuickSettingsMath.volumePercentToIndex(-5, 16))
    }
}
