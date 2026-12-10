package com.litelauncher.data

import com.litelauncher.model.AmbientGlowMode
import com.litelauncher.model.AmbientGlowPresets
import com.litelauncher.model.FavoritesPosition
import com.litelauncher.model.HomeRow
import com.litelauncher.model.LauncherConfig
import com.litelauncher.model.QuickButtonType
import com.litelauncher.model.QuickSettingItemType
import com.litelauncher.model.RowItem
import com.litelauncher.model.RowStackOrder
import com.litelauncher.model.TileLabelMode
import com.litelauncher.model.WallpaperConfig
import com.litelauncher.model.WallpaperType
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

class ConfigStore(private val configFile: File) {

    fun load(): LauncherConfig {
        if (!configFile.exists()) return LauncherConfig.defaultBlankSlate()
        return try {
            val raw = configFile.readText(Charsets.UTF_8)
            fromJson(raw)
        } catch (_: Exception) {
            LauncherConfig.defaultBlankSlate()
        }
    }

    fun save(config: LauncherConfig) {
        configFile.parentFile?.mkdirs()
        val tmpFile = File(configFile.parentFile, "${configFile.name}.tmp")
        val json = toJson(config)
        FileOutputStream(tmpFile).use { fos ->
            fos.write(json.toByteArray(Charsets.UTF_8))
            fos.fd.sync()
        }
        if (configFile.exists() && !configFile.delete()) {
            tmpFile.copyTo(configFile, overwrite = true)
            tmpFile.delete()
        } else if (!tmpFile.renameTo(configFile)) {
            tmpFile.copyTo(configFile, overwrite = true)
            tmpFile.delete()
        }
    }

    companion object {
        fun toJson(config: LauncherConfig): String {
            val root = JSONObject()
            root.put("schemaVersion", config.schemaVersion)
            root.put("favoritesPosition", config.favoritesPosition.name)
            root.put("rowStackOrder", config.rowStackOrder.name)
            root.put("showRowHeaders", config.showRowHeaders)
            root.put("showAddButtons", config.showAddButtons)
            root.put("showButtonHints", config.showButtonHints)
            root.put("tileLabelMode", config.tileLabelMode.name)

            val qbArr = JSONArray()
            config.quickButtons.distinct().forEach { qbArr.put(it.name) }
            root.put("quickButtons", qbArr)

            val qsiArr = JSONArray()
            config.quickSettingsItems.distinct().forEach { qsiArr.put(it.name) }
            root.put("quickSettingsItems", qsiArr)

            val wpObj = JSONObject()
            wpObj.put("type", config.wallpaper.type.name)
            if (config.wallpaper.uri != null) {
                wpObj.put("uri", config.wallpaper.uri)
            } else {
                wpObj.put("uri", JSONObject.NULL)
            }
            wpObj.put("scrimAlpha", config.wallpaper.scrimAlpha.coerceIn(WallpaperConfig.MIN_SCRIM, WallpaperConfig.MAX_SCRIM).toDouble())
            wpObj.put("ambientGlowMode", config.wallpaper.ambientGlowMode.name)
            wpObj.put("ambientGlowColor", config.wallpaper.ambientGlowColor)
            wpObj.put("ambientGlowIntensity", config.wallpaper.clampedGlowIntensity.toDouble())
            root.put("wallpaper", wpObj)

            val rowsArr = JSONArray()
            config.rows.forEach { row ->
                val rowObj = JSONObject()
                rowObj.put("id", row.id)
                rowObj.put("title", row.title)
                rowObj.put("isFavorites", row.isFavorites)
                val itemsArr = JSONArray()
                row.items.take(HomeRow.MAX_APPS_PER_ROW).forEach { item ->
                    val itemObj = JSONObject()
                    when (item) {
                        is RowItem.App -> {
                            itemObj.put("type", "app")
                            itemObj.put("package", item.packageName)
                        }
                        is RowItem.Folder -> {
                            if (!row.isFavorites) {
                                itemObj.put("type", "folder")
                                itemObj.put("id", item.id)
                                itemObj.put("title", item.title)
                                val fPkgs = JSONArray()
                                item.packages.take(RowItem.Folder.MAX_APPS_PER_FOLDER).forEach { fPkgs.put(it) }
                                itemObj.put("packages", fPkgs)
                            }
                        }
                    }
                    if (itemObj.length() > 0) itemsArr.put(itemObj)
                }
                rowObj.put("items", itemsArr)
                rowsArr.put(rowObj)
            }
            root.put("rows", rowsArr)
            return root.toString(2)
        }

        fun fromJson(raw: String): LauncherConfig {
            val root = JSONObject(raw)
            val schemaVersion = root.optInt("schemaVersion", LauncherConfig.CURRENT_SCHEMA_VERSION)
            val favoritesPosition = parseEnum(
                root.optString("favoritesPosition"),
                FavoritesPosition.TOP
            )
            val rowStackOrder = parseEnum(
                root.optString("rowStackOrder"),
                RowStackOrder.TOP_DOWN
            )
            val showRowHeaders = root.optBoolean("showRowHeaders", true)
            val showAddButtons = root.optBoolean("showAddButtons", true)
            val showButtonHints = root.optBoolean("showButtonHints", true)
            val tileLabelMode = parseEnum(
                root.optString("tileLabelMode"),
                TileLabelMode.FOCUSED_ONLY
            )

            val quickButtons = mutableListOf<QuickButtonType>()
            val qbArr = root.optJSONArray("quickButtons")
            if (qbArr != null) {
                for (i in 0 until qbArr.length()) {
                    val parsed = runCatching { QuickButtonType.valueOf(qbArr.optString(i)) }.getOrNull()
                    if (parsed != null && parsed !in quickButtons) {
                        quickButtons.add(parsed)
                    }
                }
            } else {
                quickButtons.addAll(LauncherConfig.DEFAULT_QUICK_BUTTONS)
            }

            val quickSettingsItems = mutableListOf<QuickSettingItemType>()
            val qsiArr = root.optJSONArray("quickSettingsItems")
            if (qsiArr != null) {
                for (i in 0 until qsiArr.length()) {
                    val parsed = runCatching { QuickSettingItemType.valueOf(qsiArr.optString(i)) }.getOrNull()
                    if (parsed != null && parsed !in quickSettingsItems) {
                        quickSettingsItems.add(parsed)
                    }
                }
            } else {
                quickSettingsItems.addAll(LauncherConfig.DEFAULT_QUICK_SETTINGS_ITEMS)
            }

            val wpObj = root.optJSONObject("wallpaper")
            val wallpaper = if (wpObj != null) {
                val type = parseEnum(wpObj.optString("type"), WallpaperType.DEFAULT_DARK)
                val uri = if (wpObj.isNull("uri")) null else wpObj.optString("uri").takeIf { it.isNotBlank() }
                val scrim = wpObj.optDouble("scrimAlpha", WallpaperConfig.DEFAULT_CUSTOM_SCRIM_ALPHA.toDouble())
                    .toFloat()
                    .coerceIn(WallpaperConfig.MIN_SCRIM, WallpaperConfig.MAX_SCRIM)
                val glowMode = parseEnum(wpObj.optString("ambientGlowMode"), AmbientGlowMode.OFF)
                val glowColor = wpObj.optInt("ambientGlowColor", AmbientGlowPresets.DEFAULT_COLOR)
                val glowIntensity = wpObj.optDouble("ambientGlowIntensity", WallpaperConfig.DEFAULT_GLOW_INTENSITY.toDouble())
                    .toFloat()
                    .coerceIn(WallpaperConfig.MIN_GLOW_INTENSITY, WallpaperConfig.MAX_GLOW_INTENSITY)
                if (type != WallpaperType.DEFAULT_DARK && uri == null) {
                    WallpaperConfig(
                        ambientGlowMode = glowMode,
                        ambientGlowColor = glowColor,
                        ambientGlowIntensity = glowIntensity
                    )
                } else {
                    WallpaperConfig(
                        type = type,
                        uri = uri,
                        scrimAlpha = scrim,
                        ambientGlowMode = glowMode,
                        ambientGlowColor = glowColor,
                        ambientGlowIntensity = glowIntensity
                    )
                }
            } else {
                WallpaperConfig()
            }

            val seenPackages = HashSet<String>()
            val seenFolderIds = HashSet<String>()
            val parsedRows = mutableListOf<HomeRow>()
            val rowsArr = root.optJSONArray("rows")
            if (rowsArr != null) {
                for (i in 0 until rowsArr.length()) {
                    val rowObj = rowsArr.optJSONObject(i) ?: continue
                    val id = rowObj.optString("id").takeIf { it.isNotBlank() } ?: "row_$i"
                    val isFav = rowObj.optBoolean("isFavorites", id == HomeRow.FAVORITES_ID)
                    val title = rowObj.optString("title", if (isFav) "FAVORITES" else "ROW $i")
                    val items = mutableListOf<RowItem>()

                    val itemsArr = rowObj.optJSONArray("items")
                    if (itemsArr != null) {
                        for (j in 0 until itemsArr.length()) {
                            if (items.size >= HomeRow.MAX_APPS_PER_ROW) break
                            val itemObj = itemsArr.optJSONObject(j) ?: continue
                            when (itemObj.optString("type")) {
                                "folder" -> {
                                    if (isFav) continue
                                    val rawFid = itemObj.optString("id").takeIf { it.isNotBlank() } ?: "folder_${i}_$j"
                                    val fid = if (seenFolderIds.add(rawFid)) rawFid else "${rawFid}_${i}_$j"
                                    val fTitle = itemObj.optString("title").trim().ifEmpty { "Folder" }
                                    val fPkgs = mutableListOf<String>()
                                    val fPkgArr = itemObj.optJSONArray("packages")
                                    if (fPkgArr != null) {
                                        for (k in 0 until fPkgArr.length()) {
                                            if (fPkgs.size >= RowItem.Folder.MAX_APPS_PER_FOLDER) break
                                            val pkg = fPkgArr.optString(k)
                                            if (pkg.isNotBlank() && seenPackages.add(pkg)) {
                                                fPkgs.add(pkg)
                                            }
                                        }
                                    }
                                    items.add(RowItem.Folder(id = fid, title = fTitle, packages = fPkgs))
                                }
                                else -> {
                                    val pkg = itemObj.optString("package")
                                    if (pkg.isNotBlank() && seenPackages.add(pkg)) {
                                        items.add(RowItem.App(pkg))
                                    }
                                }
                            }
                        }
                    } else {
                        // Legacy schema migration: read flat "packages" array
                        val pkgArr = rowObj.optJSONArray("packages")
                        if (pkgArr != null) {
                            for (j in 0 until pkgArr.length()) {
                                if (items.size >= HomeRow.MAX_APPS_PER_ROW) break
                                val pkg = pkgArr.optString(j)
                                if (pkg.isNotBlank() && seenPackages.add(pkg)) {
                                    items.add(RowItem.App(pkg))
                                }
                            }
                        }
                    }
                    parsedRows.add(HomeRow(id = id, title = title, isFavorites = isFav, items = items))
                }
            }

            val normalizedRows = normalizeRows(parsedRows)
            return LauncherConfig(
                schemaVersion = schemaVersion,
                favoritesPosition = favoritesPosition,
                rowStackOrder = rowStackOrder,
                showRowHeaders = showRowHeaders,
                showAddButtons = showAddButtons,
                showButtonHints = showButtonHints,
                tileLabelMode = tileLabelMode,
                quickButtons = quickButtons,
                quickSettingsItems = quickSettingsItems,
                wallpaper = wallpaper,
                rows = normalizedRows
            )
        }

        private fun normalizeRows(rows: List<HomeRow>): List<HomeRow> {
            val fav = rows.firstOrNull { it.isFavorites || it.id == HomeRow.FAVORITES_ID }
                ?.copy(id = HomeRow.FAVORITES_ID, isFavorites = true)
                ?: HomeRow.emptyFavorites()
            val custom = rows.filterNot { it.isFavorites || it.id == HomeRow.FAVORITES_ID }
            return listOf(fav) + custom
        }

        private inline fun <reified T : Enum<T>> parseEnum(value: String?, fallback: T): T {
            if (value.isNullOrBlank()) return fallback
            return runCatching { enumValueOf<T>(value) }.getOrDefault(fallback)
        }
    }
}
