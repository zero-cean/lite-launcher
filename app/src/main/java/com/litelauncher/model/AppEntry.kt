package com.litelauncher.model

data class AppEntry(
    val packageName: String,
    val activityName: String,
    val label: String,
    val isSystemApp: Boolean,
    val accentColor: Int = DEFAULT_ACCENT_COLOR
) {
    companion object {
        const val DEFAULT_ACCENT_COLOR: Int = 0xFF2DD4BF.toInt()
    }
}
