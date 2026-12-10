package com.litelauncher.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationMapperTest {

    @Test
    fun mapAndSort_deduplicatesGroupSummaryFiltersBlanksAndSortsNewestFirst() {
        val raw = listOf(
            NotificationMapper.RawRecord("g_sum", "com.chat", "Chat", "2 messages", "", 300L, true, true, "grp1"),
            NotificationMapper.RawRecord("g_1", "com.chat", "Chat", "Alice", "Hi!", 100L, true, false, "grp1"),
            NotificationMapper.RawRecord("g_2", "com.chat", "Chat", "Bob", "Ready?", 250L, true, false, "grp1"),
            NotificationMapper.RawRecord("blank", "com.sys", "Sys", "   ", "", 400L, false, false, null),
            NotificationMapper.RawRecord("ongoing", "com.music", "Music", "Now Playing", "Track 1", 200L, false, false, null)
        )

        val mapped = NotificationMapper.mapAndSort(raw)
        assertEquals(listOf("g_2", "ongoing", "g_1"), mapped.map { it.key })
        assertTrue(mapped[0].isClearable)
        assertFalse(mapped[1].isClearable)
    }
}
