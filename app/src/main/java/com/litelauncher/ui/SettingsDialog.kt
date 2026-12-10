package com.litelauncher.ui

import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import com.litelauncher.R
import com.litelauncher.core.HomeGridModel
import com.litelauncher.model.AmbientGlowMode
import com.litelauncher.model.AmbientGlowPresets
import com.litelauncher.model.FavoritesPosition
import com.litelauncher.model.HomeRow
import com.litelauncher.model.LauncherConfig
import com.litelauncher.model.QuickButtonType
import com.litelauncher.model.QuickSettingItemType
import com.litelauncher.model.RowStackOrder
import com.litelauncher.model.TileLabelMode
import com.litelauncher.model.WallpaperConfig
import com.litelauncher.model.WallpaperType
import kotlin.math.roundToInt

class SettingsDialog(
    context: Context,
    private val initialConfig: LauncherConfig,
    private val gridModel: HomeGridModel,
    private val callbacks: Callbacks
) : Dialog(context, R.style.Theme_LiteLauncher_Dialog) {

    interface Callbacks {
        fun onSaveConfig(savedConfig: LauncherConfig)
        fun onPickWallpaperRequested()
    }

    private var workingConfig: LauncherConfig = initialConfig
    private var lastFocusedTag: String? = null
    private val scrollView: ScrollView
    private val listContainer: LinearLayout
    private val settingsHintBar: ButtonHintBar
    private val density = context.resources.displayMetrics.density

    init {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_settings, null)
        setContentView(view)
        setCanceledOnTouchOutside(false)

        val dm = context.resources.displayMetrics
        window?.setLayout((dm.widthPixels * 0.88f).toInt(), (dm.heightPixels * 0.86f).toInt())

        view.findViewById<TextView>(R.id.btnCloseSettings).setOnClickListener {
            commitAndClose()
        }
        scrollView = view.findViewById(R.id.settingsScrollView)
        listContainer = view.findViewById(R.id.settingsListContainer)
        settingsHintBar = view.findViewById(R.id.settingsHintBar)
        settingsHintBar.setHints(listOf("A" to "Select", "B" to "Back"))
        val versionName = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty().ifBlank { "dev" }
        view.findViewById<TextView>(R.id.txtSettingsVersion).text = "v$versionName"

        rebuildContent()
    }

    fun applyPickedWallpaper(wallpaper: WallpaperConfig) {
        workingConfig = workingConfig.copy(
            wallpaper = workingConfig.wallpaper.copy(
                type = wallpaper.type,
                uri = wallpaper.uri,
                scrimAlpha = wallpaper.scrimAlpha
            )
        )
        rebuildContent()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> {
                    handleBackRequest()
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

    private fun handleBackRequest() {
        if (workingConfig == initialConfig) {
            dismiss()
            return
        }
        val promptItems = listOf(
            AppOptionsDialog.OptionItem("Save & Exit") {
                commitAndClose()
            },
            AppOptionsDialog.OptionItem("Discard Changes", isDestructive = true) {
                dismiss()
            },
            AppOptionsDialog.OptionItem("Keep Editing") {
                // Stay in SettingsDialog
            }
        )
        AppOptionsDialog(context, "Unsaved Settings", promptItems).show()
    }

    private fun commitAndClose() {
        callbacks.onSaveConfig(workingConfig)
        dismiss()
    }

    private fun rebuildContent(restoreFocusTag: String? = null) {
        val prevScrollY = scrollView.scrollY
        val targetTag = restoreFocusTag ?: lastFocusedTag ?: (currentFocus?.tag as? String)
        listContainer.removeAllViews()

        // 1. Layout & Display
        addSectionHeader("LAYOUT")
        addActionRow(
            title = "Favorites Bar Position",
            value = if (workingConfig.favoritesPosition == FavoritesPosition.TOP) "Top" else "Bottom"
        ) {
            val next = if (workingConfig.favoritesPosition == FavoritesPosition.TOP) {
                FavoritesPosition.BOTTOM
            } else {
                FavoritesPosition.TOP
            }
            stageAndRebuild(workingConfig.copy(favoritesPosition = next))
        }

        addActionRow(
            title = "Custom Rows Alignment",
            value = if (workingConfig.rowStackOrder == RowStackOrder.TOP_DOWN) "Top-Down" else "Bottom-Up"
        ) {
            val next = if (workingConfig.rowStackOrder == RowStackOrder.TOP_DOWN) {
                RowStackOrder.BOTTOM_UP
            } else {
                RowStackOrder.TOP_DOWN
            }
            stageAndRebuild(workingConfig.copy(rowStackOrder = next))
        }

        addActionRow(
            title = "Tile Labels",
            value = when (workingConfig.tileLabelMode) {
                TileLabelMode.FOCUSED_ONLY -> "Focused Only"
                TileLabelMode.ALWAYS -> "Always"
                TileLabelMode.HIDDEN -> "Hidden"
            }
        ) {
            val values = TileLabelMode.values()
            val next = values[(workingConfig.tileLabelMode.ordinal + 1) % values.size]
            stageAndRebuild(workingConfig.copy(tileLabelMode = next))
        }

        addActionRow(
            title = "Show Row Headers",
            value = if (workingConfig.showRowHeaders) "On" else "Off"
        ) {
            stageAndRebuild(workingConfig.copy(showRowHeaders = !workingConfig.showRowHeaders))
        }

        addActionRow(
            title = "Show '+' Add Buttons",
            value = if (workingConfig.showAddButtons) "On" else "Off"
        ) {
            stageAndRebuild(workingConfig.copy(showAddButtons = !workingConfig.showAddButtons))
        }

        addActionRow(
            title = "Show Button Hints",
            value = if (workingConfig.showButtonHints) "On" else "Off"
        ) {
            stageAndRebuild(workingConfig.copy(showButtonHints = !workingConfig.showButtonHints))
        }

        settingsHintBar.visibility = if (workingConfig.showButtonHints) android.view.View.VISIBLE else android.view.View.GONE

        // 2. Manage Rows (0..N custom rows)
        addSectionHeader("MANAGE ROWS")
        addActionRow(title = "+ Add Custom Row", value = "${workingConfig.rows.size - 1} custom") {
            promptRowTitle("New Custom Row", "") { title ->
                val (updatedRows, _) = gridModel.addCustomRow(workingConfig.rows, title)
                stageAndRebuild(workingConfig.copy(rows = updatedRows))
            }
        }

        val customRows = workingConfig.rows.filterNot { it.isFavorites }
        customRows.forEachIndexed { idx, row ->
            addActionRow(
                title = row.title,
                value = "${row.items.size}/${HomeRow.MAX_APPS_PER_ROW} · Manage",
                tagKey = "row:${row.id}"
            ) {
                showRowActions(row, customRows, idx)
            }
        }

        // 3. Top-Right Quick Buttons
        addSectionHeader("TOP-RIGHT QUICK BUTTONS")
        listOf(
            QuickButtonType.NOTIFICATIONS to "Notifications Button",
            QuickButtonType.QUICK_SETTINGS to "Quick Settings Button",
            QuickButtonType.WIFI to "Wi-Fi Button",
            QuickButtonType.BLUETOOTH to "Bluetooth Button",
            QuickButtonType.ANDROID_SETTINGS to "Android Settings Button"
        ).forEach { (type, label) ->
            val enabled = type in workingConfig.quickButtons
            addActionRow(title = label, value = if (enabled) "Shown" else "Hidden") {
                val updated = if (enabled) {
                    workingConfig.quickButtons.filterNot { it == type }
                } else {
                    workingConfig.quickButtons + type
                }
                stageAndRebuild(workingConfig.copy(quickButtons = updated))
            }
        }

        // 4. Quick Settings Panel Customization
        addSectionHeader("QUICK SETTINGS PANEL")
        listOf(
            QuickSettingItemType.BRIGHTNESS to "Brightness Slider",
            QuickSettingItemType.AUTO_BRIGHTNESS to "Auto-Brightness",
            QuickSettingItemType.VOLUME to "Media Volume Slider",
            QuickSettingItemType.MUTE to "Audio Mute Toggle",
            QuickSettingItemType.WIFI to "Wi-Fi Shortcut",
            QuickSettingItemType.BLUETOOTH to "Bluetooth Shortcut",
            QuickSettingItemType.DND to "Do Not Disturb Shortcut",
            QuickSettingItemType.DEVICE_SETTINGS to "Device Settings Shortcut"
        ).forEach { (itemType, label) ->
            val enabled = itemType in workingConfig.quickSettingsItems
            addActionRow(title = label, value = if (enabled) "Shown" else "Hidden") {
                val updated = if (enabled) {
                    workingConfig.quickSettingsItems.filterNot { it == itemType }
                } else {
                    workingConfig.quickSettingsItems + itemType
                }
                stageAndRebuild(workingConfig.copy(quickSettingsItems = updated))
            }
        }

        // 5. Wallpaper (GIF / Image / AMOLED Black)
        addSectionHeader("WALLPAPER")
        addActionRow(
            title = "Pick GIF or Image Wallpaper",
            value = when (workingConfig.wallpaper.type) {
                WallpaperType.ANIMATED_GIF -> "GIF Active"
                WallpaperType.STATIC_IMAGE -> "Image Active"
                WallpaperType.DEFAULT_DARK -> "AMOLED Black"
            }
        ) {
            callbacks.onPickWallpaperRequested()
        }

        if (workingConfig.wallpaper.type != WallpaperType.DEFAULT_DARK) {
            addActionRow(title = "Reset to AMOLED Pitch-Black", value = "Clear") {
                lastFocusedTag = "Pick GIF or Image Wallpaper"
                stageAndRebuild(
                    workingConfig.copy(
                        wallpaper = workingConfig.wallpaper.copy(
                            type = WallpaperType.DEFAULT_DARK,
                            uri = null,
                            scrimAlpha = WallpaperConfig.DEFAULT_CUSTOM_SCRIM_ALPHA
                        )
                    )
                )
            }
            addScrimSliderRow()
        }

        addActionRow(
            title = "Ambient Glow",
            value = when (workingConfig.wallpaper.ambientGlowMode) {
                AmbientGlowMode.OFF -> "Off"
                AmbientGlowMode.FIXED_COLOR -> "Fixed Color"
                AmbientGlowMode.DYNAMIC -> "Dynamic (App Icon)"
            }
        ) {
            val modes = AmbientGlowMode.values()
            val nextMode = modes[(workingConfig.wallpaper.ambientGlowMode.ordinal + 1) % modes.size]
            stageAndRebuild(
                workingConfig.copy(wallpaper = workingConfig.wallpaper.copy(ambientGlowMode = nextMode))
            )
        }

        if (workingConfig.wallpaper.ambientGlowMode == AmbientGlowMode.FIXED_COLOR) {
            addActionRow(
                title = "Ambient Glow Color",
                value = AmbientGlowPresets.nameFor(workingConfig.wallpaper.ambientGlowColor),
                swatchColor = workingConfig.wallpaper.ambientGlowColor
            ) {
                showGlowColorPicker()
            }
        }

        if (workingConfig.wallpaper.ambientGlowMode != AmbientGlowMode.OFF) {
            addGlowIntensitySliderRow()
        }

        listContainer.post {
            scrollView.scrollTo(0, prevScrollY)
            var restored = false
            if (targetTag != null) {
                for (i in 0 until listContainer.childCount) {
                    val child = listContainer.getChildAt(i)
                    if (child.isFocusable && child.tag == targetTag) {
                        child.requestFocus()
                        restored = true
                        break
                    }
                }
            }
            if (!restored) {
                for (i in 0 until listContainer.childCount) {
                    val child = listContainer.getChildAt(i)
                    if (child.isFocusable) {
                        child.requestFocus()
                        break
                    }
                }
            }
        }
    }

    private fun showRowActions(row: HomeRow, customRows: List<HomeRow>, idx: Int) {
        val canMoveUp = idx > 0
        val canMoveDown = idx < customRows.lastIndex
        val options = buildList {
            add(AppOptionsDialog.OptionItem("Rename Row") {
                promptRowTitle("Rename Row", row.title) { newTitle ->
                    val updated = gridModel.renameCustomRow(workingConfig.rows, row.id, newTitle)
                    stageAndRebuild(workingConfig.copy(rows = updated))
                }
            })
            if (canMoveUp) {
                add(AppOptionsDialog.OptionItem("Move Row Up") {
                    val updated = gridModel.reorderCustomRow(workingConfig.rows, row.id, -1)
                    stageAndRebuild(workingConfig.copy(rows = updated))
                })
            }
            if (canMoveDown) {
                add(AppOptionsDialog.OptionItem("Move Row Down") {
                    val updated = gridModel.reorderCustomRow(workingConfig.rows, row.id, 1)
                    stageAndRebuild(workingConfig.copy(rows = updated))
                })
            }
            add(AppOptionsDialog.OptionItem("Delete Row", isDestructive = true) {
                lastFocusedTag = when {
                    idx + 1 < customRows.size -> "row:${customRows[idx + 1].id}"
                    idx - 1 >= 0 -> "row:${customRows[idx - 1].id}"
                    else -> "+ Add Custom Row"
                }
                val updated = gridModel.deleteCustomRow(workingConfig.rows, row.id)
                stageAndRebuild(workingConfig.copy(rows = updated))
            })
        }
        AppOptionsDialog(context, row.title, options).show()
    }

    private fun showGlowColorPicker() {
        val picker = object : Dialog(context, R.style.Theme_LiteLauncher_Dialog) {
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
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_dialog_surface)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        val header = TextView(context).apply {
            text = "Ambient Glow Color"
            textSize = 16f
            setTextColor(context.getColor(R.color.text_primary))
            setPadding(dp(4), 0, dp(4), dp(10))
        }
        root.addView(header)

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        var selectedRow: View? = null
        val currentColor = workingConfig.wallpaper.ambientGlowColor

        AmbientGlowPresets.ALL.forEach { preset ->
            val isSelected = preset.colorInt == currentColor
            val item = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.bg_option_item)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                isFocusable = true
                isClickable = true
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(6) }
                setOnClickListener {
                    picker.dismiss()
                    lastFocusedTag = "Ambient Glow Color"
                    stageAndRebuild(
                        workingConfig.copy(
                            wallpaper = workingConfig.wallpaper.copy(ambientGlowColor = preset.colorInt)
                        )
                    )
                }
            }
            item.addView(createColorDot(preset.colorInt, sizeDp = 16, endMarginDp = 10))
            val nameView = TextView(context).apply {
                text = preset.name
                textSize = 13.5f
                setTextColor(context.getColor(R.color.text_primary))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            item.addView(nameView)
            if (isSelected) {
                val badge = TextView(context).apply {
                    text = "Selected"
                    textSize = 12f
                    setTextColor(context.getColor(R.color.accent_teal))
                }
                item.addView(badge)
                selectedRow = item
            }
            container.addView(item)
        }
        scroll.addView(container)
        root.addView(scroll)

        picker.setContentView(root)
        val dm = context.resources.displayMetrics
        picker.window?.setLayout((dm.widthPixels * 0.78f).toInt(), (dm.heightPixels * 0.68f).toInt())
        picker.show()
        container.post {
            (selectedRow ?: container.getChildAt(0))?.requestFocus()
        }
    }

    private fun promptRowTitle(dialogTitle: String, initial: String, onConfirm: (String) -> Unit) {
        val input = EditText(context).apply {
            setText(initial)
            hint = "e.g. EMULATORS"
            setSingleLine(true)
        }
        AlertDialog.Builder(context)
            .setTitle(dialogTitle)
            .setView(input)
            .setPositiveButton(R.string.ok) { _, _ ->
                onConfirm(input.text?.toString().orEmpty())
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun stageAndRebuild(updated: LauncherConfig) {
        workingConfig = updated
        rebuildContent()
    }

    private fun addSectionHeader(text: String) {
        val header = TextView(context).apply {
            this.text = text
            textSize = 11f
            letterSpacing = 0.08f
            setTextColor(context.getColor(R.color.text_muted))
            setPadding(dp(4), dp(12), dp(4), dp(4))
        }
        listContainer.addView(header)
    }

    private fun addActionRow(
        title: String,
        value: String,
        tagKey: String = title,
        swatchColor: Int? = null,
        onClick: () -> Unit
    ) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_option_item)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            isFocusable = true
            isClickable = true
            tag = tagKey
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
            setOnClickListener {
                lastFocusedTag = tagKey
                onClick()
            }
        }
        val txtTitle = TextView(context).apply {
            text = title
            textSize = 13.5f
            setTextColor(context.getColor(R.color.text_primary))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        row.addView(txtTitle)
        if (swatchColor != null) {
            row.addView(createColorDot(swatchColor, sizeDp = 12, endMarginDp = 8))
        }
        val txtVal = TextView(context).apply {
            text = value
            textSize = 12.5f
            setTextColor(context.getColor(R.color.accent_teal))
        }
        row.addView(txtVal)
        listContainer.addView(row)
    }

    private fun createColorDot(colorInt: Int, sizeDp: Int, endMarginDp: Int): View =
        View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)).apply {
                marginEnd = dp(endMarginDp)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(colorInt)
                setStroke(dp(1), 0x80FFFFFF.toInt())
            }
        }

    private fun addGlowIntensitySliderRow() {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_option_item)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }
        val minPct = (WallpaperConfig.MIN_GLOW_INTENSITY * 100f).roundToInt()
        val maxPct = (WallpaperConfig.MAX_GLOW_INTENSITY * 100f).roundToInt()
        val currentPct = (workingConfig.wallpaper.clampedGlowIntensity * 100f).roundToInt().coerceIn(minPct, maxPct)
        val label = TextView(context).apply {
            text = "Ambient Glow Intensity: $currentPct%"
            textSize = 13f
            setTextColor(context.getColor(R.color.text_primary))
        }
        val seek = SeekBar(context).apply {
            max = maxPct - minPct
            progress = currentPct - minPct
            isFocusable = true
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    val pct = value + minPct
                    label.text = "Ambient Glow Intensity: $pct%"
                    if (fromUser) {
                        val intensity = (pct / 100f).coerceIn(
                            WallpaperConfig.MIN_GLOW_INTENSITY,
                            WallpaperConfig.MAX_GLOW_INTENSITY
                        )
                        workingConfig = workingConfig.copy(
                            wallpaper = workingConfig.wallpaper.copy(ambientGlowIntensity = intensity)
                        )
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        container.addView(label)
        container.addView(seek)
        listContainer.addView(container)
    }

    private fun addScrimSliderRow() {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_option_item)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }
        val pct = (workingConfig.wallpaper.scrimAlpha * 100f).roundToInt()
        val label = TextView(context).apply {
            text = "Wallpaper Readability Scrim: $pct%"
            textSize = 13f
            setTextColor(context.getColor(R.color.text_primary))
        }
        val seek = SeekBar(context).apply {
            max = 85
            progress = pct.coerceIn(0, 85)
            isFocusable = true
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    label.text = "Wallpaper Readability Scrim: $value%"
                    if (fromUser) {
                        val alpha = (value / 100f).coerceIn(WallpaperConfig.MIN_SCRIM, WallpaperConfig.MAX_SCRIM)
                        workingConfig = workingConfig.copy(wallpaper = workingConfig.wallpaper.copy(scrimAlpha = alpha))
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        container.addView(label)
        container.addView(seek)
        listContainer.addView(container)
    }

    private fun dp(v: Int): Int = (v * density).toInt()
}
