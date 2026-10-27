package com.astrako.sfzplayer

import android.app.Application
import android.content.Context
import com.astrako.sfzplayer.library.InstrumentRepository
import com.astrako.sfzplayer.preset.PresetRepository
import com.astrako.sfzplayer.settings.SettingsRepository

class AppContainer(context: Context) {
    val settings = SettingsRepository(context)
    val instruments = InstrumentRepository(context)
    val presets = PresetRepository(context)
}

class SfzApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
