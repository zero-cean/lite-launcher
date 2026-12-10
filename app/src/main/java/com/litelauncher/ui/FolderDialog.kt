package com.litelauncher.ui

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.litelauncher.R
import com.litelauncher.data.IconCache
import com.litelauncher.model.AppEntry
import com.litelauncher.model.RowItem
import kotlin.math.abs

class FolderDialog(
    context: Context,
    private val rowId: String,
    initialFolder: RowItem.Folder,
    private val appsByPackage: Map<String, AppEntry>,
    private val iconCache: IconCache,
    private val showButtonHints: Boolean,
    private val showAddButtons: Boolean,
    private val callbacks: Callbacks
) : Dialog(context, R.style.Theme_LiteLauncher_Dialog) {

    interface Callbacks {
        fun onLaunchApp(packageName: String)
        fun onAppOptions(rowId: String, folder: RowItem.Folder, slotIndex: Int, packageName: String, onStartMove: () -> Unit)
        fun onAddAppsRequested(rowId: String, folder: RowItem.Folder)
        fun onRenameFolderRequested(rowId: String, folder: RowItem.Folder)
        fun onReorderCommitted(rowId: String, folderId: String, newPackages: List<String>)
    }

    private data class CellBinding(
        val index: Int,
        val packageName: String?,
        val root: View,
        val rim: View,
        val label: TextView
    )

    private var folder: RowItem.Folder = initialFolder
    private var focusedIndex: Int = 0
    private var isMoveMode: Boolean = false
    private var originalPackagesBeforeMove: List<String> = emptyList()
    private var confirmDownInDialog: Boolean = false
    private var confirmLongPressConsumed: Boolean = false
    private var lastStickMoveMs: Long = 0L

    private val density = context.resources.displayMetrics.density
    private val tileSizePx: Int
    private val cellGapPx: Int

    private val txtTitle: TextView
    private val txtCount: TextView
    private val txtMoveBanner: TextView
    private val gridLayout: GridLayout
    private val hintBar: ButtonHintBar
    private val cells = mutableListOf<CellBinding>()

    init {
        val dm = context.resources.displayMetrics
        val dialogW = (dm.widthPixels * 0.86f).toInt()
        val innerW = dialogW - dp(36)
        cellGapPx = dp(12)
        tileSizePx = ((innerW - cellGapPx * (GRID_COLS - 1)) / GRID_COLS).coerceIn(dp(64), dp(104))

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_dialog_surface)
            setPadding(dp(18), dp(14), dp(18), dp(14))
            clipChildren = false
            clipToPadding = false
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        }

        // Header
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), 0, dp(2), dp(8))
        }
        txtTitle = TextView(context).apply {
            textSize = 16.5f
            setTextColor(context.getColor(R.color.text_primary))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        txtCount = TextView(context).apply {
            textSize = 12f
            setTextColor(context.getColor(R.color.accent_teal))
            setPadding(dp(8), 0, dp(10), 0)
        }
        val btnRename = TextView(context).apply {
            text = "Rename"
            textSize = 12f
            setTextColor(context.getColor(R.color.text_secondary))
            setBackgroundResource(R.drawable.bg_option_item)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            isClickable = true
            setOnClickListener {
                if (!isMoveMode) callbacks.onRenameFolderRequested(rowId, folder)
            }
        }
        val btnClose = TextView(context).apply {
            text = "✕"
            textSize = 13f
            setTextColor(context.getColor(R.color.text_secondary))
            setBackgroundResource(R.drawable.bg_option_item)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(6) }
            isClickable = true
            setOnClickListener {
                if (isMoveMode) cancelMoveMode() else dismiss()
            }
        }
        header.addView(txtTitle)
        header.addView(txtCount)
        header.addView(btnRename)
        header.addView(btnClose)
        root.addView(header)

        // Move banner
        txtMoveBanner = TextView(context).apply {
            text = "Move mode · D-pad to reorder · A to place · B to cancel"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(context.getColor(R.color.accent_teal))
            setBackgroundColor(0x660F172A)
            setPadding(dp(6), dp(4), dp(6), dp(4))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        root.addView(txtMoveBanner)

        // 3x3 Grid
        gridLayout = GridLayout(context).apply {
            columnCount = GRID_COLS
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(4)
                bottomMargin = dp(8)
            }
        }
        root.addView(gridLayout)

        // Hint Bar
        hintBar = ButtonHintBar(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(4)
            }
        }
        root.addView(hintBar)

        setContentView(root)
        setCanceledOnTouchOutside(true)
        window?.setLayout(dialogW, ViewGroup.LayoutParams.WRAP_CONTENT)

        renderGrid()
    }

    fun updateFolder(updatedFolder: RowItem.Folder) {
        folder = updatedFolder
        isMoveMode = false
        renderGrid()
    }

    fun startMoveMode(slotIndex: Int) {
        if (slotIndex !in folder.packages.indices) return
        originalPackagesBeforeMove = folder.packages.toList()
        isMoveMode = true
        focusedIndex = slotIndex
        renderGrid()
    }

    private fun commitMoveMode() {
        isMoveMode = false
        val newOrder = folder.packages.toList()
        callbacks.onReorderCommitted(rowId, folder.id, newOrder)
        renderGrid()
    }

    private fun cancelMoveMode() {
        folder = folder.copy(packages = originalPackagesBeforeMove)
        isMoveMode = false
        renderGrid()
    }

    private fun visibleSlotItems(): List<String?> = buildList {
        addAll(folder.packages)
        val shouldShowPlus = !isMoveMode &&
            folder.packages.size < RowItem.Folder.MAX_APPS_PER_FOLDER &&
            (showAddButtons || folder.packages.isEmpty())
        if (shouldShowPlus) add(null)
    }

    private fun renderGrid() {
        txtTitle.text = folder.title
        txtCount.text = "${folder.packages.size}/${RowItem.Folder.MAX_APPS_PER_FOLDER}"
        txtMoveBanner.visibility = if (isMoveMode) View.VISIBLE else View.GONE

        val slotItems = visibleSlotItems()
        focusedIndex = if (slotItems.isEmpty()) 0 else focusedIndex.coerceIn(0, slotItems.lastIndex)

        gridLayout.removeAllViews()
        cells.clear()

        slotItems.forEachIndexed { idx, pkg ->
            val col = idx % GRID_COLS
            val row = idx / GRID_COLS
            val cellView = LayoutInflater.from(context).inflate(R.layout.item_app_tile, gridLayout, false)
            val lp = GridLayout.LayoutParams(
                GridLayout.spec(row),
                GridLayout.spec(col)
            ).apply {
                width = tileSizePx
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                if (col > 0) marginStart = cellGapPx
                if (row > 0) topMargin = dp(10)
            }
            cellView.layoutParams = lp

            val frame = cellView.findViewById<FrameLayout>(R.id.tileFrame)
            frame.layoutParams = LinearLayout.LayoutParams(tileSizePx, tileSizePx)
            val icon = cellView.findViewById<ImageView>(R.id.tileIcon)
            val rim = cellView.findViewById<View>(R.id.tileFocusRim)
            val label = cellView.findViewById<TextView>(R.id.tileLabel)

            if (pkg == null) {
                icon.background = makePlusDrawable()
                val pad = (tileSizePx * 0.28f).toInt()
                icon.setPadding(pad, pad, pad, pad)
                icon.setImageResource(R.drawable.ic_plus)
                label.text = "Add Apps"
            } else {
                icon.background = null
                icon.setPadding(0, 0, 0, 0)
                val app = appsByPackage[pkg]
                label.text = app?.label ?: pkg
                val cached = iconCache.getCached(pkg, tileSizePx)
                if (cached != null) {
                    icon.setImageBitmap(cached.bitmap)
                } else {
                    icon.setImageDrawable(null)
                    iconCache.loadAsync(pkg, tileSizePx) { loaded ->
                        icon.setImageBitmap(loaded.bitmap)
                    }
                }
            }

            cellView.isClickable = true
            cellView.isLongClickable = pkg != null
            cellView.setOnClickListener {
                focusedIndex = idx
                updateFocusVisuals()
                activateFocused()
            }
            cellView.setOnLongClickListener {
                if (pkg != null && !isMoveMode) {
                    focusedIndex = idx
                    updateFocusVisuals()
                    openFocusedAppOptions()
                }
                true
            }

            gridLayout.addView(cellView)
            cells.add(CellBinding(idx, pkg, cellView, rim, label))
        }

        updateFocusVisuals(animate = false)
    }

    private fun updateFocusVisuals(animate: Boolean = true) {
        cells.forEach { cell ->
            val isFocused = cell.index == focusedIndex
            val scale = when {
                isFocused && isMoveMode -> 1.10f
                isFocused -> 1.07f
                else -> 1.0f
            }
            val alpha = if (isMoveMode && !isFocused) 0.50f else 1.0f
            cell.root.animate().cancel()
            if (animate) {
                cell.root.animate().scaleX(scale).scaleY(scale).alpha(alpha).setDuration(110L).start()
            } else {
                cell.root.scaleX = scale
                cell.root.scaleY = scale
                cell.root.alpha = alpha
            }
            cell.root.translationZ = if (isFocused) dp(6).toFloat() else 0f
            if (isFocused) {
                cell.rim.background = makeRimDrawable(isMoveMode)
                cell.rim.visibility = View.VISIBLE
            } else {
                cell.rim.visibility = View.INVISIBLE
            }
            cell.label.visibility = View.VISIBLE
            cell.label.setTextColor(
                context.getColor(if (isFocused) R.color.text_primary else R.color.text_secondary)
            )
        }

        if (!showButtonHints) {
            hintBar.visibility = View.GONE
            return
        }
        hintBar.visibility = View.VISIBLE
        val focusedCell = cells.getOrNull(focusedIndex)
        val hints = when {
            isMoveMode -> listOf("✚" to "Reorder", "A" to "Place", "B" to "Cancel")
            focusedCell?.packageName == null -> listOf("A" to "Add Apps", "B" to "Close")
            else -> listOf("A" to "Launch", "X" to "Options", "B" to "Close")
        }
        hintBar.setHints(hints)
    }

    private fun handleMove(dx: Int, dy: Int) {
        if (cells.isEmpty()) return
        if (isMoveMode) {
            val count = folder.packages.size
            if (count <= 1) return
            val targetIdx = when {
                dx != 0 -> (focusedIndex + dx).coerceIn(0, count - 1)
                dy != 0 -> (focusedIndex + dy * GRID_COLS).coerceIn(0, count - 1)
                else -> focusedIndex
            }
            if (targetIdx != focusedIndex) {
                val mutable = folder.packages.toMutableList()
                val moved = mutable.removeAt(focusedIndex)
                mutable.add(targetIdx, moved)
                folder = folder.copy(packages = mutable)
                focusedIndex = targetIdx
                renderGrid()
            }
            return
        }

        val lastIdx = cells.lastIndex
        val next = when {
            dx != 0 -> (focusedIndex + dx).coerceIn(0, lastIdx)
            dy < 0 -> (focusedIndex - GRID_COLS).coerceAtLeast(0)
            dy > 0 -> (focusedIndex + GRID_COLS).coerceAtMost(lastIdx)
            else -> focusedIndex
        }
        if (next != focusedIndex) {
            focusedIndex = next
            updateFocusVisuals()
        }
    }

    private fun activateFocused() {
        if (isMoveMode) {
            commitMoveMode()
            return
        }
        val cell = cells.getOrNull(focusedIndex) ?: return
        val pkg = cell.packageName
        if (pkg == null) {
            callbacks.onAddAppsRequested(rowId, folder)
        } else {
            dismiss()
            callbacks.onLaunchApp(pkg)
        }
    }

    private fun openFocusedAppOptions() {
        if (isMoveMode) return
        val cell = cells.getOrNull(focusedIndex) ?: return
        val pkg = cell.packageName ?: return
        callbacks.onAppOptions(rowId, folder, cell.index, pkg) {
            startMoveMode(cell.index)
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        when (event.action) {
            KeyEvent.ACTION_DOWN -> when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> { handleMove(-1, 0); return true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> { handleMove(1, 0); return true }
                KeyEvent.KEYCODE_DPAD_UP -> { handleMove(0, -1); return true }
                KeyEvent.KEYCODE_DPAD_DOWN -> { handleMove(0, 1); return true }
                KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    if (event.repeatCount == 0) {
                        confirmDownInDialog = true
                        confirmLongPressConsumed = false
                        event.startTracking()
                    }
                    return true
                }
                KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BUTTON_START -> {
                    if (event.repeatCount == 0) {
                        openFocusedAppOptions()
                    }
                    return true
                }
                KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> {
                    if (isMoveMode) cancelMoveMode() else dismiss()
                    return true
                }
            }
            KeyEvent.ACTION_UP -> when (event.keyCode) {
                KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    val shouldActivate = confirmDownInDialog && !confirmLongPressConsumed
                    confirmDownInDialog = false
                    confirmLongPressConsumed = false
                    if (shouldActivate) activateFocused()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyLongPress(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BUTTON_A ||
            keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
            keyCode == KeyEvent.KEYCODE_ENTER
        ) {
            confirmLongPressConsumed = true
            openFocusedAppOptions()
            return true
        }
        return super.onKeyLongPress(keyCode, event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if ((event.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK &&
            event.action == MotionEvent.ACTION_MOVE
        ) {
            val now = SystemClock.uptimeMillis()
            if (now - lastStickMoveMs < STICK_REPEAT_MS) return true
            val x = dominantAxis(event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_HAT_X))
            val y = dominantAxis(event.getAxisValue(MotionEvent.AXIS_Y), event.getAxisValue(MotionEvent.AXIS_HAT_Y))
            when {
                abs(x) >= STICK_DEADZONE && abs(x) >= abs(y) -> {
                    lastStickMoveMs = now
                    handleMove(if (x < 0f) -1 else 1, 0)
                    return true
                }
                abs(y) >= STICK_DEADZONE -> {
                    lastStickMoveMs = now
                    handleMove(0, if (y < 0f) -1 else 1)
                    return true
                }
            }
        }
        return super.dispatchGenericMotionEvent(event)
    }

    private fun dominantAxis(a: Float, b: Float): Float = if (abs(a) >= abs(b)) a else b

    private fun makeRimDrawable(moveMode: Boolean): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = tileSizePx * SQUIRCLE_RADIUS_RATIO
        setColor(Color.TRANSPARENT)
        val strokeColor = if (moveMode) context.getColor(R.color.accent_teal) else Color.WHITE
        setStroke((2.5f * density).toInt().coerceAtLeast(3), strokeColor)
    }

    private fun makePlusDrawable(): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = tileSizePx * SQUIRCLE_RADIUS_RATIO
        setColor(0x16FFFFFF)
        setStroke((1.5f * density).toInt().coerceAtLeast(2), 0x4DFFFFFF)
    }

    private fun dp(v: Int): Int = (v * density).toInt()

    companion object {
        private const val GRID_COLS = 3
        private const val SQUIRCLE_RADIUS_RATIO = 0.22f
        private const val STICK_DEADZONE = 0.5f
        private const val STICK_REPEAT_MS = 160L
    }
}
