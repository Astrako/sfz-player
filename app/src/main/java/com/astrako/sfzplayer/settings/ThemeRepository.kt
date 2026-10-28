package com.astrako.sfzplayer.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class SavedTheme(
    val id: String,
    val name: String,
    val colors: CustomThemeColors,
    val createdAt: Long = 0L
)

class ThemeRepository(context: Context) {
    private val file = File(context.filesDir, "themes.json")
    private val _themes = MutableStateFlow<List<SavedTheme>>(emptyList())
    val themes: StateFlow<List<SavedTheme>> = _themes.asStateFlow()

    init {
        _themes.value = read()
    }

    fun save(name: String, colors: CustomThemeColors): SavedTheme {
        val clean = name.trim().ifBlank { "Custom theme" }
        synchronized(this) {
            val existing = _themes.value.firstOrNull {
                it.name.equals(clean, ignoreCase = true)
            }
            val theme = existing?.copy(colors = colors)
                ?: SavedTheme(
                    id = UUID.randomUUID().toString(),
                    name = clean,
                    colors = colors,
                    createdAt = System.currentTimeMillis()
                )
            _themes.value = if (existing != null) {
                _themes.value.map { if (it.id == existing.id) theme else it }
            } else {
                _themes.value + theme
            }
            persist()
            return theme
        }
    }

    fun delete(theme: SavedTheme) {
        synchronized(this) {
            _themes.value = _themes.value.filterNot { it.id == theme.id }
            persist()
        }
    }

    fun exportJson(): String = JSONObject().apply {
        put("version", 1)
        put("themes", JSONArray().apply {
            _themes.value.forEach { theme ->
                put(JSONObject().apply {
                    put("name", theme.name)
                    put("createdAt", theme.createdAt)
                    put("dark", theme.colors.dark)
                    put("primary", theme.colors.primary)
                    put("secondary", theme.colors.secondary)
                    put("background", theme.colors.background)
                    put("surface", theme.colors.surface)
                })
            }
        })
    }.toString(2)

    fun importJson(raw: String): Int {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return 0
        val array = root.optJSONArray("themes") ?: return 0
        var imported = 0
        synchronized(this) {
            val next = _themes.value.toMutableList()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                if (name.isBlank()) continue
                val colors = CustomThemeColors(
                    dark = obj.optBoolean("dark", true),
                    primary = obj.optInt("primary", 0xFF78E0CB.toInt()),
                    secondary = obj.optInt("secondary", 0xFFF0BE8A.toInt()),
                    background = obj.optInt("background", 0xFF090B10.toInt()),
                    surface = obj.optInt("surface", 0xFF0F131B.toInt())
                )
                val existing = next.indexOfFirst { it.name.equals(name, ignoreCase = true) }
                val theme = if (existing >= 0) {
                    next[existing].copy(colors = colors)
                } else {
                    SavedTheme(
                        id = UUID.randomUUID().toString(),
                        name = name,
                        colors = colors,
                        createdAt = System.currentTimeMillis()
                    )
                }
                if (existing >= 0) next[existing] = theme else next.add(theme)
                imported++
            }
            _themes.value = next
            persist()
        }
        return imported
    }

    private fun read(): List<SavedTheme> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val array = JSONObject(file.readText()).optJSONArray("themes") ?: return emptyList()
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val name = obj.optString("name").trim()
                    if (name.isBlank()) continue
                    add(
                        SavedTheme(
                            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                            name = name,
                            colors = CustomThemeColors(
                                dark = obj.optBoolean("dark", true),
                                primary = obj.optInt("primary", 0xFF78E0CB.toInt()),
                                secondary = obj.optInt("secondary", 0xFFF0BE8A.toInt()),
                                background = obj.optInt("background", 0xFF090B10.toInt()),
                                surface = obj.optInt("surface", 0xFF0F131B.toInt())
                            ),
                            createdAt = obj.optLong("createdAt")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persist() {
        val root = JSONObject().apply {
            put("version", 1)
            put("themes", JSONArray().apply {
                _themes.value.forEach { theme ->
                    put(JSONObject().apply {
                        put("id", theme.id)
                        put("name", theme.name)
                        put("createdAt", theme.createdAt)
                        put("dark", theme.colors.dark)
                        put("primary", theme.colors.primary)
                        put("secondary", theme.colors.secondary)
                        put("background", theme.colors.background)
                        put("surface", theme.colors.surface)
                    })
                }
            })
        }
        val temp = File(file.parentFile, "themes.json.tmp")
        temp.writeText(root.toString())
        if (!temp.renameTo(file)) {
            file.writeText(root.toString())
            temp.delete()
        }
    }
}
