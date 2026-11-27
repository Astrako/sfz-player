package com.astrako.sfzplayer

import android.Manifest
import android.content.ComponentCallbacks2
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.astrako.sfzplayer.player.PlayerViewModel
import com.astrako.sfzplayer.ui.SfzApp
import com.astrako.sfzplayer.ui.theme.SfzTheme

class MainActivity : ComponentActivity() {
    private val viewModel: PlayerViewModel by viewModels()
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val densityScale = when (settings.uiDensity) {
                com.astrako.sfzplayer.settings.UiDensity.Compact -> 0.92f
                com.astrako.sfzplayer.settings.UiDensity.Comfortable -> 1.0f
                com.astrako.sfzplayer.settings.UiDensity.Spacious -> 1.08f
            }
            val fontFamily = when (settings.uiFontFamily) {
                com.astrako.sfzplayer.settings.UiFontFamily.Sans -> FontFamily.SansSerif
                com.astrako.sfzplayer.settings.UiFontFamily.Serif -> FontFamily.Serif
                com.astrako.sfzplayer.settings.UiFontFamily.Mono -> FontFamily.Monospace
            }
            SfzTheme(
                themeMode = settings.theme,
                customColors = settings.customTheme,
                themeVariant = settings.themeVariant,
                dynamicColor = settings.dynamicColor,
                fontScale = settings.uiFontScale,
                densityScale = densityScale,
                fontFamily = fontFamily
            ) {
                val context = LocalContext.current
                DisposableEffect(settings.keepScreenOn) {
                    val window = (context as ComponentActivity).window
                    if (settings.keepScreenOn) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                    onDispose {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }
                SfzApp(viewModel = viewModel)
            }
        }
        if (savedInstanceState == null) {
            handleIntent(intent)
        }
        requestNotificationPermissionOnce()
    }

    private fun requestNotificationPermissionOnce() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val prefs = getSharedPreferences("sfz_player_ui", MODE_PRIVATE)
        if (prefs.getBoolean("notification_prompted", false)) return
        prefs.edit().putBoolean("notification_prompted", true).apply()
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        viewModel.importUri(uri)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshAudioCapabilities()
        viewModel.refreshMidi()
    }

    override fun onPause() {
        super.onPause()
        viewModel.onAppPaused()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            viewModel.trimMemory()
        }
    }
}
