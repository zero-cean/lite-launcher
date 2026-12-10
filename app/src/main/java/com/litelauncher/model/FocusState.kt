package com.litelauncher.model

sealed class FocusTarget {
    data class TopBar(val buttonIndex: Int) : FocusTarget()
    data class RowSlot(val rowId: String, val slotIndex: Int) : FocusTarget()
    object AddRowButton : FocusTarget()
}

sealed class FocusState {
    data class Idle(val target: FocusTarget) : FocusState()
    data class MoveMode(
        val movingItem: RowItem,
        val currentTarget: FocusTarget.RowSlot,
        val originalRows: List<HomeRow>
    ) : FocusState()
}
