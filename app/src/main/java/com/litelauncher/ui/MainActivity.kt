package com.litelauncher.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import com.litelauncher.R
import com.litelauncher.core.DisplayRouter
import com.litelauncher.core.FocusNavigator
import com.litelauncher.core.HomeGridModel
import com.litelauncher.data.AppRepository
import com.litelauncher.data.ConfigStore
import com.litelauncher.data.IconCache
import com.litelauncher.model.AmbientGlowMode
import com.litelauncher.model.AmbientGlowPresets
import com.litelauncher.model.AppEntry
import com.litelauncher.model.FocusState
import com.litelauncher.model.FocusTarget
import com.litelauncher.model.HomeRow
import com.litelauncher.model.LauncherConfig
import com.litelauncher.model.QuickButtonType
import com.litelauncher.model.RowItem
import com.litelauncher.model.WallpaperConfig
import com.litelauncher.model.WallpaperType
import com.litelauncher.system.LiteNotificationListener
import com.litelauncher.system.QuickSettingsController
import com.litelauncher.system.WallpaperLoader
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

class MainActivity : Activity(), HomeRowsView.Listener {

    private lateinit var wallpaperImage: ImageView
    private lateinit var wallpaperScrim: View
    private lateinit var ambientGlowView: View
    private lateinit var topBarView: TopBarView
    private lateinit var txtMoveBanner: TextView
    private lateinit var homeRowsView: HomeRowsView
    private lateinit var homeHintBar: ButtonHintBar

    private lateinit var configStore: ConfigStore
    private lateinit var appRepository: AppRepository
    private lateinit var iconCache: IconCache
    private lateinit var wallpaperLoader: WallpaperLoader
    private lateinit var quickSettingsController: QuickSettingsController

    private val gridModel = HomeGridModel()
    private val focusNavigator = FocusNavigator(gridModel)
    private val displayRouter = DisplayRouter()
    private val ioExecutor = Executors.newSingleThreadExecutor()

    private var config: LauncherConfig = LauncherConfig.defaultBlankSlate()
    private var allApps: List<AppEntry> = emptyList()
    private var appsByPackage: Map<String, AppEntry> = emptyMap()
    private var focusState: FocusState = FocusState.Idle(FocusTarget.RowSlot(HomeRow.FAVORITES_ID, 0))
    private var activeSettingsDialog: SettingsDialog? = null
    private var activeFolderDialog: FolderDialog? = null
    private var activeFolderContext: Pair<String, String>? = null

    private var confirmDownOnHome = false
    private var confirmLongPressConsumed = false
    private var lastStickMoveMs = 0L
    private var lastFocusedAccentColor: Int = AmbientGlowPresets.DEFAULT_COLOR

    private val systemStatusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_TIME_TICK, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> {
                    topBarView.refreshClock()
                }
                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                        status == BatteryManager.BATTERY_STATUS_FULL
                    if (level >= 0) {
                        topBarView.updateBattery((level * 100) / scale, charging)
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        applyImmersiveSystemBars()

        wallpaperImage = findViewById(R.id.wallpaperImage)
        wallpaperScrim = findViewById(R.id.wallpaperScrim)
        ambientGlowView = findViewById(R.id.ambientGlowView)
        topBarView = findViewById(R.id.topBarView)
        txtMoveBanner = findViewById(R.id.txtMoveBanner)
        homeRowsView = findViewById(R.id.homeRowsView)
        homeHintBar = findViewById(R.id.homeHintBar)

        configStore = ConfigStore(File(filesDir, "launcher_config.json"))
        appRepository = AppRepository(this)
        iconCache = IconCache(this)
        wallpaperLoader = WallpaperLoader(this)
        quickSettingsController = QuickSettingsController(this)

        homeRowsView.bindDependencies(iconCache, this)
        topBarView.setOnActionClickListener { action, index ->
            focusState = FocusState.Idle(FocusTarget.TopBar(index))
            syncFocusUI()
            executeTopBarAction(action)
        }

        // Load config off main thread, then load installed apps
        ioExecutor.execute {
            val loaded = configStore.load()
            runOnUiThread {
                config = loaded
                focusState = FocusState.Idle(
                    focusNavigator.defaultFocus(config.rows, config.favoritesPosition)
                )
                renderAll(reloadWallpaper = true)
                refreshInstalledApps()
            }
        }

        appRepository.registerPackageChanges {
            iconCache.evictAll()
            refreshInstalledApps()
        }
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveSystemBars()
        topBarView.refreshClock()
        wallpaperLoader.resume()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        val stickyBattery = registerReceiver(systemStatusReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        if (stickyBattery != null) {
            systemStatusReceiver.onReceive(this, stickyBattery)
        }
        LiteNotificationListener.setObserver { refreshNotificationDot() }
        refreshNotificationDot()
    }

    override fun onPause() {
        LiteNotificationListener.setObserver(null)
        confirmDownOnHome = false
        confirmLongPressConsumed = false
        wallpaperLoader.pause()
        runCatching { unregisterReceiver(systemStatusReceiver) }
        super.onPause()
    }

    override fun onStop() {
        wallpaperLoader.pause()
        super.onStop()
    }

    override fun onDestroy() {
        wallpaperLoader.shutdown()
        appRepository.shutdown()
        iconCache.shutdown()
        ioExecutor.shutdownNow()
        super.onDestroy()
    }

    @Deprecated("Uses standard Activity SAF callback without extra ActivityX dependency")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PICK_WALLPAPER && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            runCatching {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val mime = contentResolver.getType(uri).orEmpty().lowercase()
            val wpType = if (mime.contains("gif") || uri.toString().lowercase().endsWith(".gif")) {
                WallpaperType.ANIMATED_GIF
            } else {
                WallpaperType.STATIC_IMAGE
            }
            val scrim = if (config.wallpaper.type == WallpaperType.DEFAULT_DARK) {
                WallpaperConfig.DEFAULT_CUSTOM_SCRIM_ALPHA
            } else {
                config.wallpaper.scrimAlpha
            }
            val pickedWp = config.wallpaper.copy(type = wpType, uri = uri.toString(), scrimAlpha = scrim)
            val openSettings = activeSettingsDialog
            if (openSettings != null && openSettings.isShowing) {
                openSettings.applyPickedWallpaper(pickedWp)
            } else {
                updateConfig(config.copy(wallpaper = pickedWp), reloadWallpaper = true)
            }
        }
    }

    // --- Controller Input (D-pad, Left Stick, Short/Long A, X/Menu, B) ---

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> { handleDirection(FocusNavigator.Direction.UP); return true }
            KeyEvent.KEYCODE_DPAD_DOWN -> { handleDirection(FocusNavigator.Direction.DOWN); return true }
            KeyEvent.KEYCODE_DPAD_LEFT -> { handleDirection(FocusNavigator.Direction.LEFT); return true }
            KeyEvent.KEYCODE_DPAD_RIGHT -> { handleDirection(FocusNavigator.Direction.RIGHT); return true }
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (event.repeatCount == 0) {
                    confirmDownOnHome = true
                    confirmLongPressConsumed = false
                    event.startTracking()
                }
                return true
            }
            KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BUTTON_START -> {
                if (event.repeatCount == 0) {
                    openFocusedTileOptions()
                }
                return true
            }
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> {
                handleBackAction()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyLongPress(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BUTTON_A ||
            keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
            keyCode == KeyEvent.KEYCODE_ENTER
        ) {
            confirmLongPressConsumed = true
            openFocusedTileOptions()
            return true
        }
        return super.onKeyLongPress(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BUTTON_A ||
            keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
            keyCode == KeyEvent.KEYCODE_ENTER
        ) {
            val shouldActivate = confirmDownOnHome && !confirmLongPressConsumed
            confirmDownOnHome = false
            confirmLongPressConsumed = false
            if (shouldActivate) {
                activateFocusedTarget()
            }
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if ((event.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK &&
            event.action == MotionEvent.ACTION_MOVE
        ) {
            val now = SystemClock.uptimeMillis()
            if (now - lastStickMoveMs < STICK_REPEAT_MS) return true

            val x = dominantAxis(event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_HAT_X))
            val y = dominantAxis(event.getAxisValue(MotionEvent.AXIS_Y), event.getAxisValue(MotionEvent.AXIS_HAT_Y))

            val dir = when {
                abs(x) >= STICK_DEADZONE && abs(x) >= abs(y) ->
                    if (x < 0f) FocusNavigator.Direction.LEFT else FocusNavigator.Direction.RIGHT
                abs(y) >= STICK_DEADZONE ->
                    if (y < 0f) FocusNavigator.Direction.UP else FocusNavigator.Direction.DOWN
                else -> null
            }
            if (dir != null) {
                lastStickMoveMs = now
                handleDirection(dir)
                return true
            }
        }
        return super.dispatchGenericMotionEvent(event)
    }

    // --- HomeRowsView.Listener (Touch parity) ---

    override fun onTileTap(row: HomeRow, slotIndex: Int, item: RowItem?) {
        val current = focusState
        if (current is FocusState.MoveMode) {
            // Touch-tap destination in Move mode: move/swap then commit
            val res = if (current.currentTarget.rowId == row.id) {
                val delta = slotIndex - current.currentTarget.slotIndex
                gridModel.movePackageInRow(config.rows, row.id, current.currentTarget.slotIndex, delta)
            } else {
                gridModel.transferOrSwapAcrossRows(
                    config.rows,
                    current.currentTarget.rowId,
                    current.currentTarget.slotIndex,
                    row.id,
                    slotIndex
                )
            }
            if (res != null) {
                config = config.copy(rows = res.first)
                focusState = FocusState.Idle(FocusTarget.RowSlot(row.id, res.second))
            } else {
                focusState = FocusState.Idle(current.currentTarget)
            }
            persistConfigAsync(config)
            renderAll(reloadWallpaper = false)
            return
        }

        // Sync controller focus to tapped slot, then execute immediately
        focusState = FocusState.Idle(FocusTarget.RowSlot(row.id, slotIndex))
        syncFocusUI()
        when (item) {
            null -> openAppDrawer(assignToRow = row)
            is RowItem.App -> launchAppOnCurrentDisplay(item.packageName)
            is RowItem.Folder -> openFolderDialog(row.id, item)
        }
    }

    override fun onTileLongPress(row: HomeRow, slotIndex: Int, item: RowItem?) {
        if (focusState is FocusState.MoveMode) return
        focusState = FocusState.Idle(FocusTarget.RowSlot(row.id, slotIndex))
        syncFocusUI()
        when (item) {
            null -> openEmptyRowOptions(row)
            is RowItem.App -> openHomeAppOptions(row, slotIndex, item.packageName)
            is RowItem.Folder -> openFolderTileOptions(row, slotIndex, item)
        }
    }

    override fun onAddRowClicked() {
        focusState = FocusState.Idle(FocusTarget.AddRowButton)
        syncFocusUI()
        promptNewOrRenameRow("New Custom Row", "") { title ->
            val (updatedRows, newRow) = gridModel.addCustomRow(config.rows, title)
            focusState = FocusState.Idle(FocusTarget.RowSlot(newRow.id, 0))
            updateConfig(config.copy(rows = updatedRows), reloadWallpaper = false)
        }
    }

    override fun onFocusedAccentChanged(accentColor: Int) {
        lastFocusedAccentColor = accentColor
        if (config.wallpaper.ambientGlowMode == AmbientGlowMode.DYNAMIC) {
            applyAmbientGlow()
        }
    }

    // --- Core Actions ---

    private fun handleDirection(direction: FocusNavigator.Direction) {
        when (val state = focusState) {
            is FocusState.Idle -> {
                val next = focusNavigator.moveFocus(
                    current = state.target,
                    direction = direction,
                    rows = config.rows,
                    favoritesPosition = config.favoritesPosition,
                    topBarButtonCount = topBarView.buttonCount,
                    showAddButtons = config.showAddButtons,
                    rowStackOrder = config.rowStackOrder
                )
                focusState = FocusState.Idle(next)
                syncFocusUI()
            }
            is FocusState.MoveMode -> {
                val (updatedRows, nextState) = focusNavigator.stepMoveMode(
                    state = state,
                    direction = direction,
                    rows = config.rows,
                    favoritesPosition = config.favoritesPosition,
                    rowStackOrder = config.rowStackOrder
                )
                config = config.copy(rows = updatedRows)
                focusState = nextState
                renderAll(reloadWallpaper = false)
            }
        }
    }

    private fun activateFocusedTarget() {
        when (val state = focusState) {
            is FocusState.MoveMode -> {
                focusState = FocusState.Idle(state.currentTarget)
                persistConfigAsync(config)
                renderAll(reloadWallpaper = false)
            }
            is FocusState.Idle -> when (val target = state.target) {
                is FocusTarget.TopBar -> {
                    topBarView.actionAt(target.buttonIndex)?.let { executeTopBarAction(it) }
                }
                is FocusTarget.AddRowButton -> {
                    onAddRowClicked()
                }
                is FocusTarget.RowSlot -> {
                    val row = config.rows.firstOrNull { it.id == target.rowId } ?: return
                    when (val item = row.items.getOrNull(target.slotIndex)) {
                        null -> openAppDrawer(assignToRow = row)
                        is RowItem.App -> launchAppOnCurrentDisplay(item.packageName)
                        is RowItem.Folder -> openFolderDialog(row.id, item)
                    }
                }
            }
        }
    }

    private fun handleBackAction() {
        val state = focusState
        if (state is FocusState.MoveMode) {
            config = config.copy(rows = state.originalRows)
            val restored = focusNavigator.clampTarget(
                state.currentTarget,
                config.rows,
                config.favoritesPosition,
                topBarView.buttonCount,
                config.showAddButtons,
                config.rowStackOrder
            )
            focusState = FocusState.Idle(restored)
            renderAll(reloadWallpaper = false)
        }
    }

    private fun openFocusedTileOptions() {
        val state = focusState as? FocusState.Idle ?: return
        val slot = state.target as? FocusTarget.RowSlot ?: return
        val row = config.rows.firstOrNull { it.id == slot.rowId } ?: return
        when (val item = row.items.getOrNull(slot.slotIndex)) {
            null -> openEmptyRowOptions(row)
            is RowItem.App -> openHomeAppOptions(row, slot.slotIndex, item.packageName)
            is RowItem.Folder -> openFolderTileOptions(row, slot.slotIndex, item)
        }
    }

    private fun openHomeAppOptions(row: HomeRow, slotIndex: Int, packageName: String) {
        val app = appsByPackage[packageName]
        val title = app?.label ?: packageName
        val options = buildList {
            if (displayRouter.hasAlternateDisplay(this@MainActivity)) {
                val label = if (displayRouter.isLauncherOnDefaultDisplay(this@MainActivity)) {
                    getString(R.string.action_launch_other_screen)
                } else {
                    getString(R.string.action_launch_top_screen)
                }
                add(AppOptionsDialog.OptionItem(label) {
                    launchAppOnAlternateDisplay(packageName)
                })
            }
            add(AppOptionsDialog.OptionItem(getString(R.string.action_move)) {
                focusState = FocusState.MoveMode(
                    movingItem = RowItem.App(packageName),
                    currentTarget = FocusTarget.RowSlot(row.id, slotIndex),
                    originalRows = config.rows
                )
                renderAll(reloadWallpaper = false)
            })
            add(AppOptionsDialog.OptionItem(getString(R.string.action_remove_from_row)) {
                val updatedRows = gridModel.removePackageFromRow(config.rows, row.id, packageName)
                updateConfig(config.copy(rows = updatedRows), reloadWallpaper = false)
            })
            add(AppOptionsDialog.OptionItem(getString(R.string.action_app_info)) {
                openSystemAppInfo(packageName)
            })
        }
        AppOptionsDialog(this, title, options).show()
    }

    private fun openEmptyRowOptions(row: HomeRow) {
        val options = buildList {
            add(AppOptionsDialog.OptionItem(getString(R.string.action_add_app)) {
                openAppDrawer(assignToRow = row)
            })
            if (!row.isFavorites) {
                add(AppOptionsDialog.OptionItem("Add Folder") {
                    promptFolderTitle("New Folder", "") { title ->
                        when (val res = gridModel.addFolderToRow(config.rows, row.id, title)) {
                            is HomeGridModel.AddFolderResult.Updated -> {
                                focusState = FocusState.Idle(FocusTarget.RowSlot(row.id, res.slotIndex))
                                updateConfig(config.copy(rows = res.rows), reloadWallpaper = false)
                                openFolderMultiSelectPicker(row.id, res.folder, openFolderAfterConfirm = true)
                            }
                            is HomeGridModel.AddFolderResult.RowFull -> {
                                Toast.makeText(
                                    this@MainActivity,
                                    "Row is full (${HomeRow.MAX_APPS_PER_ROW}/${HomeRow.MAX_APPS_PER_ROW})",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                            else -> Unit
                        }
                    }
                })
                add(AppOptionsDialog.OptionItem(getString(R.string.action_rename_row)) {
                    promptNewOrRenameRow("Rename Row", row.title) { newTitle ->
                        val updated = gridModel.renameCustomRow(config.rows, row.id, newTitle)
                        updateConfig(config.copy(rows = updated), reloadWallpaper = false)
                    }
                })
                add(AppOptionsDialog.OptionItem(getString(R.string.action_delete_row), isDestructive = true) {
                    val updated = gridModel.deleteCustomRow(config.rows, row.id)
                    updateConfig(config.copy(rows = updated), reloadWallpaper = false)
                })
            }
        }
        AppOptionsDialog(this, row.title, options).show()
    }

    private fun openFolderTileOptions(row: HomeRow, slotIndex: Int, folder: RowItem.Folder) {
        val options = listOf(
            AppOptionsDialog.OptionItem("Open Folder") {
                openFolderDialog(row.id, folder)
            },
            AppOptionsDialog.OptionItem("Rename Folder") {
                promptFolderTitle("Rename Folder", folder.title) { newTitle ->
                    val updated = gridModel.renameFolder(config.rows, row.id, folder.id, newTitle)
                    updateConfig(config.copy(rows = updated), reloadWallpaper = false)
                }
            },
            AppOptionsDialog.OptionItem(getString(R.string.action_move)) {
                focusState = FocusState.MoveMode(
                    movingItem = folder,
                    currentTarget = FocusTarget.RowSlot(row.id, slotIndex),
                    originalRows = config.rows
                )
                renderAll(reloadWallpaper = false)
            },
            AppOptionsDialog.OptionItem("Delete Folder", isDestructive = true) {
                confirmAndDeleteFolder(row.id, folder)
            }
        )
        AppOptionsDialog(this, folder.title, options).show()
    }

    private fun confirmAndDeleteFolder(rowId: String, folder: RowItem.Folder) {
        if (folder.isEmpty) {
            val updated = gridModel.deleteFolder(config.rows, rowId, folder.id)
            updateConfig(config.copy(rows = updated), reloadWallpaper = false)
            return
        }
        val count = folder.packages.size
        val noun = if (count == 1) "shortcut" else "shortcuts"
        AlertDialog.Builder(this)
            .setTitle("Delete '${folder.title}'?")
            .setMessage("Remove this folder and its $count $noun from Home? Apps stay installed.")
            .setPositiveButton("Delete") { _, _ ->
                val updated = gridModel.deleteFolder(config.rows, rowId, folder.id)
                updateConfig(config.copy(rows = updated), reloadWallpaper = false)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun openFolderDialog(rowId: String, folder: RowItem.Folder) {
        activeFolderDialog?.dismiss()
        val dialog = FolderDialog(
            context = this,
            rowId = rowId,
            initialFolder = folder,
            appsByPackage = appsByPackage,
            iconCache = iconCache,
            showButtonHints = config.showButtonHints,
            showAddButtons = config.showAddButtons,
            callbacks = object : FolderDialog.Callbacks {
                override fun onLaunchApp(packageName: String) {
                    launchAppOnCurrentDisplay(packageName)
                }

                override fun onAppOptions(
                    rowId: String,
                    folder: RowItem.Folder,
                    slotIndex: Int,
                    packageName: String,
                    onStartMove: () -> Unit
                ) {
                    openFolderAppOptions(rowId, folder, packageName, onStartMove)
                }

                override fun onAddAppsRequested(rowId: String, folder: RowItem.Folder) {
                    openFolderMultiSelectPicker(rowId, folder, openFolderAfterConfirm = false)
                }

                override fun onRenameFolderRequested(rowId: String, folder: RowItem.Folder) {
                    promptFolderTitle("Rename Folder", folder.title) { newTitle ->
                        val updated = gridModel.renameFolder(config.rows, rowId, folder.id, newTitle)
                        updateConfig(config.copy(rows = updated), reloadWallpaper = false)
                    }
                }

                override fun onReorderCommitted(rowId: String, folderId: String, newPackages: List<String>) {
                    val updatedRows = config.rows.map { row ->
                        if (row.id != rowId) row
                        else row.copy(items = row.items.map { item ->
                            if (item is RowItem.Folder && item.id == folderId) item.copy(packages = newPackages) else item
                        })
                    }
                    updateConfig(config.copy(rows = updatedRows), reloadWallpaper = false)
                }
            }
        )
        dialog.setOnDismissListener {
            if (activeFolderDialog === dialog) {
                activeFolderDialog = null
                activeFolderContext = null
            }
        }
        activeFolderDialog = dialog
        activeFolderContext = rowId to folder.id
        dialog.show()
    }

    private fun allPlacedPackages(): Set<String> = buildSet {
        config.rows.forEach { row ->
            row.items.forEach { item ->
                when (item) {
                    is RowItem.App -> add(item.packageName)
                    is RowItem.Folder -> addAll(item.packages)
                }
            }
        }
    }

    private fun openFolderMultiSelectPicker(
        rowId: String,
        folder: RowItem.Folder,
        openFolderAfterConfirm: Boolean
    ) {
        AppDrawerDialog(
            context = this,
            apps = allApps,
            iconCache = iconCache,
            showButtonHints = config.showButtonHints,
            lockedPackages = allPlacedPackages(),
            multiSelectConfig = AppDrawerDialog.MultiSelectConfig(
                titlePrefix = "Add to ${folder.title}",
                maxTotal = RowItem.Folder.MAX_APPS_PER_FOLDER,
                existingFolderCount = folder.packages.size,
                onConfirm = { pickedPackages ->
                    if (pickedPackages.isNotEmpty()) {
                        val updated = gridModel.addPackagesToFolder(config.rows, rowId, folder.id, pickedPackages)
                        updateConfig(config.copy(rows = updated), reloadWallpaper = false)
                    }
                    if (openFolderAfterConfirm) {
                        val refreshed = config.rows.firstOrNull { it.id == rowId }?.findFolder(folder.id)
                        if (refreshed != null) openFolderDialog(rowId, refreshed)
                    }
                }
            )
        ).show()
    }

    private fun openFolderAppOptions(
        rowId: String,
        folder: RowItem.Folder,
        packageName: String,
        onStartMove: () -> Unit
    ) {
        val app = appsByPackage[packageName]
        val title = app?.label ?: packageName
        val options = buildList {
            if (displayRouter.hasAlternateDisplay(this@MainActivity)) {
                val label = if (displayRouter.isLauncherOnDefaultDisplay(this@MainActivity)) {
                    getString(R.string.action_launch_other_screen)
                } else {
                    getString(R.string.action_launch_top_screen)
                }
                add(AppOptionsDialog.OptionItem(label) {
                    activeFolderDialog?.dismiss()
                    launchAppOnAlternateDisplay(packageName)
                })
            }
            add(AppOptionsDialog.OptionItem(getString(R.string.action_move)) {
                onStartMove()
            })
            add(AppOptionsDialog.OptionItem("Move to Row…") {
                val entry = app ?: AppEntry(
                    packageName = packageName,
                    activityName = "",
                    label = title,
                    isSystemApp = false
                )
                openRowPickerForApp(entry)
            })
            add(AppOptionsDialog.OptionItem("Remove from Folder") {
                val updated = gridModel.removePackageFromFolder(config.rows, rowId, folder.id, packageName)
                updateConfig(config.copy(rows = updated), reloadWallpaper = false)
            })
            add(AppOptionsDialog.OptionItem(getString(R.string.action_app_info)) {
                openSystemAppInfo(packageName)
            })
        }
        AppOptionsDialog(this, title, options).show()
    }

    private fun promptFolderTitle(title: String, initial: String, onConfirm: (String) -> Unit) {
        val input = EditText(this).apply {
            setText(initial)
            hint = "e.g. Retro"
            setSingleLine(true)
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(input)
            .setPositiveButton(R.string.ok) { _, _ -> onConfirm(input.text?.toString().orEmpty()) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun executeTopBarAction(action: TopBarView.TopBarAction) {
        when (action) {
            TopBarView.TopBarAction.AppDrawer -> openAppDrawer(assignToRow = null)
            TopBarView.TopBarAction.Settings -> openSettings()
            is TopBarView.TopBarAction.Quick -> when (action.type) {
                QuickButtonType.NOTIFICATIONS -> openLocalNotifications()
                QuickButtonType.QUICK_SETTINGS -> openLocalQuickSettings()
                QuickButtonType.WIFI -> quickSettingsController.openWifiPanel()
                QuickButtonType.BLUETOOTH -> quickSettingsController.openBluetoothSettings()
                QuickButtonType.ANDROID_SETTINGS -> quickSettingsController.openDeviceSettings()
            }
        }
    }

    private fun openAppDrawer(assignToRow: HomeRow?) {
        AppDrawerDialog(
            context = this,
            apps = allApps,
            iconCache = iconCache,
            showButtonHints = config.showButtonHints,
            assignToRowTarget = assignToRow,
            lockedPackages = if (assignToRow != null) allPlacedPackages() else emptySet(),
            onAppPrimaryAction = { app ->
                if (assignToRow != null) {
                    assignAppToRow(app.packageName, assignToRow.id)
                } else {
                    launchAppOnCurrentDisplay(app.packageName)
                }
            },
            onAppOptionsRequested = { app ->
                openDrawerAppOptions(app)
            }
        ).show()
    }

    private fun openDrawerAppOptions(app: AppEntry) {
        val options = buildList {
            add(AppOptionsDialog.OptionItem(getString(R.string.action_add_to_row)) {
                openRowPickerForApp(app)
            })
            if (displayRouter.hasAlternateDisplay(this@MainActivity)) {
                val label = if (displayRouter.isLauncherOnDefaultDisplay(this@MainActivity)) {
                    getString(R.string.action_launch_other_screen)
                } else {
                    getString(R.string.action_launch_top_screen)
                }
                add(AppOptionsDialog.OptionItem(label) {
                    launchAppOnAlternateDisplay(app.packageName)
                })
            }
            add(AppOptionsDialog.OptionItem(getString(R.string.action_app_info)) {
                openSystemAppInfo(app.packageName)
            })
        }
        AppOptionsDialog(this, app.label, options).show()
    }

    private fun openRowPickerForApp(app: AppEntry) {
        val options = buildList {
            config.rows.forEach { row ->
                val alreadyHere = app.packageName in row.packages
                val status = when {
                    alreadyHere -> "Already here"
                    row.isFull -> "Full (${row.items.size}/${HomeRow.MAX_APPS_PER_ROW})"
                    else -> "${row.items.size}/${HomeRow.MAX_APPS_PER_ROW}"
                }
                add(
                    AppOptionsDialog.OptionItem(
                        label = "${row.title}  ($status)",
                        enabled = !row.isFull && !alreadyHere
                    ) {
                        assignAppToRow(app.packageName, row.id)
                    }
                )
            }
            add(AppOptionsDialog.OptionItem(getString(R.string.action_new_row)) {
                promptNewOrRenameRow("New Custom Row", "") { title ->
                    val (withRow, newRow) = gridModel.addCustomRow(config.rows, title)
                    when (val res = gridModel.addOrMovePackageToRow(withRow, app.packageName, newRow.id)) {
                        is HomeGridModel.AddResult.Updated -> {
                            updateConfig(config.copy(rows = res.rows), reloadWallpaper = false)
                        }
                        else -> updateConfig(config.copy(rows = withRow), reloadWallpaper = false)
                    }
                }
            })
        }
        AppOptionsDialog(this, "Add ${app.label} to Row", options).show()
    }

    private fun assignAppToRow(packageName: String, targetRowId: String) {
        when (val res = gridModel.addOrMovePackageToRow(config.rows, packageName, targetRowId)) {
            is HomeGridModel.AddResult.Updated -> {
                updateConfig(config.copy(rows = res.rows), reloadWallpaper = false)
            }
            is HomeGridModel.AddResult.RowFull -> {
                Toast.makeText(this, "Row is full (${HomeRow.MAX_APPS_PER_ROW}/${HomeRow.MAX_APPS_PER_ROW})", Toast.LENGTH_SHORT).show()
            }
            is HomeGridModel.AddResult.RowNotFound -> Unit
        }
    }

    private fun openSettings() {
        val dialog = SettingsDialog(
            context = this,
            initialConfig = config,
            gridModel = gridModel,
            callbacks = object : SettingsDialog.Callbacks {
                override fun onSaveConfig(savedConfig: LauncherConfig) {
                    val wpChanged = savedConfig.wallpaper.uri != config.wallpaper.uri ||
                        savedConfig.wallpaper.type != config.wallpaper.type
                    updateConfig(savedConfig, reloadWallpaper = wpChanged)
                }

                override fun onPickWallpaperRequested() {
                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "image/*"
                        putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/gif", "image/png", "image/jpeg", "image/webp"))
                    }
                    @Suppress("DEPRECATION")
                    startActivityForResult(intent, REQ_PICK_WALLPAPER)
                }
            }
        )
        dialog.setOnDismissListener { activeSettingsDialog = null }
        activeSettingsDialog = dialog
        dialog.show()
    }

    private fun promptNewOrRenameRow(title: String, initial: String, onConfirm: (String) -> Unit) {
        val input = EditText(this).apply {
            setText(initial)
            hint = "e.g. EMULATORS"
            setSingleLine(true)
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(input)
            .setPositiveButton(R.string.ok) { _, _ -> onConfirm(input.text?.toString().orEmpty()) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun openLocalNotifications() {
        NotificationsDialog(
            hostActivity = this,
            iconCache = iconCache,
            displayRouter = displayRouter,
            showButtonHints = config.showButtonHints,
            onNotificationsChanged = { refreshNotificationDot() }
        ).show()
    }

    private fun openLocalQuickSettings() {
        QuickSettingsDialog(
            context = this,
            enabledItems = config.quickSettingsItems,
            showButtonHints = config.showButtonHints,
            controller = quickSettingsController
        ).show()
    }

    private fun refreshNotificationDot() {
        val hasUnread = LiteNotificationListener.isConnected &&
            LiteNotificationListener.hasActiveNotifications(this)
        topBarView.setHasUnreadNotifications(hasUnread)
    }

    private fun launchAppOnCurrentDisplay(packageName: String) {
        displayRouter.launchOnCurrentDisplay(this, packageName)
    }

    private fun launchAppOnAlternateDisplay(packageName: String) {
        val res = displayRouter.launchOnAlternateDisplay(this, packageName)
        if (res == DisplayRouter.LaunchResult.FALLBACK_CURRENT_DISPLAY) {
            Toast.makeText(this, R.string.launch_top_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openSystemAppInfo(packageName: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(intent) }
    }

    private fun refreshInstalledApps() {
        appRepository.loadAppsAsync { apps ->
            allApps = apps
            appsByPackage = apps.associateBy { it.packageName }
            val prunedRows = gridModel.pruneUninstalled(config.rows, appsByPackage.keys)
            if (prunedRows != config.rows) {
                config = config.copy(rows = prunedRows)
                persistConfigAsync(config)
            }
            renderAll(reloadWallpaper = false)
        }
    }

    private fun updateConfig(updated: LauncherConfig, reloadWallpaper: Boolean) {
        config = updated
        persistConfigAsync(updated)
        renderAll(reloadWallpaper = reloadWallpaper)
    }

    private fun persistConfigAsync(snapshot: LauncherConfig) {
        ioExecutor.execute {
            runCatching { configStore.save(snapshot) }
        }
    }

    private fun renderAll(reloadWallpaper: Boolean) {
        val isMove = focusState is FocusState.MoveMode
        txtMoveBanner.visibility = if (isMove) View.VISIBLE else View.GONE

        val topFocusedIdx = ((focusState as? FocusState.Idle)?.target as? FocusTarget.TopBar)?.buttonIndex
        topBarView.renderButtons(config.quickButtons, topFocusedIdx)

        // Clamp current focus target in case rows/buttons changed
        focusState = when (val st = focusState) {
            is FocusState.Idle -> FocusState.Idle(
                focusNavigator.clampTarget(st.target, config.rows, config.favoritesPosition, topBarView.buttonCount, config.showAddButtons, config.rowStackOrder)
            )
            is FocusState.MoveMode -> st
        }

        homeRowsView.render(config, appsByPackage, focusState)
        updateHomeHintBar()
        refreshActiveFolderDialog()
        wallpaperScrim.alpha = config.wallpaper.clampedScrimAlpha
        applyAmbientGlow()

        if (reloadWallpaper) {
            val dm = resources.displayMetrics
            wallpaperLoader.apply(
                config = config.wallpaper,
                targetView = wallpaperImage,
                maxWidthPx = dm.widthPixels,
                maxHeightPx = dm.heightPixels,
                onErrorFallback = {
                    Toast.makeText(this, R.string.wallpaper_load_error, Toast.LENGTH_SHORT).show()
                    if (config.wallpaper.type != WallpaperType.DEFAULT_DARK) {
                        config = config.copy(
                            wallpaper = config.wallpaper.copy(
                                type = WallpaperType.DEFAULT_DARK,
                                uri = null,
                                scrimAlpha = WallpaperConfig.DEFAULT_CUSTOM_SCRIM_ALPHA
                            )
                        )
                        wallpaperScrim.alpha = 0f
                        persistConfigAsync(config)
                    }
                }
            )
        }
    }

    private fun syncFocusUI() {
        val topFocusedIdx = ((focusState as? FocusState.Idle)?.target as? FocusTarget.TopBar)?.buttonIndex
        topBarView.updateFocus(topFocusedIdx)
        homeRowsView.updateFocusVisuals(focusState, scrollToFocused = true)
        updateHomeHintBar()
    }

    private fun updateHomeHintBar() {
        if (!config.showButtonHints) {
            homeHintBar.visibility = View.GONE
            return
        }
        homeHintBar.visibility = View.VISIBLE
        val hints: List<Pair<String, String>> = when (val st = focusState) {
            is FocusState.MoveMode -> listOf("✚" to "Move", "A" to "Place", "B" to "Cancel")
            is FocusState.Idle -> when (val t = st.target) {
                is FocusTarget.TopBar -> listOf("A" to "Open")
                is FocusTarget.AddRowButton -> listOf("A" to "Add Row")
                is FocusTarget.RowSlot -> {
                    val row = config.rows.firstOrNull { it.id == t.rowId }
                    when (row?.items?.getOrNull(t.slotIndex)) {
                        is RowItem.App -> listOf("A" to "Launch", "X" to "Options")
                        is RowItem.Folder -> listOf("A" to "Open Folder", "X" to "Options")
                        null -> if (row != null && !row.isFavorites) {
                            listOf("A" to "Add App", "X" to "Row Options")
                        } else {
                            listOf("A" to "Add App")
                        }
                    }
                }
            }
        }
        homeHintBar.setHints(hints)
    }

    private fun refreshActiveFolderDialog() {
        val dlg = activeFolderDialog ?: return
        val (rowId, folderId) = activeFolderContext ?: return
        val updatedFolder = config.rows.firstOrNull { it.id == rowId }?.findFolder(folderId)
        if (updatedFolder != null && dlg.isShowing) {
            dlg.updateFolder(updatedFolder)
        } else {
            dlg.dismiss()
        }
    }

    private fun applyAmbientGlow() {
        val wp = config.wallpaper
        if (wp.ambientGlowMode == AmbientGlowMode.OFF) {
            ambientGlowView.visibility = View.GONE
            ambientGlowView.background = null
            return
        }
        val accentColor = when (wp.ambientGlowMode) {
            AmbientGlowMode.FIXED_COLOR -> wp.ambientGlowColor
            AmbientGlowMode.DYNAMIC -> lastFocusedAccentColor
            AmbientGlowMode.OFF -> return
        }
        val alpha = (wp.clampedGlowIntensity * WallpaperConfig.MAX_GLOW_ALPHA)
            .roundToInt()
            .coerceIn(1, WallpaperConfig.MAX_GLOW_ALPHA)
        val glowCenter = Color.argb(alpha, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        val drawable = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(glowCenter, Color.TRANSPARENT)
        ).apply {
            gradientType = GradientDrawable.RADIAL_GRADIENT
            setGradientCenter(0.5f, 0.22f)
            gradientRadius = resources.displayMetrics.widthPixels * 0.72f
        }
        ambientGlowView.visibility = View.VISIBLE
        ambientGlowView.background = drawable
    }

    private fun applyImmersiveSystemBars() {
        window.insetsController?.let { controller ->
            controller.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
            controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun dominantAxis(a: Float, b: Float): Float = if (abs(a) >= abs(b)) a else b

    companion object {
        private const val REQ_PICK_WALLPAPER = 401
        private const val STICK_DEADZONE = 0.5f
        private const val STICK_REPEAT_MS = 160L
    }
}
