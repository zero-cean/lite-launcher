package com.litelauncher.core

import com.litelauncher.model.FavoritesPosition
import com.litelauncher.model.HomeRow
import com.litelauncher.model.RowItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeGridModelTest {

    private val model = HomeGridModel()

    @Test
    fun addOrMovePackage_enforcesRowCapOfFive() {
        val rows = listOf(HomeRow.fromPackages(HomeRow.FAVORITES_ID, "FAVORITES", true, listOf("a", "b", "c", "d", "e")))
        val result = model.addOrMovePackageToRow(rows, "f", HomeRow.FAVORITES_ID)
        assertTrue(result is HomeGridModel.AddResult.RowFull)
    }

    @Test
    fun addOrMovePackage_enforcesGlobalUniquenessByMovingFromOldRow() {
        val rows = listOf(
            HomeRow.fromPackages(HomeRow.FAVORITES_ID, "FAVORITES", true, listOf("a", "b")),
            HomeRow.fromPackages("row_1", "EMULATORS", false, listOf("c"))
        )
        val result = model.addOrMovePackageToRow(rows, "a", "row_1")
        assertTrue(result is HomeGridModel.AddResult.Updated)
        val updated = (result as HomeGridModel.AddResult.Updated).rows
        assertEquals(listOf("b"), updated[0].packages)
        assertEquals(listOf("c", "a"), updated[1].packages)
    }

    @Test
    fun customRowCrud_keepsFavoritesProtectedAndAllowsZeroCustomRows() {
        val start = listOf(HomeRow.emptyFavorites())
        val (withOne, r1) = model.addCustomRow(start, "Emulators")
        assertEquals("EMULATORS", r1.title)
        assertEquals(2, withOne.size)

        val renamed = model.renameCustomRow(withOne, r1.id, "Retro")
        assertEquals("RETRO", renamed[1].title)

        val tryDelFav = model.deleteCustomRow(renamed, HomeRow.FAVORITES_ID)
        assertEquals(2, tryDelFav.size)

        val backToFavOnly = model.deleteCustomRow(renamed, r1.id)
        assertEquals(1, backToFavOnly.size)
        assertTrue(backToFavOnly.first().isFavorites)
    }

    @Test
    fun transferOrSwapAcrossRows_swapsWhenDestinationFull() {
        val rows = listOf(
            HomeRow.fromPackages(HomeRow.FAVORITES_ID, "FAVORITES", true, listOf("a", "b", "c", "d", "e")),
            HomeRow.fromPackages("row_1", "GAMES", false, listOf("x", "y"))
        )
        val (updated, landedIdx) = model.transferOrSwapAcrossRows(rows, "row_1", 0, HomeRow.FAVORITES_ID, 2)!!
        assertEquals(2, landedIdx)
        assertEquals(listOf("a", "b", "x", "d", "e"), updated[0].packages)
        assertEquals(listOf("c", "y"), updated[1].packages)
    }

    @Test
    fun visualRowOrder_respectsTopAndBottomFavoritesPosition() {
        val rows = listOf(
            HomeRow.emptyFavorites(),
            HomeRow("row_1", "ONE", false),
            HomeRow("row_2", "TWO", false)
        )
        assertEquals(listOf(HomeRow.FAVORITES_ID, "row_1", "row_2"), model.visualRowOrder(rows, FavoritesPosition.TOP).map { it.id })
        assertEquals(listOf("row_1", "row_2", HomeRow.FAVORITES_ID), model.visualRowOrder(rows, FavoritesPosition.BOTTOM).map { it.id })
    }

    @Test
    fun pruneUninstalled_removesMissingPackagesAndKeepsEmptyFolders() {
        val rows = listOf(
            HomeRow.fromPackages(HomeRow.FAVORITES_ID, "FAVORITES", true, listOf("a", "b", "c")),
            HomeRow("row_1", "CUSTOM", false, listOf(RowItem.Folder("folder_1", "Retro", listOf("gone"))))
        )
        val pruned = model.pruneUninstalled(rows, setOf("a", "c"))
        assertEquals(listOf("a", "c"), pruned[0].packages)
        val folder = pruned[1].findFolder("folder_1")!!
        assertTrue(folder.isEmpty)
    }

    @Test
    fun folderRules_customRowsOnlyNineCapGlobalUniquenessAndMoveBlocksFavorites() {
        val start = listOf(
            HomeRow.fromPackages(HomeRow.FAVORITES_ID, "FAVORITES", true, listOf("fav1")),
            HomeRow.fromPackages("row_1", "EMULATORS", false, listOf("emu1"))
        )

        // Blocked in Favorites
        val favAttempt = model.addFolderToRow(start, HomeRow.FAVORITES_ID, "Bad")
        assertTrue(favAttempt is HomeGridModel.AddFolderResult.NotAllowedInFavorites)

        // Allowed in custom row
        val added = model.addFolderToRow(start, "row_1", "Retro") as HomeGridModel.AddFolderResult.Updated
        assertEquals("Retro", added.folder.title)
        assertEquals(1, added.slotIndex)

        // Adding 11 packages caps at 9 and strips fav1 & emu1 globally
        val many = listOf("fav1", "emu1", "p3", "p4", "p5", "p6", "p7", "p8", "p9", "p10", "p11")
        val populated = model.addPackagesToFolder(added.rows, "row_1", added.folder.id, many)
        assertTrue(populated[0].items.isEmpty())
        assertEquals(1, populated[1].items.size)
        val folder = populated[1].findFolder(added.folder.id)!!
        assertEquals(9, folder.packages.size)
        assertEquals(listOf("fav1", "emu1", "p3", "p4", "p5", "p6", "p7", "p8", "p9"), folder.packages)

        // Moving folder into Favorites is blocked
        assertNull(model.transferOrSwapAcrossRows(populated, "row_1", 0, HomeRow.FAVORITES_ID, 0))

        // Pulling an app out of folder into Favorites enforces uniqueness
        val movedOut = model.addOrMovePackageToRow(populated, "fav1", HomeRow.FAVORITES_ID) as HomeGridModel.AddResult.Updated
        assertEquals(listOf("fav1"), movedOut.rows[0].packages)
        assertEquals(8, movedOut.rows[1].findFolder(added.folder.id)!!.packages.size)
    }
}
