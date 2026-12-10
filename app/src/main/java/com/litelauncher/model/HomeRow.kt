package com.litelauncher.model

sealed class RowItem {
    data class App(val packageName: String) : RowItem()

    data class Folder(
        val id: String,
        val title: String,
        val packages: List<String> = emptyList()
    ) : RowItem() {
        val isFull: Boolean get() = packages.size >= MAX_APPS_PER_FOLDER
        val isEmpty: Boolean get() = packages.isEmpty()

        companion object {
            const val MAX_APPS_PER_FOLDER: Int = 9
        }
    }
}

data class HomeRow(
    val id: String,
    val title: String,
    val isFavorites: Boolean,
    val items: List<RowItem> = emptyList()
) {
    companion object {
        const val FAVORITES_ID: String = "favorites"
        const val MAX_APPS_PER_ROW: Int = 5

        fun emptyFavorites(): HomeRow = HomeRow(
            id = FAVORITES_ID,
            title = "FAVORITES",
            isFavorites = true,
            items = emptyList()
        )

        fun fromPackages(
            id: String,
            title: String,
            isFavorites: Boolean,
            packages: List<String>
        ): HomeRow = HomeRow(
            id = id,
            title = title,
            isFavorites = isFavorites,
            items = packages.map { RowItem.App(it) }
        )
    }

    val isFull: Boolean get() = items.size >= MAX_APPS_PER_ROW
    val isEmpty: Boolean get() = items.isEmpty()

    /** Top-level app package names in this row (excludes folders). */
    val packages: List<String>
        get() = items.mapNotNull { (it as? RowItem.App)?.packageName }

    fun findFolder(folderId: String): RowItem.Folder? =
        items.firstOrNull { it is RowItem.Folder && it.id == folderId } as? RowItem.Folder
}
