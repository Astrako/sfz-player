package com.astrako.sfzplayer.player

import android.content.Context
import android.net.Uri
import com.astrako.sfzplayer.R
import com.astrako.sfzplayer.settings.CustomThemeColors
import com.astrako.sfzplayer.settings.SavedTheme
import com.astrako.sfzplayer.settings.SettingsRepository
import com.astrako.sfzplayer.settings.ThemeMode
import com.astrako.sfzplayer.settings.ThemeRepository
import com.astrako.sfzplayer.settings.ThemeVariant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

internal class ThemeController(
    private val scope: CoroutineScope,
    private val context: Context,
    private val settings: SettingsRepository,
    private val themes: ThemeRepository,
    private val messages: (String) -> Unit
) {
    val savedThemes: StateFlow<List<SavedTheme>> = themes.themes

    fun setTheme(mode: ThemeMode) {
        settings.update { it.copy(theme = mode) }
    }

    fun setCustomTheme(colors: CustomThemeColors) {
        settings.update { it.copy(customTheme = colors) }
    }

    fun setThemeVariant(variant: ThemeVariant) {
        settings.update { it.copy(themeVariant = variant) }
    }

    fun setDynamicColor(enabled: Boolean) {
        settings.update { it.copy(dynamicColor = enabled) }
    }

    fun saveCustomTheme(name: String, colors: CustomThemeColors) {
        val theme = themes.save(name, colors)
        settings.update {
            it.copy(theme = ThemeMode.Custom, customTheme = theme.colors)
        }
        messages(context.getString(R.string.settings_theme_saved, theme.name))
    }

    fun applySavedTheme(theme: SavedTheme) {
        settings.update {
            it.copy(theme = ThemeMode.Custom, customTheme = theme.colors)
        }
    }

    fun deleteSavedTheme(theme: SavedTheme) {
        themes.delete(theme)
        messages(context.getString(R.string.settings_theme_deleted))
    }

    fun exportThemes(uri: Uri) {
        scope.launch(Dispatchers.IO) {
            val exported = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { output ->
                    output.write(themes.exportJson().toByteArray(Charsets.UTF_8))
                } != null
            }.getOrDefault(false)
            messages(
                context.getString(
                    if (exported) R.string.settings_themes_exported
                    else R.string.settings_themes_export_failed
                )
            )
        }
    }

    fun importThemes(uri: Uri) {
        scope.launch(Dispatchers.IO) {
            val raw = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use {
                    it.readText()
                }
            }.getOrNull()
            val imported = raw?.let { themes.importJson(it) } ?: 0
            messages(
                context.getString(
                    if (imported > 0) R.string.settings_themes_imported
                    else R.string.settings_themes_import_failed
                )
            )
        }
    }
}
