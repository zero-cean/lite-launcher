package com.litelauncher.core

import com.litelauncher.model.FavoritesPosition
import com.litelauncher.model.HomeRow
import com.litelauncher.model.RowItem

class HomeGridModel {

    sealed class AddResult {
        data class Updated(val rows: List<HomeRow>) : AddResult()
        data class RowFull(val rowId: String) : AddResult()
        data class RowNotFound(val rowId: String) : AddResult()
    }

    sealed class AddFolderResult {
        data class Updated(val rows: List<HomeRow>, val folder: RowItem.Folder, val slotIndex: Int) : AddFolderResult()
        data class RowFull(val rowId: String) : AddFolderResult()
        data class RowNotFound(val rowId: String) : AddFolderResult()
        object NotAllowedInFavorites : AddFolderResult()
    }

    fun visualRowOrder(rows: List<HomeRow>, favoritesPosition: FavoritesPosition): List<HomeRow> {
        val fav = rows.firstOrNull { it.isFavorites } ?: HomeRow.emptyFavorites()
        val custom = rows.filterNot { it.isFavorites }
        return when (favoritesPosition) {
            FavoritesPosition.TOP -> listOf(fav) + custom
            FavoritesPosition.BOTTOM -> custom + listOf(fav)
        }
    }

    fun addOrMovePackageToRow(rows: List<HomeRow>, packageName: String, targetRowId: String): AddResult {
        val targetRow = rows.firstOrNull { it.id == targetRowId } ?: return AddResult.RowNotFound(targetRowId)
        if (targetRow.items.any { it is RowItem.App && it.packageName == packageName }) {
            return AddResult.Updated(rows)
        }
        if (targetRow.items.size >= HomeRow.MAX_APPS_PER_ROW) {
            return AddResult.RowFull(targetRowId)
        }
        // Strict global uniqueness: strip package from all top-level items and all folders first
        val stripped = stripPackagesGlobally(rows, setOf(packageName))
        val updated = stripped.map { row ->
            if (row.id == targetRowId) row.copy(items = row.items + RowItem.App(packageName))
            else row
        }
        return AddResult.Updated(updated)
    }

    fun removePackageFromRow(rows: List<HomeRow>, rowId: String, packageName: String): List<HomeRow> =
        rows.map { row ->
            if (row.id == rowId) {
                row.copy(items = row.items.filterNot { it is RowItem.App && it.packageName == packageName })
            } else {
                row
            }
        }

    fun addFolderToRow(rows: List<HomeRow>, targetRowId: String, title: String): AddFolderResult {
        val targetRow = rows.firstOrNull { it.id == targetRowId } ?: return AddFolderResult.RowNotFound(targetRowId)
        if (targetRow.isFavorites) return AddFolderResult.NotAllowedInFavorites
        if (targetRow.items.size >= HomeRow.MAX_APPS_PER_ROW) return AddFolderResult.RowFull(targetRowId)

        val existingFolderIds = rows.flatMap { row ->
            row.items.mapNotNull { (it as? RowItem.Folder)?.id }
        }.toSet()
        var counter = 1
        while ("folder_$counter" in existingFolderIds) counter++
        val cleanTitle = title.trim().ifEmpty { "Folder" }
        val folder = RowItem.Folder(id = "folder_$counter", title = cleanTitle, packages = emptyList())
        val slotIndex = targetRow.items.size
        val updated = rows.map { row ->
            if (row.id == targetRowId) row.copy(items = row.items + folder) else row
        }
        return AddFolderResult.Updated(updated, folder, slotIndex)
    }

    fun renameFolder(rows: List<HomeRow>, rowId: String, folderId: String, newTitle: String): List<HomeRow> {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return rows
        return rows.map { row ->
            if (row.id != rowId) row
            else row.copy(items = row.items.map { item ->
                if (item is RowItem.Folder && item.id == folderId) item.copy(title = trimmed) else item
            })
        }
    }

    fun deleteFolder(rows: List<HomeRow>, rowId: String, folderId: String): List<HomeRow> =
        rows.map { row ->
            if (row.id != rowId) row
            else row.copy(items = row.items.filterNot { it is RowItem.Folder && it.id == folderId })
        }

    fun addPackagesToFolder(
        rows: List<HomeRow>,
        rowId: String,
        folderId: String,
        packagesToAdd: List<String>
    ): List<HomeRow> {
        val targetFolder = rows.firstOrNull { it.id == rowId }?.findFolder(folderId) ?: return rows
        val remaining = (RowItem.Folder.MAX_APPS_PER_FOLDER - targetFolder.packages.size).coerceAtLeast(0)
        if (remaining == 0) return rows

        val toAdd = packagesToAdd
            .distinct()
            .filter { it.isNotBlank() && it !in targetFolder.packages }
            .take(remaining)
        if (toAdd.isEmpty()) return rows

        val stripped = stripPackagesGlobally(rows, toAdd.toSet())
        return stripped.map { row ->
            if (row.id != rowId) row
            else row.copy(items = row.items.map { item ->
                if (item is RowItem.Folder && item.id == folderId) {
                    item.copy(packages = item.packages + toAdd)
                } else {
                    item
                }
            })
        }
    }

    fun removePackageFromFolder(rows: List<HomeRow>, rowId: String, folderId: String, packageName: String): List<HomeRow> =
        rows.map { row ->
            if (row.id != rowId) row
            else row.copy(items = row.items.map { item ->
                if (item is RowItem.Folder && item.id == folderId) {
                    item.copy(packages = item.packages.filterNot { it == packageName })
                } else {
                    item
                }
            })
        }

    fun reorderPackageInFolder(
        rows: List<HomeRow>,
        rowId: String,
        folderId: String,
        fromIndex: Int,
        toIndex: Int
    ): Pair<List<HomeRow>, Int> {
        val folder = rows.firstOrNull { it.id == rowId }?.findFolder(folderId) ?: return rows to fromIndex
        if (fromIndex !in folder.packages.indices) return rows to fromIndex
        val clampedTo = toIndex.coerceIn(0, folder.packages.lastIndex)
        if (clampedTo == fromIndex) return rows to fromIndex

        val mutable = folder.packages.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(clampedTo, moved)

        val updated = rows.map { row ->
            if (row.id != rowId) row
            else row.copy(items = row.items.map { item ->
                if (item is RowItem.Folder && item.id == folderId) item.copy(packages = mutable) else item
            })
        }
        return updated to clampedTo
    }

    fun movePackageInRow(rows: List<HomeRow>, rowId: String, fromIndex: Int, delta: Int): Pair<List<HomeRow>, Int> {
        val row = rows.firstOrNull { it.id == rowId } ?: return rows to fromIndex
        if (fromIndex !in row.items.indices) return rows to fromIndex
        val toIndex = (fromIndex + delta).coerceIn(0, row.items.lastIndex)
        if (toIndex == fromIndex) return rows to fromIndex
        val mutable = row.items.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        val updated = rows.map { if (it.id == rowId) it.copy(items = mutable) else it }
        return updated to toIndex
    }

    fun transferOrSwapAcrossRows(
        rows: List<HomeRow>,
        fromRowId: String,
        fromIndex: Int,
        toRowId: String,
        preferredColumn: Int
    ): Pair<List<HomeRow>, Int>? {
        if (fromRowId == toRowId) return null
        val source = rows.firstOrNull { it.id == fromRowId } ?: return null
        val target = rows.firstOrNull { it.id == toRowId } ?: return null
        if (fromIndex !in source.items.indices) return null

        val movingItem = source.items[fromIndex]
        // Rule: Folders are allowed in Custom Rows only (never in Favorites)
        if (movingItem is RowItem.Folder && target.isFavorites) return null

        val srcList = source.items.toMutableList()
        val dstList = target.items.toMutableList()

        val landedIndex: Int
        if (dstList.size < HomeRow.MAX_APPS_PER_ROW) {
            srcList.removeAt(fromIndex)
            landedIndex = preferredColumn.coerceIn(0, dstList.size)
            dstList.add(landedIndex, movingItem)
        } else {
            // Target row is full: swap cleanly with the tile at preferredColumn
            landedIndex = preferredColumn.coerceIn(0, dstList.lastIndex)
            val swappedItem = dstList[landedIndex]
            // Never swap a Folder into Favorites either
            if (swappedItem is RowItem.Folder && source.isFavorites) return null
            dstList[landedIndex] = movingItem
            srcList[fromIndex] = swappedItem
        }

        val updated = rows.map { row ->
            when (row.id) {
                fromRowId -> row.copy(items = srcList)
                toRowId -> row.copy(items = dstList)
                else -> row
            }
        }
        return updated to landedIndex
    }

    fun addCustomRow(rows: List<HomeRow>, title: String): Pair<List<HomeRow>, HomeRow> {
        val existingIds = rows.map { it.id }.toSet()
        var counter = 1
        while ("row_$counter" in existingIds) counter++
        val cleanTitle = title.trim().ifEmpty { "ROW $counter" }.uppercase()
        val newRow = HomeRow(
            id = "row_$counter",
            title = cleanTitle,
            isFavorites = false,
            items = emptyList()
        )
        return (rows + newRow) to newRow
    }

    fun renameCustomRow(rows: List<HomeRow>, rowId: String, newTitle: String): List<HomeRow> {
        val trimmed = newTitle.trim().uppercase()
        if (trimmed.isEmpty()) return rows
        return rows.map { row ->
            if (row.id == rowId && !row.isFavorites) row.copy(title = trimmed) else row
        }
    }

    fun deleteCustomRow(rows: List<HomeRow>, rowId: String): List<HomeRow> =
        rows.filterNot { it.id == rowId && !it.isFavorites }

    fun reorderCustomRow(rows: List<HomeRow>, rowId: String, delta: Int): List<HomeRow> {
        val fav = rows.firstOrNull { it.isFavorites } ?: HomeRow.emptyFavorites()
        val custom = rows.filterNot { it.isFavorites }.toMutableList()
        val idx = custom.indexOfFirst { it.id == rowId }
        if (idx == -1) return rows
        val target = (idx + delta).coerceIn(0, custom.lastIndex)
        if (target == idx) return rows
        val item = custom.removeAt(idx)
        custom.add(target, item)
        return listOf(fav) + custom
    }

    fun pruneUninstalled(rows: List<HomeRow>, installedPackages: Set<String>): List<HomeRow> =
        rows.map { row ->
            var changed = false
            val filtered = buildList {
                row.items.forEach { item ->
                    when (item) {
                        is RowItem.App -> {
                            if (item.packageName in installedPackages) add(item)
                            else changed = true
                        }
                        is RowItem.Folder -> {
                            val kept = item.packages.filter { it in installedPackages }
                            if (kept.size != item.packages.size) {
                                changed = true
                                add(item.copy(packages = kept))
                            } else {
                                add(item)
                            }
                        }
                    }
                }
            }
            if (changed) row.copy(items = filtered) else row
        }

    private fun stripPackagesGlobally(rows: List<HomeRow>, packagesToStrip: Set<String>): List<HomeRow> =
        rows.map { row ->
            row.copy(
                items = row.items.mapNotNull { item ->
                    when (item) {
                        is RowItem.App -> if (item.packageName in packagesToStrip) null else item
                        is RowItem.Folder -> {
                            if (item.packages.any { it in packagesToStrip }) {
                                item.copy(packages = item.packages.filterNot { it in packagesToStrip })
                            } else {
                                item
                            }
                        }
                    }
                }
            )
        }
}
