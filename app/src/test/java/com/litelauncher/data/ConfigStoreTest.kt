package com.litelauncher.data

import com.litelauncher.model.AmbientGlowMode
import com.litelauncher.model.AmbientGlowPresets
import com.litelauncher.model.FavoritesPosition
import com.litelauncher.model.HomeRow
import com.litelauncher.model.LauncherConfig
import com.litelauncher.model.QuickButtonType
import com.litelauncher.model.QuickSettingItemType
import com.litelauncher.model.RowItem
import com.litelauncher.model.TileLabelMode
import com.litelauncher.model.WallpaperConfig
import com.litelauncher.model.WallpaperType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ConfigStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun loadMissingFile_returnsBlankSlateDefault() {
        val store = ConfigStore(File(tempFolder.root, "missing.json"))
        val cfg = store.load()

        assertEquals(FavoritesPosition.TOP, cfg.favoritesPosition)
        assertEquals(TileLabelMode.FOCUSED_ONLY, cfg.tileLabelMode)
        assertEquals(1, cfg.rows.size)
        assertTrue(cfg.rows.first().isFavorites)
        assertTrue(cfg.rows.first().packages.isEmpty())
    }

    @Test
    fun saveAndLoad_roundTripsAllFields() {
        val file = File(tempFolder.root, "launcher_config.json")
        val store = ConfigStore(file)
        val original = LauncherConfig(
            favoritesPosition = FavoritesPosition.BOTTOM,
            showRowHeaders = false,
            tileLabelMode = TileLabelMode.HIDDEN,
            quickButtons = listOf(
                QuickButtonType.NOTIFICATIONS,
                QuickButtonType.WIFI,
                QuickButtonType.BLUETOOTH,
                QuickButtonType.ANDROID_SETTINGS
            ),
            quickSettingsItems = listOf(QuickSettingItemType.BRIGHTNESS, QuickSettingItemType.VOLUME, QuickSettingItemType.WIFI),
            wallpaper = WallpaperConfig(
                type = WallpaperType.ANIMATED_GIF,
                uri = "content://docs/aurora.gif",
                scrimAlpha = 0.6f,
                ambientGlowMode = AmbientGlowMode.FIXED_COLOR,
                ambientGlowColor = AmbientGlowPresets.ALL[3].colorInt,
                ambientGlowIntensity = 0.7f
            ),
            rows = listOf(
                HomeRow.fromPackages(HomeRow.FAVORITES_ID, "FAVORITES", true, listOf("com.a", "com.b")),
                HomeRow(
                    id = "row_1",
                    title = "EMULATORS",
                    isFavorites = false,
                    items = listOf(
                        RowItem.App("com.c"),
                        RowItem.Folder("folder_1", "Retro", listOf("com.d", "com.e"))
                    )
                )
            )
        )

        store.save(original)
        val loaded = store.load()

        assertEquals(original, loaded)
    }

    @Test
    fun fromJson_enforcesGlobalUniquenessAndRowCapAndScrimClamp() {
        val json = """
            {
              "schemaVersion": 1,
              "wallpaper": { "type": "ANIMATED_GIF", "uri": "content://x.gif", "scrimAlpha": 2.5 },
              "rows": [
                { "id": "favorites", "title": "FAVORITES", "isFavorites": true, "packages": ["a", "b", "c", "d", "e", "f"] },
                { "id": "row_1", "title": "CUSTOM", "isFavorites": false, "packages": ["a", "g"] }
              ]
            }
        """.trimIndent()

        val parsed = ConfigStore.fromJson(json)
        assertEquals(0.85f, parsed.wallpaper.scrimAlpha, 0.001f)
        assertEquals(AmbientGlowMode.OFF, parsed.wallpaper.ambientGlowMode)
        assertEquals(AmbientGlowPresets.DEFAULT_COLOR, parsed.wallpaper.ambientGlowColor)
        assertEquals(WallpaperConfig.DEFAULT_GLOW_INTENSITY, parsed.wallpaper.ambientGlowIntensity, 0.001f)
        assertEquals(listOf("a", "b", "c", "d", "e"), parsed.rows[0].packages)
        assertEquals(listOf("g"), parsed.rows[1].packages)
    }

    @Test
    fun fromJson_clampsAmbientGlowIntensity() {
        val json = """
            {
              "schemaVersion": 1,
              "wallpaper": {
                "type": "DEFAULT_DARK",
                "ambientGlowMode": "DYNAMIC",
                "ambientGlowIntensity": 5.0
              }
            }
        """.trimIndent()
        val parsed = ConfigStore.fromJson(json)
        assertEquals(AmbientGlowMode.DYNAMIC, parsed.wallpaper.ambientGlowMode)
        assertEquals(WallpaperConfig.MAX_GLOW_INTENSITY, parsed.wallpaper.ambientGlowIntensity, 0.001f)
    }

    @Test
    fun fromJson_enforcesFolderNineAppCapUniquenessAndStripsFavoritesFolders() {
        val json = """
            {
              "schemaVersion": 1,
              "rows": [
                {
                  "id": "favorites",
                  "title": "FAVORITES",
                  "isFavorites": true,
                  "items": [
                    { "type": "app", "package": "a" },
                    { "type": "folder", "id": "bad_fav_folder", "title": "Nope", "packages": ["z"] }
                  ]
                },
                {
                  "id": "row_1",
                  "title": "CUSTOM",
                  "isFavorites": false,
                  "items": [
                    {
                      "type": "folder",
                      "id": "folder_1",
                      "title": "Retro",
                      "packages": ["a", "p1", "p2", "p3", "p4", "p5", "p6", "p7", "p8", "p9", "p10"]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        val parsed = ConfigStore.fromJson(json)
        assertEquals(listOf(RowItem.App("a")), parsed.rows[0].items)
        val folder = parsed.rows[1].findFolder("folder_1")!!
        assertEquals(9, folder.packages.size)
        assertEquals(listOf("p1", "p2", "p3", "p4", "p5", "p6", "p7", "p8", "p9"), folder.packages)
    }

    @Test
    fun loadCorruptFile_fallsBackToBlankSlate() {
        val file = File(tempFolder.root, "corrupt.json")
        file.writeText("{not valid json!!!")
        val store = ConfigStore(file)
        val cfg = store.load()

        assertEquals(LauncherConfig.defaultBlankSlate(), cfg)
    }
}
