package com.litelauncher.core

import com.litelauncher.model.FavoritesPosition
import com.litelauncher.model.FocusState
import com.litelauncher.model.FocusTarget
import com.litelauncher.model.HomeRow
import com.litelauncher.model.RowItem
import com.litelauncher.model.RowStackOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class FocusNavigatorTest {

    private val nav = FocusNavigator()

    @Test
    fun navigation_movesAcrossTopBarAndRowsInBottomFavoritesMode() {
        val rows = listOf(
            HomeRow.fromPackages(HomeRow.FAVORITES_ID, "FAVORITES", true, listOf("f1", "f2", "f3")),
            HomeRow.fromPackages("row_1", "EMULATORS", false, listOf("e1", "e2"))
        )

        // Visual order with Favorites at BOTTOM and showAddButtons=true: [row_1, AddRowButton, favorites]
        var focus: FocusTarget = FocusTarget.TopBar(1)
        focus = nav.moveFocus(focus, FocusNavigator.Direction.DOWN, rows, FavoritesPosition.BOTTOM, 4, showAddButtons = true)
        assertEquals(FocusTarget.RowSlot("row_1", 1), focus)

        // Trailing '+' slot exists at index 2 (since row_1 has 2 apps < 5)
        focus = nav.moveFocus(focus, FocusNavigator.Direction.RIGHT, rows, FavoritesPosition.BOTTOM, 4, showAddButtons = true)
        assertEquals(FocusTarget.RowSlot("row_1", 2), focus)

        focus = nav.moveFocus(focus, FocusNavigator.Direction.DOWN, rows, FavoritesPosition.BOTTOM, 4, showAddButtons = true)
        assertEquals(FocusTarget.AddRowButton, focus)

        focus = nav.moveFocus(focus, FocusNavigator.Direction.DOWN, rows, FavoritesPosition.BOTTOM, 4, showAddButtons = true)
        assertEquals(FocusTarget.RowSlot(HomeRow.FAVORITES_ID, 0), focus)

        focus = nav.moveFocus(focus, FocusNavigator.Direction.UP, rows, FavoritesPosition.BOTTOM, 4, showAddButtons = false)
        assertEquals(FocusTarget.RowSlot("row_1", 0), focus)

        focus = nav.moveFocus(focus, FocusNavigator.Direction.UP, rows, FavoritesPosition.BOTTOM, 4, showAddButtons = false)
        assertEquals(FocusTarget.TopBar(0), focus)
    }

    @Test
    fun emptyRow_allowsFocusOnSinglePlusSlotZeroOnly() {
        val rows = listOf(HomeRow.emptyFavorites())
        val right = nav.moveFocus(
            FocusTarget.RowSlot(HomeRow.FAVORITES_ID, 0),
            FocusNavigator.Direction.RIGHT,
            rows,
            FavoritesPosition.TOP,
            4
        )
        assertEquals(FocusTarget.RowSlot(HomeRow.FAVORITES_ID, 0), right)
    }

    @Test
    fun stepMoveMode_movesTileWithinAndAcrossRows() {
        val rows = listOf(
            HomeRow.fromPackages(HomeRow.FAVORITES_ID, "FAVORITES", true, listOf("a", "b")),
            HomeRow.fromPackages("row_1", "GAMES", false, listOf("c"))
        )
        val start = FocusState.MoveMode(RowItem.App("a"), FocusTarget.RowSlot(HomeRow.FAVORITES_ID, 0), rows)
        val (afterRight, stateRight) = nav.stepMoveMode(start, FocusNavigator.Direction.RIGHT, rows, FavoritesPosition.TOP)
        assertEquals(listOf("b", "a"), afterRight[0].packages)
        assertEquals(FocusTarget.RowSlot(HomeRow.FAVORITES_ID, 1), stateRight.currentTarget)

        val (afterDown, stateDown) = nav.stepMoveMode(stateRight, FocusNavigator.Direction.DOWN, afterRight, FavoritesPosition.TOP)
        assertEquals(listOf("b"), afterDown[0].packages)
        assertEquals(listOf("c", "a"), afterDown[1].packages)
        assertEquals(FocusTarget.RowSlot("row_1", 1), stateDown.currentTarget)
    }

    @Test
    fun bottomUpOrder_traversesAddRowThenReversedCustomRowsThenBottomFavorites() {
        val rows = listOf(
            HomeRow.fromPackages(HomeRow.FAVORITES_ID, "FAVORITES", true, listOf("f1")),
            HomeRow.fromPackages("row_1", "ONE", false, listOf("a1")),
            HomeRow.fromPackages("row_2", "TWO", false, listOf("b1"))
        )
        // Visual order for BOTTOM_UP + Favorites BOTTOM: [AddRowButton, row_2, row_1, favorites]
        var f: FocusTarget = FocusTarget.TopBar(0)
        f = nav.moveFocus(f, FocusNavigator.Direction.DOWN, rows, FavoritesPosition.BOTTOM, 4, true, RowStackOrder.BOTTOM_UP)
        assertEquals(FocusTarget.AddRowButton, f)
        f = nav.moveFocus(f, FocusNavigator.Direction.DOWN, rows, FavoritesPosition.BOTTOM, 4, true, RowStackOrder.BOTTOM_UP)
        assertEquals(FocusTarget.RowSlot("row_2", 0), f)
        f = nav.moveFocus(f, FocusNavigator.Direction.DOWN, rows, FavoritesPosition.BOTTOM, 4, true, RowStackOrder.BOTTOM_UP)
        assertEquals(FocusTarget.RowSlot("row_1", 0), f)
        f = nav.moveFocus(f, FocusNavigator.Direction.DOWN, rows, FavoritesPosition.BOTTOM, 4, true, RowStackOrder.BOTTOM_UP)
        assertEquals(FocusTarget.RowSlot(HomeRow.FAVORITES_ID, 0), f)
    }
}
