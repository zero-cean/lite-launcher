package com.litelauncher.core

import com.litelauncher.model.NotificationItem

object NotificationMapper {

    data class RawRecord(
        val key: String,
        val packageName: String,
        val appLabel: String,
        val title: String,
        val text: String,
        val postTimeMs: Long,
        val isClearable: Boolean,
        val isGroupSummary: Boolean,
        val groupKey: String?
    )

    fun mapAndSort(records: List<RawRecord>): List<NotificationItem> {
        val groupsWithChildren = records
            .filter { !it.isGroupSummary && it.groupKey != null }
            .mapNotNull { it.groupKey }
            .toSet()

        return records
            .asSequence()
            .filterNot { it.isGroupSummary && it.groupKey in groupsWithChildren }
            .map { rec ->
                NotificationItem(
                    key = rec.key,
                    packageName = rec.packageName,
                    appLabel = rec.appLabel.trim().ifEmpty { rec.packageName },
                    title = rec.title.trim(),
                    text = rec.text.trim(),
                    postTimeMs = rec.postTimeMs,
                    isClearable = rec.isClearable
                )
            }
            .filter { it.title.isNotEmpty() || it.text.isNotEmpty() }
            .sortedByDescending { it.postTimeMs }
            .toList()
    }
}
