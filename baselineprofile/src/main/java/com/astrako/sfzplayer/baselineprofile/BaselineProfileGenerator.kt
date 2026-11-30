package com.astrako.sfzplayer.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    @Test
    fun generateStartupProfile() {
        baselineProfileRule.collect(
            packageName = "com.astrako.sfzplayer",
            includeInStartupProfile = true
        ) {
            val device = UiDevice.getInstance(
                InstrumentationRegistry.getInstrumentation()
            )
            device.pressHome()
            startActivityAndWait()
            device.waitForIdle()
        }
    }
}
