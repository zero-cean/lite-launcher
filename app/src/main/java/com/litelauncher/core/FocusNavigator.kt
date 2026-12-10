package com.litelauncher.core

import com.litelauncher.model.FavoritesPosition
import com.litelauncher.model.FocusState
import com.litelauncher.model.FocusTarget
import com.litelauncher.model.HomeRow
import com.litelauncher.model.RowStackOrder

class FocusNavigator(private val gridModel: HomeGridModel = HomeGridModel()) {

    enum class Direction { UP, DOWN, LEFT, RIGHT }

    private sealed class VerticalNode {
        data class Row(val row: HomeRow) : VerticalNode()
        object AddRow : VerticalNode()
    }

    private fun maxSlotFor(row: HomeRow, showAddButtons: Boolean): Int = when {
        row.items.isEmpty() -> 0
        showAddButtons && row.items.size < HomeRow.MAX_APPS_PER_ROW -> row.items.size
        else -> row.items.lastIndex
    }

    private fun buildVerticalNodes(
        rows: List<HomeRow>,
        favoritesPosition: FavoritesPosition,
        rowStackOrder: RowStackOrder,
        showAddButtons: Boolean
    ): List<VerticalNode> {
        val fav = rows.firstOrNull { it.isFavorites } ?: HomeRow.emptyFavorites()
        val custom = rows.filterNot { it.isFavorites }
        val orderedCustom = if (rowStackOrder == RowStackOrder.BOTTOM_UP) custom.reversed() else custom

        return buildList {
            if (favoritesPosition == FavoritesPosition.TOP) {
                add(VerticalNode.Row(fav))
            }
            if (rowStackOrder == RowStackOrder.BOTTOM_UP && showAddButtons) {
                add(VerticalNode.AddRow)
            }
            orderedCustom.forEach { add(VerticalNode.Row(it)) }
            if (rowStackOrder == RowStackOrder.TOP_DOWN && showAddButtons) {
                add(VerticalNode.AddRow)
            }
            if (favoritesPosition == FavoritesPosition.BOTTOM) {
                add(VerticalNode.Row(fav))
            }
        }
    }

    fun defaultFocus(
        rows: List<HomeRow>,
        favoritesPosition: FavoritesPosition,
        rowStackOrder: RowStackOrder = RowStackOrder.TOP_DOWN
    ): FocusTarget {
        val fav = rows.firstOrNull { it.isFavorites } ?: HomeRow.emptyFavorites()
        return FocusTarget.RowSlot(fav.id, 0)
    }

    fun clampTarget(
        target: FocusTarget,
        rows: List<HomeRow>,
        favoritesPosition: FavoritesPosition,
        topBarButtonCount: Int,
        showAddButtons: Boolean = true,
        rowStackOrder: RowStackOrder = RowStackOrder.TOP_DOWN
    ): FocusTarget = when (target) {
        is FocusTarget.TopBar -> {
            if (topBarButtonCount <= 0) defaultFocus(rows, favoritesPosition, rowStackOrder)
            else FocusTarget.TopBar(target.buttonIndex.coerceIn(0, topBarButtonCount - 1))
        }
        is FocusTarget.AddRowButton -> {
            if (showAddButtons) FocusTarget.AddRowButton else defaultFocus(rows, favoritesPosition, rowStackOrder)
        }
        is FocusTarget.RowSlot -> {
            val row = rows.firstOrNull { it.id == target.rowId }
            if (row == null) {
                defaultFocus(rows, favoritesPosition, rowStackOrder)
            } else {
                val maxSlot = maxSlotFor(row, showAddButtons)
                FocusTarget.RowSlot(row.id, target.slotIndex.coerceIn(0, maxSlot))
            }
        }
    }

    fun moveFocus(
        current: FocusTarget,
        direction: Direction,
        rows: List<HomeRow>,
        favoritesPosition: FavoritesPosition,
        topBarButtonCount: Int,
        showAddButtons: Boolean = true,
        rowStackOrder: RowStackOrder = RowStackOrder.TOP_DOWN
    ): FocusTarget {
        val nodes = buildVerticalNodes(rows, favoritesPosition, rowStackOrder, showAddButtons)
        if (nodes.isEmpty()) return current

        return when (current) {
            is FocusTarget.TopBar -> when (direction) {
                Direction.LEFT -> FocusTarget.TopBar((current.buttonIndex - 1).coerceAtLeast(0))
                Direction.RIGHT -> FocusTarget.TopBar((current.buttonIndex + 1).coerceAtMost((topBarButtonCount - 1).coerceAtLeast(0)))
                Direction.DOWN -> nodeToTarget(nodes.first(), current.buttonIndex, showAddButtons)
                Direction.UP -> current
            }
            is FocusTarget.AddRowButton -> {
                val idx = nodes.indexOfFirst { it is VerticalNode.AddRow }
                if (idx == -1) return defaultFocus(rows, favoritesPosition, rowStackOrder)
                when (direction) {
                    Direction.LEFT, Direction.RIGHT -> current
                    Direction.UP -> {
                        if (idx == 0) {
                            if (topBarButtonCount > 0) FocusTarget.TopBar(0) else current
                        } else {
                            nodeToTarget(nodes[idx - 1], 0, showAddButtons)
                        }
                    }
                    Direction.DOWN -> {
                        if (idx >= nodes.lastIndex) current
                        else nodeToTarget(nodes[idx + 1], 0, showAddButtons)
                    }
                }
            }
            is FocusTarget.RowSlot -> {
                val nodeIdx = nodes.indexOfFirst { it is VerticalNode.Row && it.row.id == current.rowId }
                if (nodeIdx == -1) return defaultFocus(rows, favoritesPosition, rowStackOrder)
                val row = (nodes[nodeIdx] as VerticalNode.Row).row
                val maxSlot = maxSlotFor(row, showAddButtons)

                when (direction) {
                    Direction.LEFT -> FocusTarget.RowSlot(row.id, (current.slotIndex - 1).coerceAtLeast(0))
                    Direction.RIGHT -> FocusTarget.RowSlot(row.id, (current.slotIndex + 1).coerceAtMost(maxSlot))
                    Direction.UP -> {
                        if (nodeIdx == 0) {
                            if (topBarButtonCount > 0) {
                                FocusTarget.TopBar(current.slotIndex.coerceAtMost(topBarButtonCount - 1))
                            } else {
                                current
                            }
                        } else {
                            nodeToTarget(nodes[nodeIdx - 1], current.slotIndex, showAddButtons)
                        }
                    }
                    Direction.DOWN -> {
                        if (nodeIdx >= nodes.lastIndex) current
                        else nodeToTarget(nodes[nodeIdx + 1], current.slotIndex, showAddButtons)
                    }
                }
            }
        }
    }

    private fun nodeToTarget(node: VerticalNode, preferredCol: Int, showAddButtons: Boolean): FocusTarget =
        when (node) {
            is VerticalNode.AddRow -> FocusTarget.AddRowButton
            is VerticalNode.Row -> {
                val maxSlot = maxSlotFor(node.row, showAddButtons)
                FocusTarget.RowSlot(node.row.id, preferredCol.coerceIn(0, maxSlot))
            }
        }

    fun stepMoveMode(
        state: FocusState.MoveMode,
        direction: Direction,
        rows: List<HomeRow>,
        favoritesPosition: FavoritesPosition,
        rowStackOrder: RowStackOrder = RowStackOrder.TOP_DOWN
    ): Pair<List<HomeRow>, FocusState.MoveMode> {
        val visualRows = buildVerticalNodes(rows, favoritesPosition, rowStackOrder, showAddButtons = false)
            .mapNotNull { (it as? VerticalNode.Row)?.row }
        val curRowIdx = visualRows.indexOfFirst { it.id == state.currentTarget.rowId }
        if (curRowIdx == -1) return rows to state

        return when (direction) {
            Direction.LEFT, Direction.RIGHT -> {
                val delta = if (direction == Direction.LEFT) -1 else 1
                val (updated, newSlot) = gridModel.movePackageInRow(rows, state.currentTarget.rowId, state.currentTarget.slotIndex, delta)
                updated to state.copy(currentTarget = FocusTarget.RowSlot(state.currentTarget.rowId, newSlot))
            }
            Direction.UP, Direction.DOWN -> {
                val targetVisualIdx = if (direction == Direction.UP) curRowIdx - 1 else curRowIdx + 1
                if (targetVisualIdx !in visualRows.indices) return rows to state
                val targetRow = visualRows[targetVisualIdx]
                val res = gridModel.transferOrSwapAcrossRows(
                    rows = rows,
                    fromRowId = state.currentTarget.rowId,
                    fromIndex = state.currentTarget.slotIndex,
                    toRowId = targetRow.id,
                    preferredColumn = state.currentTarget.slotIndex
                ) ?: return rows to state
                res.first to state.copy(currentTarget = FocusTarget.RowSlot(targetRow.id, res.second))
            }
        }
    }
}
