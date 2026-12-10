package com.litelauncher.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.litelauncher.R
import com.litelauncher.data.IconCache
import com.litelauncher.model.AppEntry
import com.litelauncher.model.FavoritesPosition
import com.litelauncher.model.FocusState
import com.litelauncher.model.FocusTarget
import com.litelauncher.model.HomeRow
import com.litelauncher.model.LauncherConfig
import com.litelauncher.model.RowItem
import com.litelauncher.model.RowStackOrder
import com.litelauncher.model.TileLabelMode
import kotlin.math.min

class HomeRowsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    interface Listener {
        fun onTileTap(row: HomeRow, slotIndex: Int, item: RowItem?)
        fun onTileLongPress(row: HomeRow, slotIndex: Int, item: RowItem?)
        fun onAddRowClicked()
        fun onFocusedAccentChanged(accentColor: Int)
    }

    private data class SlotBinding(
        val rowId: String,
        val slotIndex: Int,
        val item: RowItem?,
        val root: View,
        val frame: FrameLayout,
        val icon: ImageView,
        val rim: View,
        val label: TextView
    )

    private val favoritesTopHost: FrameLayout
    private val customRowsScroll: ScrollView
    private val customRowsContainer: LinearLayout
    private val favoritesBottomHost: FrameLayout

    private val slotBindings = LinkedHashMap<String, SlotBinding>()
    private val rowContainers = LinkedHashMap<String, View>()
    private val rowHeaderViews = LinkedHashMap<String, TextView>()
    private var addRowButtonView: TextView? = null
    private var tileSizePx: Int = 140
    private var tileGapPx: Int = 18
    private var lastConfig: LauncherConfig = LauncherConfig.defaultBlankSlate()
    private var lastApps: Map<String, AppEntry> = emptyMap()
    private var lastFocusState: FocusState = FocusState.Idle(FocusTarget.RowSlot(HomeRow.FAVORITES_ID, 0))
    private var iconCache: IconCache? = null
    private var listener: Listener? = null

    init {
        LayoutInflater.from(context).inflate(R.layout.view_home_rows, this, true)
        favoritesTopHost = findViewById(R.id.favoritesTopHost)
        customRowsScroll = findViewById(R.id.customRowsScroll)
        customRowsContainer = findViewById(R.id.customRowsContainer)
        favoritesBottomHost = findViewById(R.id.favoritesBottomHost)
    }

    fun bindDependencies(cache: IconCache, listener: Listener) {
        this.iconCache = cache
        this.listener = listener
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            recomputeTileMetrics(w, h)
            post { render(lastConfig, lastApps, lastFocusState) }
        }
    }

    private fun recomputeTileMetrics(availW: Int, availH: Int) {
        val horizPad = resources.getDimensionPixelSize(R.dimen.screen_padding_horizontal) * 2
        val bandPad = dp(24)
        val usableW = (availW - horizPad - bandPad).coerceAtLeast(300)
        tileGapPx = (usableW * 0.032f).toInt().coerceIn(dp(8), dp(20))
        val byWidth = (usableW - tileGapPx * (HomeRow.MAX_APPS_PER_ROW - 1)) / HomeRow.MAX_APPS_PER_ROW
        // Ensure at least 3.5–4 full rows fit vertically on 1240x1080 as well as 1920x1080
        val byHeight = ((availH - dp(72)) / 4.25f).toInt()
        tileSizePx = min(byWidth, byHeight).coerceIn(dp(48), dp(112))
    }

    fun render(config: LauncherConfig, appsByPkg: Map<String, AppEntry>, focusState: FocusState) {
        lastConfig = config
        lastApps = appsByPkg
        lastFocusState = focusState

        if (width > 0 && height > 0 && tileSizePx <= 0) {
            recomputeTileMetrics(width, height)
        }

        favoritesTopHost.removeAllViews()
        favoritesBottomHost.removeAllViews()
        customRowsContainer.removeAllViews()
        slotBindings.clear()
        rowContainers.clear()
        rowHeaderViews.clear()
        addRowButtonView = null

        val isMoveMode = focusState is FocusState.MoveMode
        val favRow = config.rows.firstOrNull { it.isFavorites } ?: HomeRow.emptyFavorites()
        val customRows = config.rows.filterNot { it.isFavorites }
        val isBottomUp = config.rowStackOrder == RowStackOrder.BOTTOM_UP

        customRowsScroll.isFillViewport = isBottomUp
        customRowsContainer.gravity = if (isBottomUp) Gravity.BOTTOM else Gravity.TOP

        val favView = buildRowView(favRow, isFavoritesBand = true, isMoveMode = isMoveMode, config = config, appsByPkg = appsByPkg)
        when (config.favoritesPosition) {
            FavoritesPosition.TOP -> {
                favoritesTopHost.visibility = View.VISIBLE
                favoritesBottomHost.visibility = View.GONE
                favoritesTopHost.addView(favView)
            }
            FavoritesPosition.BOTTOM -> {
                favoritesTopHost.visibility = View.GONE
                favoritesBottomHost.visibility = View.VISIBLE
                favoritesBottomHost.addView(favView)
            }
        }
        rowContainers[favRow.id] = favView

        val orderedCustom = if (isBottomUp) customRows.reversed() else customRows

        if (isBottomUp && config.showAddButtons && !isMoveMode) {
            val addBtn = buildAddRowButton()
            customRowsContainer.addView(addBtn)
            addRowButtonView = addBtn
        }

        orderedCustom.forEach { row ->
            val rowView = buildRowView(row, isFavoritesBand = false, isMoveMode = isMoveMode, config = config, appsByPkg = appsByPkg)
            customRowsContainer.addView(rowView)
            rowContainers[row.id] = rowView
        }

        if (!isBottomUp && config.showAddButtons && !isMoveMode) {
            val addBtn = buildAddRowButton()
            customRowsContainer.addView(addBtn)
            addRowButtonView = addBtn
        }

        updateFocusVisuals(focusState, scrollToFocused = true, animate = false)
    }

    fun updateFocusVisuals(focusState: FocusState, scrollToFocused: Boolean = true, animate: Boolean = true) {
        lastFocusState = focusState
        val focusedSlot: FocusTarget.RowSlot? = when (focusState) {
            is FocusState.Idle -> focusState.target as? FocusTarget.RowSlot
            is FocusState.MoveMode -> focusState.currentTarget
        }
        val isMoveMode = focusState is FocusState.MoveMode
        val labelMode = lastConfig.tileLabelMode

        var focusedAccent = AppEntry.DEFAULT_ACCENT_COLOR

        slotBindings.values.forEach { binding ->
            val isFocused = focusedSlot != null &&
                focusedSlot.rowId == binding.rowId &&
                focusedSlot.slotIndex == binding.slotIndex

            val scale = when {
                isFocused && isMoveMode -> 1.12f
                isFocused -> 1.08f
                else -> 1.0f
            }
            val alpha = when {
                isMoveMode && !isFocused -> 0.55f
                else -> 1.0f
            }

            binding.root.animate().cancel()
            if (animate) {
                binding.root.animate()
                    .scaleX(scale)
                    .scaleY(scale)
                    .alpha(alpha)
                    .setDuration(130L)
                    .start()
            } else {
                binding.root.scaleX = scale
                binding.root.scaleY = scale
                binding.root.alpha = alpha
            }
            binding.root.translationZ = if (isFocused) dp(8).toFloat() else 0f

            if (isFocused) {
                binding.rim.background = makeSquircleRimDrawable(isMoveMode)
                binding.rim.visibility = View.VISIBLE
                val accentPkg = when (val itm = binding.item) {
                    is RowItem.App -> itm.packageName
                    is RowItem.Folder -> itm.packages.firstOrNull()
                    null -> null
                }
                if (accentPkg != null) {
                    val cached = iconCache?.getCached(accentPkg, tileSizePx)
                    focusedAccent = cached?.accentColor ?: lastApps[accentPkg]?.accentColor ?: AppEntry.DEFAULT_ACCENT_COLOR
                }
            } else {
                binding.rim.visibility = View.INVISIBLE
            }

            binding.label.visibility = when {
                binding.item == null -> if (isFocused) View.VISIBLE else View.INVISIBLE
                labelMode == TileLabelMode.ALWAYS -> View.VISIBLE
                labelMode == TileLabelMode.FOCUSED_ONLY -> if (isFocused) View.VISIBLE else View.INVISIBLE
                else -> View.INVISIBLE
            }
        }

        val focusedRowId = focusedSlot?.rowId
        rowHeaderViews.forEach { (rowId, headerView) ->
            applyRowHeaderStyle(headerView, isActive = rowId == focusedRowId, animate = animate)
        }

        val isAddRowFocused = (focusState as? FocusState.Idle)?.target is FocusTarget.AddRowButton
        addRowButtonView?.let { btn ->
            btn.setBackgroundResource(
                if (isAddRowFocused) R.drawable.bg_tile_focus_rim else R.drawable.bg_empty_plus_tile
            )
            btn.setTextColor(
                context.getColor(if (isAddRowFocused) R.color.text_primary else R.color.text_secondary)
            )
            val s = if (isAddRowFocused) 1.05f else 1.0f
            btn.animate().cancel()
            if (animate) {
                btn.animate().scaleX(s).scaleY(s).setDuration(120L).start()
            } else {
                btn.scaleX = s
                btn.scaleY = s
            }
        }

        listener?.onFocusedAccentChanged(focusedAccent)

        if (scrollToFocused) {
            val scrollTarget: View? = when {
                isAddRowFocused -> addRowButtonView
                focusedSlot != null -> rowContainers[focusedSlot.rowId]
                else -> null
            }
            if (scrollTarget != null && scrollTarget.parent === customRowsContainer) {
                customRowsScroll.post {
                    val top = scrollTarget.top
                    val bottom = scrollTarget.bottom
                    val scrollY = customRowsScroll.scrollY
                    val viewportH = customRowsScroll.height
                    when {
                        top < scrollY -> customRowsScroll.smoothScrollTo(0, (top - dp(6)).coerceAtLeast(0))
                        bottom > scrollY + viewportH -> customRowsScroll.smoothScrollTo(0, bottom - viewportH + dp(6))
                    }
                }
            }
        }
    }

    private fun buildAddRowButton(): TextView = TextView(context).apply {
        text = "+ Add Row"
        textSize = 12.5f
        gravity = Gravity.CENTER
        setTextColor(context.getColor(R.color.text_secondary))
        setBackgroundResource(R.drawable.bg_empty_plus_tile)
        setPadding(dp(18), dp(9), dp(18), dp(9))
        isClickable = true
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(8)
            bottomMargin = dp(4)
            marginStart = dp(12)
        }
        setOnClickListener { listener?.onAddRowClicked() }
    }

    private fun buildRowView(
        row: HomeRow,
        isFavoritesBand: Boolean,
        isMoveMode: Boolean,
        config: LauncherConfig,
        appsByPkg: Map<String, AppEntry>
    ): View {
        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                if (isFavoritesBand) {
                    topMargin = dp(4)
                    bottomMargin = dp(4)
                } else {
                    topMargin = dp(4)
                    bottomMargin = dp(2)
                }
            }
        }

        if (!isFavoritesBand && config.showRowHeaders && row.title.isNotBlank()) {
            val header = TextView(context).apply {
                text = row.title
                textSize = 11f
                letterSpacing = 0.08f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                includeFontPadding = false
                setPadding(dp(10), dp(3), dp(10), dp(3))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = dp(12)
                    bottomMargin = dp(4)
                }
            }
            applyRowHeaderStyle(header, isActive = false)
            wrapper.addView(header)
            rowHeaderViews[row.id] = header
        }

        val tilesRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            if (isFavoritesBand) {
                setBackgroundResource(R.drawable.bg_favorites_band)
                setPadding(dp(12), dp(10), dp(12), dp(6))
            } else {
                setPadding(dp(12), dp(4), dp(12), dp(4))
            }
        }

        val items: List<RowItem?> = when {
            row.items.isEmpty() -> listOf(null)
            config.showAddButtons && !isMoveMode && row.items.size < HomeRow.MAX_APPS_PER_ROW -> row.items + listOf(null)
            else -> row.items
        }
        items.forEachIndexed { slotIdx, item ->
            val tileView = LayoutInflater.from(context).inflate(R.layout.item_app_tile, tilesRow, false)
            val lp = LinearLayout.LayoutParams(tileSizePx, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                if (slotIdx > 0) marginStart = tileGapPx
            }
            tileView.layoutParams = lp

            val frame = tileView.findViewById<FrameLayout>(R.id.tileFrame)
            frame.layoutParams = LinearLayout.LayoutParams(tileSizePx, tileSizePx)
            val icon = tileView.findViewById<ImageView>(R.id.tileIcon)
            val rim = tileView.findViewById<View>(R.id.tileFocusRim)
            val label = tileView.findViewById<TextView>(R.id.tileLabel)

            when (item) {
                null -> {
                    icon.visibility = View.VISIBLE
                    icon.background = makeEmptyPlusDrawable()
                    val pad = (tileSizePx * 0.28f).toInt()
                    icon.setPadding(pad, pad, pad, pad)
                    icon.setImageResource(R.drawable.ic_plus)
                    label.text = context.getString(R.string.action_add_app)
                }
                is RowItem.App -> {
                    icon.visibility = View.VISIBLE
                    icon.background = null
                    icon.setPadding(0, 0, 0, 0)
                    val pkg = item.packageName
                    val app = appsByPkg[pkg]
                    label.text = app?.label ?: pkg
                    val cached = iconCache?.getCached(pkg, tileSizePx)
                    if (cached != null) {
                        icon.setImageBitmap(cached.bitmap)
                    } else {
                        icon.setImageDrawable(null)
                        iconCache?.loadAsync(pkg, tileSizePx) { loaded ->
                            icon.setImageBitmap(loaded.bitmap)
                            val curFocused = when (val st = lastFocusState) {
                                is FocusState.Idle -> st.target as? FocusTarget.RowSlot
                                is FocusState.MoveMode -> st.currentTarget
                            }
                            if (curFocused?.rowId == row.id && curFocused.slotIndex == slotIdx) {
                                listener?.onFocusedAccentChanged(loaded.accentColor)
                            }
                        }
                    }
                }
                is RowItem.Folder -> {
                    label.text = item.title
                    if (item.packages.isEmpty()) {
                        icon.visibility = View.VISIBLE
                        icon.background = makeFolderTileDrawable()
                        val pad = (tileSizePx * 0.26f).toInt()
                        icon.setPadding(pad, pad, pad, pad)
                        icon.setImageResource(R.drawable.ic_folder)
                    } else {
                        icon.visibility = View.GONE
                        val previewGrid = buildFolderPreviewGrid(item.packages)
                        val insertIdx = (frame.childCount - 1).coerceAtLeast(0)
                        frame.addView(previewGrid, insertIdx)
                    }
                }
            }

            tileView.isClickable = true
            tileView.isLongClickable = true
            tileView.setOnClickListener { listener?.onTileTap(row, slotIdx, item) }
            tileView.setOnLongClickListener {
                listener?.onTileLongPress(row, slotIdx, item)
                true
            }

            tilesRow.addView(tileView)
            slotBindings["${row.id}:$slotIdx"] = SlotBinding(
                rowId = row.id,
                slotIndex = slotIdx,
                item = item,
                root = tileView,
                frame = frame,
                icon = icon,
                rim = rim,
                label = label
            )
        }

        wrapper.addView(tilesRow)
        return wrapper
    }

    private fun applyRowHeaderStyle(header: TextView, isActive: Boolean, animate: Boolean = false) {
        header.setTextColor(if (isActive) context.getColor(R.color.text_primary) else 0xCCCBD5E1.toInt())
        header.typeface = Typeface.create("sans-serif-medium", if (isActive) Typeface.BOLD else Typeface.NORMAL)
        header.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(999).toFloat()
            setColor(if (isActive) 0xCC12151C.toInt() else 0x6612151C.toInt())
            setStroke(dp(1), if (isActive) 0x88FFFFFF.toInt() else 0x26FFFFFF.toInt())
        }
        val scale = if (isActive) 1.04f else 1.0f
        header.animate().cancel()
        if (animate) {
            header.animate().scaleX(scale).scaleY(scale).setDuration(120L).start()
        } else {
            header.scaleX = scale
            header.scaleY = scale
        }
    }

    private fun makeSquircleRimDrawable(isMoveMode: Boolean): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = tileSizePx * 0.22f
        setColor(if (isMoveMode) 0x262DD4BF else Color.TRANSPARENT)
        val strokePx = if (isMoveMode) dp(3) else dp(2)
        val strokeColor = context.getColor(if (isMoveMode) R.color.tile_move_stroke else R.color.tile_focus_stroke)
        setStroke(strokePx, strokeColor)
    }

    private fun makeEmptyPlusDrawable(): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = tileSizePx * 0.22f
        setColor(context.getColor(R.color.empty_plus_fill))
        setStroke(dp(1), context.getColor(R.color.empty_plus_stroke), dp(6).toFloat(), dp(4).toFloat())
    }

    private fun makeFolderTileDrawable(): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = tileSizePx * 0.22f
        setColor(0x22FFFFFF)
        setStroke(dp(1), 0x44FFFFFF)
    }

    private fun buildFolderPreviewGrid(packages: List<String>): GridLayout {
        val pad = (tileSizePx * 0.12f).toInt().coerceAtLeast(dp(4))
        val gap = (tileSizePx * 0.06f).toInt().coerceAtLeast(dp(2))
        val miniSize = ((tileSizePx - pad * 2 - gap) / 2).coerceAtLeast(dp(12))

        val grid = GridLayout(context).apply {
            columnCount = 2
            rowCount = 2
            background = makeFolderTileDrawable()
            setPadding(pad, pad, pad, pad)
            layoutParams = FrameLayout.LayoutParams(tileSizePx, tileSizePx)
        }

        val previewPkgs = packages.take(4)
        for (i in 0 until 4) {
            val row = i / 2
            val col = i % 2
            val iv = ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = GridLayout.LayoutParams(
                    GridLayout.spec(row),
                    GridLayout.spec(col)
                ).apply {
                    width = miniSize
                    height = miniSize
                    if (col == 1) marginStart = gap
                    if (row == 1) topMargin = gap
                }
            }
            val pkg = previewPkgs.getOrNull(i)
            if (pkg != null) {
                val cached = iconCache?.getCached(pkg, miniSize)
                if (cached != null) {
                    iv.setImageBitmap(cached.bitmap)
                } else {
                    iconCache?.loadAsync(pkg, miniSize) { loaded ->
                        iv.setImageBitmap(loaded.bitmap)
                    }
                }
            }
            grid.addView(iv)
        }
        return grid
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
