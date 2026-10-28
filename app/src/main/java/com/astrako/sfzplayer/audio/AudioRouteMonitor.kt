package com.astrako.sfzplayer.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioProfile
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AudioRouteKind {
    Speaker,
    Earpiece,
    WiredHeadphones,
    WiredHeadset,
    Usb,
    Bluetooth,
    Hdmi,
    Dock,
    Line,
    Other
}

data class AudioOutputRoute(
    val id: Int,
    val kind: AudioRouteKind,
    val productName: String?,
    val sampleRates: List<Int>,
    val encodings: Set<Int>
) {
    val maxSampleRate: Int
        get() = sampleRates.maxOrNull() ?: 0

    val isUsb: Boolean
        get() = kind == AudioRouteKind.Usb

    val bitDepthLabel: String
        get() {
            val labels = buildList {
                if (encodings.contains(AudioFormat.ENCODING_PCM_FLOAT)) add("32-bit float")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    encodings.contains(AudioFormat.ENCODING_PCM_24BIT_PACKED)
                ) {
                    add("24-bit")
                }
                if (encodings.contains(AudioFormat.ENCODING_PCM_16BIT)) add("16-bit")
            }.distinct()
            return labels.joinToString("/")
        }
}

data class AudioCapabilities(
    val routes: List<AudioOutputRoute> = emptyList(),
    val activeRoute: AudioOutputRoute? = null,
    val supportedSampleRates: List<Int> = listOf(44100, 48000),
    val maxSampleRate: Int = 48000,
    val defaultSampleRate: Int = 0,
    val hasUsb: Boolean = false
)

internal fun chooseActiveRoute(
    routes: List<AudioOutputRoute>,
    propertyRate: Int
): AudioOutputRoute? {
    if (routes.isEmpty()) return null
    // Android normally routes media to USB first, then wired, then Bluetooth,
    // then the built-in speaker. Prefer the route whose advertised rates
    // contain the system output rate when there are several candidates.
    fun best(candidates: List<AudioOutputRoute>): AudioOutputRoute? {
        return candidates.firstOrNull { propertyRate > 0 && propertyRate in it.sampleRates }
            ?: candidates.maxByOrNull { it.maxSampleRate }
    }
    best(routes.filter { it.isUsb })?.let { return it }
    best(
        routes.filter {
            it.kind == AudioRouteKind.WiredHeadphones ||
                it.kind == AudioRouteKind.WiredHeadset ||
                it.kind == AudioRouteKind.Line
        }
    )?.let { return it }
    best(routes.filter { it.kind == AudioRouteKind.Bluetooth })?.let { return it }
    best(routes.filter { it.kind == AudioRouteKind.Hdmi })?.let { return it }
    // Media playback should use the main speaker, never the tiny earpiece.
    // Android exposes both as built-in outputs and their capabilities can be
    // identical, so choosing by sample rate alone is not enough.
    best(routes.filter { it.kind == AudioRouteKind.Speaker })?.let { return it }
    best(routes.filter { it.kind == AudioRouteKind.Earpiece })?.let { return it }
    return best(routes)
}

/**
 * Reads the Android audio output routes (built-in jack, USB audio interface,
 * Bluetooth, etc.) and exposes the sample rates and PCM encodings that the
 * current route actually reports. The engine is intentionally not allowed to
 * request a rate above this limit.
 */
class AudioRouteMonitor(context: Context) {
    private val audioManager: AudioManager? =
        runCatching { context.getSystemService(AudioManager::class.java) }.getOrNull()
    private val handler = Handler(Looper.getMainLooper())

    private val _capabilities = MutableStateFlow(readCapabilities())
    val capabilities: StateFlow<AudioCapabilities> = _capabilities.asStateFlow()

    private val delayedRefresh = Runnable { refresh() }

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            refresh()
            // Android can announce the device before the audio policy has
            // switched the media route and filled in all its capabilities.
            handler.removeCallbacks(delayedRefresh)
            handler.postDelayed(delayedRefresh, 700)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            refresh()
            handler.removeCallbacks(delayedRefresh)
            handler.postDelayed(delayedRefresh, 700)
        }
    }

    private var registered = false

    init {
        try {
            audioManager?.registerAudioDeviceCallback(callback, handler)
            registered = audioManager != null
        } catch (t: Throwable) {
            Log.w(TAG, "Could not register audio device callback", t)
        }
        refresh()
    }

    fun refresh() {
        _capabilities.value = readCapabilities()
    }

    fun close() {
        handler.removeCallbacks(delayedRefresh)
        if (registered) {
            runCatching { audioManager?.unregisterAudioDeviceCallback(callback) }
            registered = false
        }
    }

    private fun readCapabilities(): AudioCapabilities {
        val propertyRate = parsePositiveInt(
            runCatching {
                audioManager?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)
            }.getOrNull()
        )
        val routes = runCatching {
            audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                ?.mapNotNull(::toRoute)
                ?.sortedBy { it.id }
                .orEmpty()
        }.getOrElse {
            Log.w(TAG, "Could not read audio output devices", it)
            emptyList()
        }
        val active = pickActiveRoute(routes, propertyRate)
        val reportedMax = active?.sampleRates?.maxOrNull() ?: 0
        // The system property is the rate Android is currently using for the
        // primary output. For the built-in jack/speaker we trust it over any
        // resampler range reported by AudioFlinger (e.g. an A25 reports 48 kHz
        // even if its mixer can upsample). USB interfaces are different: their
        // own advertised rates are the hardware capability, so allow those.
        val maxRate = if (active?.isUsb == true) {
            maxOf(propertyRate, reportedMax, 44100)
        } else {
            maxOf(propertyRate.takeIf { it > 0 } ?: reportedMax, 44100)
        }
        val commonRates = listOf(
            44100, 48000, 88200, 96000, 176400, 192000, 352800, 384000
        )
        val supported = commonRates.filter { it <= maxRate }.ifEmpty {
            listOf(if (maxRate > 0) maxRate else 48000)
        }
        val capabilities = AudioCapabilities(
            routes = routes,
            activeRoute = active,
            supportedSampleRates = supported,
            maxSampleRate = maxRate,
            defaultSampleRate = propertyRate,
            hasUsb = routes.any { it.isUsb }
        )
        Log.i(
            TAG,
            "Audio route: ${active?.productName ?: active?.kind ?: "none"} " +
                "max=${capabilities.maxSampleRate} rates=${capabilities.supportedSampleRates} " +
                "usb=${capabilities.hasUsb}"
        )
        return capabilities
    }

    private fun pickActiveRoute(
        routes: List<AudioOutputRoute>,
        propertyRate: Int
    ): AudioOutputRoute? = chooseActiveRoute(routes, propertyRate)

    private fun toRoute(device: AudioDeviceInfo): AudioOutputRoute? {
        if (!device.isSink) return null
        val kind = when (device.type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> AudioRouteKind.Speaker
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> AudioRouteKind.Earpiece
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> AudioRouteKind.WiredHeadphones
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> AudioRouteKind.WiredHeadset
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_ACCESSORY -> AudioRouteKind.Usb
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> AudioRouteKind.Bluetooth
            AudioDeviceInfo.TYPE_HDMI -> AudioRouteKind.Hdmi
            AudioDeviceInfo.TYPE_DOCK -> AudioRouteKind.Dock
            AudioDeviceInfo.TYPE_LINE_ANALOG,
            AudioDeviceInfo.TYPE_LINE_DIGITAL -> AudioRouteKind.Line
            else -> AudioRouteKind.Other
        }
        val rates = linkedSetOf<Int>()
        val encodings = linkedSetOf<Int>()
        runCatching {
            device.sampleRates.forEach { if (it in 8000..384000) rates.add(it) }
        }
        runCatching {
            device.encodings.forEach { encodings.add(it) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                device.audioProfiles.forEach { profile: AudioProfile ->
                    profile.sampleRates.forEach { if (it in 8000..384000) rates.add(it) }
                    if (profile.format != AudioFormat.ENCODING_INVALID) {
                        encodings.add(profile.format)
                    }
                }
            }
        }
        if (rates.isEmpty()) {
            parsePositiveInt(
                runCatching {
                    audioManager?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)
                }.getOrNull()
            ).takeIf { it > 0 }?.let(rates::add)
        }
        if (rates.isEmpty()) rates.add(48000)
        val productName = device.productName?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        return AudioOutputRoute(
            id = device.id,
            kind = kind,
            productName = productName,
            sampleRates = rates.toList(),
            encodings = encodings
        )
    }

    private fun parsePositiveInt(value: String?): Int {
        return value?.toIntOrNull()?.takeIf { it in 8000..384000 } ?: 0
    }

    companion object {
        private const val TAG = "SfzAudioRoute"
    }
}
