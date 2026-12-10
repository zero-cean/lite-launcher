package com.litelauncher.model

data class QuickSettingsState(
    val brightnessPercent: Int,
    val autoBrightness: Boolean,
    val canWriteBrightness: Boolean,
    val volumePercent: Int,
    val isMuted: Boolean
)
