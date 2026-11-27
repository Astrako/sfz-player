package com.astrako.sfzplayer.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.astrako.sfzplayer.ui.components.KeyboardDock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KeyboardDockTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun chordLabelFollowsStateAndUsesEnglishNames() {
        var chord by mutableStateOf<String?>("Cmaj7")
        compose.setContent {
            MaterialTheme {
                KeyboardDock(
                    visible = true,
                    sustained = false,
                    octave = 4,
                    touchVelocity = false,
                    onNoteOn = { _, _ -> },
                    onNoteOff = {},
                    onSustainChange = {},
                    onOctaveChange = {},
                    onToggleVisible = {},
                    onHeightChange = {},
                    chordLabel = chord,
                    keyLabel = "C major",
                    progressionLabel = "I  ·  V  ·  vi  ·  IV",
                    modifier = Modifier
                )
            }
        }
        compose.onNodeWithTag("chord_value").assertTextEquals("Cmaj7")
        compose.onNodeWithTag("key_value").assertTextEquals("C major")
        compose.onNodeWithTag("progression_value")
            .assertTextEquals("I  ·  V  ·  vi  ·  IV")
        compose.runOnUiThread { chord = "C/E" }
        compose.waitForIdle()
        compose.onNodeWithTag("chord_value").assertTextEquals("C/E")
        compose.runOnUiThread { chord = null }
        compose.waitForIdle()
        compose.onNodeWithTag("chord_value").assertTextEquals("—")
    }

    @Test
    fun touchingTheKeyboardSendsANoteOnAndOff() {
        var noteOn = -1
        var velocity = -1
        var noteOff = -1
        compose.setContent {
            MaterialTheme {
                KeyboardDock(
                    visible = true,
                    sustained = false,
                    octave = 4,
                    touchVelocity = false,
                    onNoteOn = { note, value ->
                        noteOn = note
                        velocity = value
                    },
                    onNoteOff = { noteOff = it },
                    onSustainChange = {},
                    onOctaveChange = {},
                    onToggleVisible = {},
                    onHeightChange = {},
                    modifier = Modifier
                )
            }
        }
        compose.onNodeWithTag("piano_keys").performTouchInput {
            click(center)
        }
        compose.waitForIdle()
        assertTrue(noteOn in 0..127)
        assertEquals(100, velocity)
        assertEquals(noteOn, noteOff)
    }

    @Test
    fun arpButtonOpensTheArpeggiatorPanel() {
        var opened = false
        compose.setContent {
            MaterialTheme {
                KeyboardDock(
                    visible = true,
                    sustained = false,
                    octave = 4,
                    touchVelocity = false,
                    onNoteOn = { _, _ -> },
                    onNoteOff = {},
                    onSustainChange = {},
                    onOctaveChange = {},
                    onToggleVisible = {},
                    onHeightChange = {},
                    arpEnabled = true,
                    arpSummary = "1/16 ↑",
                    onOpenArp = { opened = true },
                    modifier = Modifier
                )
            }
        }
        compose.onNodeWithTag("arp_button").performClick()
        assertTrue(opened)
    }
}
