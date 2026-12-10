package com.litelauncher.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DisplayRouterTest {

    private val router = DisplayRouter()

    @Test
    fun resolveAlternateDisplay_fromBottomScreen_prefersDefaultTopDisplay() {
        val target = router.resolveAlternateDisplayId(
            currentDisplayId = 2,
            availableDisplayIds = listOf(0, 2, 3)
        )
        assertEquals(0, target)
    }

    @Test
    fun resolveAlternateDisplay_fromDefaultTopScreen_picksSecondaryDisplay() {
        val target = router.resolveAlternateDisplayId(
            currentDisplayId = 0,
            availableDisplayIds = listOf(0, 2)
        )
        assertEquals(2, target)
    }

    @Test
    fun resolveAlternateDisplay_singleDisplay_returnsNull() {
        val target = router.resolveAlternateDisplayId(
            currentDisplayId = 0,
            availableDisplayIds = listOf(0)
        )
        assertNull(target)
    }
}
