package com.litelauncher.model

enum class QuickButtonType {
    NOTIFICATIONS,
    QUICK_SETTINGS,
    WIFI,
    BLUETOOTH,
    ANDROID_SETTINGS
}

enum class QuickSettingItemType {
    BRIGHTNESS,
    AUTO_BRIGHTNESS,
    VOLUME,
    MUTE,
    WIFI,
    BLUETOOTH,
    DND,
    DEVICE_SETTINGS
}

enum class TileLabelMode {
    FOCUSED_ONLY,
    ALWAYS,
    HIDDEN
}

enum class FavoritesPosition {
    TOP,
    BOTTOM
}

enum class RowStackOrder {
    TOP_DOWN,
    BOTTOM_UP
}

enum class WallpaperType {
    DEFAULT_DARK,
    STATIC_IMAGE,
    ANIMATED_GIF
}

enum class AmbientGlowMode {
    OFF,
    FIXED_COLOR,
    DYNAMIC
}

data class AmbientGlowPreset(
    val name: String,
    val colorInt: Int
)

object AmbientGlowPresets {
    val ALL: List<AmbientGlowPreset> = listOf(
        AmbientGlowPreset("Teal", 0xFF2DD4BF.toInt()),
        AmbientGlowPreset("Cyan", 0xFF22D3EE.toInt()),
        AmbientGlowPreset("Blue", 0xFF3B82F6.toInt()),
        AmbientGlowPreset("Indigo", 0xFF6366F1.toInt()),
        AmbientGlowPreset("Violet", 0xFFA855F7.toInt()),
        AmbientGlowPreset("Rose", 0xFFF43F5E.toInt()),
        AmbientGlowPreset("Amber", 0xFFF59E0B.toInt()),
        AmbientGlowPreset("Emerald", 0xFF10B981.toInt()),
        AmbientGlowPreset("Soft White", 0xFFE2E8F0.toInt())
    )

    val DEFAULT_COLOR: Int = ALL.first().colorInt

    fun nameFor(colorInt: Int): String =
        ALL.firstOrNull { it.colorInt == colorInt }?.name ?: "Custom"
}

data class WallpaperConfig(
    val type: WallpaperType = WallpaperType.DEFAULT_DARK,
    val uri: String? = null,
    val scrimAlpha: Float = DEFAULT_CUSTOM_SCRIM_ALPHA,
    val ambientGlowMode: AmbientGlowMode = AmbientGlowMode.OFF,
    val ambientGlowColor: Int = AmbientGlowPresets.DEFAULT_COLOR,
    val ambientGlowIntensity: Float = DEFAULT_GLOW_INTENSITY
) {
    val clampedScrimAlpha: Float
        get() = if (type == WallpaperType.DEFAULT_DARK) 0f else scrimAlpha.coerceIn(MIN_SCRIM, MAX_SCRIM)

    val clampedGlowIntensity: Float
        get() = ambientGlowIntensity.coerceIn(MIN_GLOW_INTENSITY, MAX_GLOW_INTENSITY)

    companion object {
        const val MIN_SCRIM: Float = 0.0f
        const val MAX_SCRIM: Float = 0.85f
        const val DEFAULT_CUSTOM_SCRIM_ALPHA: Float = 0.45f
        const val MIN_GLOW_INTENSITY: Float = 0.10f
        const val MAX_GLOW_INTENSITY: Float = 1.00f
        const val DEFAULT_GLOW_INTENSITY: Float = 0.35f
        const val MAX_GLOW_ALPHA: Int = 180
    }
}

data class LauncherConfig(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val favoritesPosition: FavoritesPosition = FavoritesPosition.TOP,
    val rowStackOrder: RowStackOrder = RowStackOrder.TOP_DOWN,
    val showRowHeaders: Boolean = true,
    val showAddButtons: Boolean = true,
    val showButtonHints: Boolean = true,
    val tileLabelMode: TileLabelMode = TileLabelMode.FOCUSED_ONLY,
    val quickButtons: List<QuickButtonType> = DEFAULT_QUICK_BUTTONS,
    val quickSettingsItems: List<QuickSettingItemType> = DEFAULT_QUICK_SETTINGS_ITEMS,
    val wallpaper: WallpaperConfig = WallpaperConfig(),
    val rows: List<HomeRow> = listOf(HomeRow.emptyFavorites())
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION: Int = 1
        val DEFAULT_QUICK_BUTTONS: List<QuickButtonType> = listOf(
            QuickButtonType.NOTIFICATIONS,
            QuickButtonType.QUICK_SETTINGS
        )
        val DEFAULT_QUICK_SETTINGS_ITEMS: List<QuickSettingItemType> = QuickSettingItemType.values().toList()

        fun defaultBlankSlate(): LauncherConfig = LauncherConfig()
    }
}
