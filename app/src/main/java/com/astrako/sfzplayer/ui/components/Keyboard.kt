package com.astrako.sfzplayer.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.astrako.sfzplayer.R
import com.astrako.sfzplayer.settings.KeyboardSkin
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private data class KeyboardColors(
    val whiteTop: Color,
    val whiteBottom: Color,
    val whiteEdge: Color,
    val blackTop: Color,
    val blackBottom: Color,
    val bed: Color,
    val label: Color
)

private fun keyboardColors(skin: KeyboardSkin): KeyboardColors = when (skin) {
    KeyboardSkin.Classic -> KeyboardColors(
        Color(0xFFF4F5F6), Color(0xFFD9DEE4), Color(0xFFB8C0C9),
        Color(0xFF171C24), Color(0xFF090C11), Color(0xFF06080C), Color(0xFF7D8794)
    )
    KeyboardSkin.Ivory -> KeyboardColors(
        Color(0xFFFFFDF4), Color(0xFFE8DFC8), Color(0xFFC8B99A),
        Color(0xFF2B2520), Color(0xFF120F0C), Color(0xFF1B1510), Color(0xFF8B7B62)
    )
    KeyboardSkin.Wood -> KeyboardColors(
        Color(0xFFE7C99B), Color(0xFFB98A56), Color(0xFF8B5E34),
        Color(0xFF2C1C10), Color(0xFF110A05), Color(0xFF1A0F08), Color(0xFF5C3A1E)
    )
    KeyboardSkin.Neon -> KeyboardColors(
        Color(0xFF1C2436), Color(0xFF0E1422), Color(0xFF5CE1FF),
        Color(0xFF05070C), Color(0xFF000000), Color(0xFF05070C), Color(0xFF5CE1FF)
    )
    KeyboardSkin.Minimal -> KeyboardColors(
        Color(0xFFF2F3F4), Color(0xFFE2E4E6), Color(0xFFC8CCD0),
        Color(0xFF2B2F33), Color(0xFF1B1E21), Color(0xFF111315), Color(0xFF8A9096)
    )
}

private data class PianoKey(
    val note: Int,
    val rect: Rect,
    val black: Boolean
)

@Composable
fun KeyboardDock(
    visible: Boolean,
    sustained: Boolean,
    octave: Int,
    touchVelocity: Boolean,
    externalActiveNotes: Set<Int> = emptySet(),
    onNoteOn: (Int, Int) -> Unit,
    onNoteOff: (Int) -> Unit,
    onSustainChange: (Boolean) -> Unit,
    onOctaveChange: (Int) -> Unit,
    onToggleVisible: () -> Unit,
    onHeightChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    keyboardHeightDp: Int = 0,
    compact: Boolean = false,
    wide: Boolean = false,
    skin: KeyboardSkin = KeyboardSkin.Classic,
    full88: Boolean = false,
    noteLabels: Boolean = true,
    zoom: Float = 1f,
    onZoomChange: (Float) -> Unit = {},
    latch: Boolean = false,
    onLatchChange: (Boolean) -> Unit = {},
    arpEnabled: Boolean = false,
    arpSummary: String? = null,
    onOpenArp: () -> Unit = {},
    chordLabel: String? = null,
    keyLabel: String? = null,
    progressionLabel: String? = null
) {
    val accent = MaterialTheme.colorScheme.primary
    val density = LocalDensity.current
    val fullKeyboardScroll = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    val currentZoom by rememberUpdatedState(zoom)
    val currentOnZoomChange by rememberUpdatedState(onZoomChange)
    val keyHeight = if (keyboardHeightDp <= 0) {
        if (compact) 118 else 158
    } else {
        keyboardHeightDp.coerceIn(72, 320)
    }
    val currentKeyHeight by rememberUpdatedState(keyHeight)
    val currentOnHeightChange by rememberUpdatedState(onHeightChange)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (compact) 38.dp else 42.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onToggleVisible, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = if (visible) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                    contentDescription = stringResource(
                        if (visible) R.string.keyboard_collapse else R.string.keyboard_expand
                    ),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(2.dp))
            if (full88) {
                Text(
                    text = stringResource(R.string.keyboard_full_88_short),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(4.dp))
                IconButton(
                    onClick = {
                        coroutineScope.launch {
                            fullKeyboardScroll.animateScrollTo(
                                (fullKeyboardScroll.value - 600).coerceAtLeast(0)
                            )
                        }
                    },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = stringResource(R.string.keyboard_scroll_left),
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = {
                        coroutineScope.launch {
                            fullKeyboardScroll.animateScrollTo(
                                (fullKeyboardScroll.value + 600)
                                    .coerceAtMost(fullKeyboardScroll.maxValue)
                            )
                        }
                    },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.keyboard_scroll_right),
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.keyboard_octave, octave),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(4.dp))
                IconButton(
                    onClick = { onOctaveChange(-1) },
                    modifier = Modifier.size(30.dp),
                    enabled = octave > 0
                ) {
                    Icon(
                        Icons.Rounded.Remove,
                        contentDescription = stringResource(R.string.keyboard_octave_down),
                        modifier = Modifier.size(17.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { onOctaveChange(1) },
                    modifier = Modifier.size(30.dp),
                    enabled = octave < 7
                ) {
                    Icon(
                        Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.keyboard_octave_up),
                        modifier = Modifier.size(17.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (zoom > 1.001f) {
                    IconButton(
                        onClick = {
                            coroutineScope.launch {
                                fullKeyboardScroll.animateScrollTo(
                                    (fullKeyboardScroll.value - 600).coerceAtLeast(0)
                                )
                            }
                        },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.keyboard_scroll_left),
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = {
                            coroutineScope.launch {
                                fullKeyboardScroll.animateScrollTo(
                                    (fullKeyboardScroll.value + 600)
                                        .coerceAtMost(fullKeyboardScroll.maxValue)
                                )
                            }
                        },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.keyboard_scroll_right),
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            val arpAccent = MaterialTheme.colorScheme.tertiary
            Surface(
                modifier = Modifier
                    .testTag("arp_button")
                    .clickable(onClick = onOpenArp),
                shape = RoundedCornerShape(9.dp),
                color = if (arpEnabled) arpAccent.copy(alpha = 0.16f) else Color.Transparent,
                contentColor = if (arpEnabled) arpAccent
                else MaterialTheme.colorScheme.onSurfaceVariant,
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (arpEnabled) arpAccent.copy(alpha = 0.4f)
                    else MaterialTheme.colorScheme.outlineVariant
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = stringResource(R.string.settings_arp),
                        tint = if (arpEnabled) arpAccent
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.keyboard_arp),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (arpEnabled) arpAccent
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (arpEnabled && arpSummary != null && wide) {
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = arpSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = arpAccent,
                            maxLines = 1
                        )
                    }
                }
            }
            Spacer(Modifier.width(4.dp))
            Surface(
                modifier = Modifier
                    .clickable { onLatchChange(!latch) },
                shape = RoundedCornerShape(9.dp),
                color = if (latch) accent.copy(alpha = 0.16f) else Color.Transparent,
                contentColor = if (latch) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (latch) accent.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant
                )
            ) {
                Text(
                    text = stringResource(R.string.keyboard_latch),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (latch) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
            Spacer(Modifier.width(4.dp))
            Surface(
                modifier = Modifier
                    .clickable { onSustainChange(!sustained) },
                shape = RoundedCornerShape(9.dp),
                color = if (sustained) accent.copy(alpha = 0.16f) else Color.Transparent,
                contentColor = if (sustained) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (sustained) accent.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant
                )
            ) {
                Text(
                    text = stringResource(R.string.keyboard_sustain),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (sustained) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
        if (visible) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val delta = -dragAmount.y / density.density
                            currentOnHeightChange(
                                (currentKeyHeight + delta).roundToInt().coerceIn(72, 320)
                            )
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(4.dp)
                        .background(
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                            RoundedCornerShape(50)
                        )
                )
            }
            ChordBar(chordLabel, keyLabel, progressionLabel)
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(keyHeight.dp + 4.dp)
            ) {
                val baseWidth = if (full88) 1976.dp else maxWidth
                val pianoWidth = (baseWidth * zoom).coerceAtLeast(180.dp)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .horizontalScroll(fullKeyboardScroll)
                ) {
                    PianoKeys(
                        octave = octave,
                        touchVelocity = touchVelocity,
                        externalActiveNotes = externalActiveNotes,
                        onNoteOn = onNoteOn,
                        onNoteOff = onNoteOff,
                        modifier = Modifier
                            .width(pianoWidth)
                            .height(keyHeight.dp)
                            .padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
                        wide = wide,
                        skin = skin,
                        full88 = full88,
                        noteLabels = noteLabels
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(16.dp)
                        .pointerInput(Unit) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                currentOnZoomChange(
                                    (currentZoom + dragAmount.x / 500f).coerceIn(0.75f, 2f)
                                )
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(54.dp)
                            .background(
                                accent.copy(alpha = 0.55f),
                                RoundedCornerShape(50)
                            )
                    )
                }
            }
        } else {
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun ChordBar(
    chordLabel: String?,
    keyLabel: String?,
    progressionLabel: String?
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.chord_label),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = chordLabel ?: "—",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.testTag("chord_value"),
                color = if (chordLabel != null) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                }
            )
            Spacer(Modifier.weight(1f))
            if (keyLabel != null) {
                Text(
                    text = stringResource(R.string.key_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = keyLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.testTag("key_value")
                )
            }
        }
        if (!progressionLabel.isNullOrBlank()) {
            Text(
                text = progressionLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("progression_value")
            )
        }
    }
}

@Composable
private fun PianoKeys(
    octave: Int,
    touchVelocity: Boolean,
    externalActiveNotes: Set<Int>,
    onNoteOn: (Int, Int) -> Unit,
    onNoteOff: (Int) -> Unit,
    modifier: Modifier = Modifier,
    wide: Boolean = false,
    skin: KeyboardSkin = KeyboardSkin.Classic,
    full88: Boolean = false,
    noteLabels: Boolean = true
) {
    val baseNote = if (full88) 21 else (octave + 1) * 12
    val whiteCount = if (full88) 52 else if (wide) 21 else 14
    val accent = MaterialTheme.colorScheme.primary
    val colors = keyboardColors(skin)
    var keyboardSize by remember { mutableStateOf(IntSize.Zero) }
    val keys = remember(keyboardSize, baseNote, whiteCount) {
        if (keyboardSize.width <= 0 || keyboardSize.height <= 0) {
            emptyList()
        } else {
            layoutKeys(
                keyboardSize.width.toFloat(),
                keyboardSize.height.toFloat(),
                baseNote,
                whiteCount
            )
        }
    }
    val activeNotes = remember { mutableStateMapOf<Int, Int>() }
    val haptics = LocalHapticFeedback.current
    val currentTouchVelocity by rememberUpdatedState(touchVelocity)
    val currentNoteOn by rememberUpdatedState(onNoteOn)
    val currentNoteOff by rememberUpdatedState(onNoteOff)
    val whiteKeys = remember(keys) { keys.filterNot { it.black } }
    val blackKeys = remember(keys) { keys.filter { it.black } }
    val keyboardDescription = stringResource(R.string.keyboard_accessibility)
    val playNoteLabel = stringResource(R.string.keyboard_play_note)

    fun press(key: PianoKey, position: Offset) {
        val existing = activeNotes[key.note] ?: 0
        if (existing == 0) {
            val normalized = ((position.y - key.rect.top) / key.rect.height).coerceIn(0f, 1f)
            val velocity = if (currentTouchVelocity) {
                (34f + normalized * 93f).roundToInt().coerceIn(1, 127)
            } else {
                100
            }
            currentNoteOn(key.note, velocity)
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        activeNotes[key.note] = existing + 1
    }

    fun release(key: PianoKey) {
        val count = activeNotes[key.note] ?: return
        if (count <= 1) {
            activeNotes.remove(key.note)
            currentNoteOff(key.note)
        } else {
            activeNotes[key.note] = count - 1
        }
    }

    Box(
        modifier = modifier
            .onSizeChanged { keyboardSize = it }
            .testTag("piano_keys")
            .semantics {
                contentDescription = keyboardDescription
                customActions = keys.map { key ->
                    CustomAccessibilityAction("$playNoteLabel ${noteLabel(key.note)}") {
                        currentNoteOn(key.note, 100)
                        currentNoteOff(key.note)
                        true
                    }
                }
            }
            .pointerInput(keys) {
                awaitEachGesture {
                    val held = mutableMapOf<PointerId, PianoKey>()

                    fun keyAt(position: Offset): PianoKey? {
                        return keys.firstOrNull { it.black && it.rect.contains(position) }
                            ?: keys.firstOrNull { !it.black && it.rect.contains(position) }
                    }

                    fun down(change: androidx.compose.ui.input.pointer.PointerInputChange) {
                        val key = keyAt(change.position)
                        if (key != null) {
                            held[change.id] = key
                            press(key, change.position)
                        }
                        change.consume()
                    }

                    val first = awaitFirstDown(requireUnconsumed = false)
                    down(first)
                    while (true) {
                        val event = awaitPointerEvent()
                        for (change in event.changes) {
                            if (change.pressed) {
                                val old = held[change.id]
                                val key = keyAt(change.position)
                                if (key == null) {
                                    if (old != null) {
                                        release(old)
                                        held.remove(change.id)
                                    }
                                } else if (old == null || old.note != key.note) {
                                    if (old != null) release(old)
                                    held[change.id] = key
                                    press(key, change.position)
                                }
                            } else {
                                held.remove(change.id)?.let { release(it) }
                            }
                            change.consume()
                        }
                        if (event.changes.none { it.pressed }) break
                    }
                    held.values.forEach { release(it) }
                }
            }
    ) {
        PianoKeyBackground(
            whiteKeys = whiteKeys,
            blackKeys = blackKeys,
            colors = colors,
            noteLabels = noteLabels,
            whiteCount = whiteCount,
            modifier = Modifier.matchParentSize()
        )
        PianoKeyOverlay(
            whiteKeys = whiteKeys,
            blackKeys = blackKeys,
            activeNotes = activeNotes,
            externalActiveNotes = externalActiveNotes,
            accent = accent,
            colors = colors,
            noteLabels = noteLabels,
            whiteCount = whiteCount,
            modifier = Modifier.matchParentSize()
        )
    }
}

@Composable
private fun PianoKeyBackground(
    whiteKeys: List<PianoKey>,
    blackKeys: List<PianoKey>,
    colors: KeyboardColors,
    noteLabels: Boolean,
    whiteCount: Int,
    modifier: Modifier = Modifier
) {
    val labelPaint = remember(colors) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            color = colors.label.toArgb()
        }
    }
    Canvas(
        modifier = modifier.drawWithCache {
            val whiteBrush = Brush.verticalGradient(
                listOf(colors.whiteTop, colors.whiteBottom)
            )
            val blackBrush = Brush.verticalGradient(
                listOf(colors.blackTop, colors.blackBottom)
            )
            val corner = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            val bedCorner = CornerRadius(12.dp.toPx(), 12.dp.toPx())
            val whiteWidth = size.width / whiteCount
            labelPaint.textSize =
                if (whiteWidth > 34.dp.toPx()) 10.sp.toPx() else 7.sp.toPx()
            onDrawBehind {
                drawRoundRect(color = colors.bed, cornerRadius = bedCorner)
                // White keys first, then black keys on top.
                for (key in whiteKeys) {
                    val rect = Rect(
                        key.rect.left + 1.dp.toPx(),
                        key.rect.top + 3.dp.toPx(),
                        key.rect.right - 1.dp.toPx(),
                        key.rect.bottom - 1.dp.toPx()
                    )
                    drawRoundRect(
                        brush = whiteBrush,
                        topLeft = rect.topLeft,
                        size = rect.size,
                        cornerRadius = corner
                    )
                    drawLine(
                        color = colors.whiteEdge,
                        start = Offset(rect.left, rect.bottom),
                        end = Offset(rect.right, rect.bottom),
                        strokeWidth = 1.dp.toPx()
                    )
                }
                for (key in blackKeys) {
                    val rect = Rect(
                        key.rect.left,
                        key.rect.top + 2.dp.toPx(),
                        key.rect.right,
                        key.rect.bottom
                    )
                    drawRoundRect(
                        color = Color.Black.copy(alpha = 0.55f),
                        topLeft = Offset(rect.left, rect.top + 3.dp.toPx()),
                        size = Size(rect.width, rect.height),
                        cornerRadius = corner
                    )
                    drawRoundRect(
                        brush = blackBrush,
                        topLeft = rect.topLeft,
                        size = rect.size,
                        cornerRadius = corner
                    )
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.12f),
                        topLeft = Offset(rect.left + 3.dp.toPx(), rect.top + 4.dp.toPx()),
                        size = Size(rect.width - 6.dp.toPx(), 2.dp.toPx()),
                        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
                    )
                }
                if (noteLabels) {
                    for (key in whiteKeys) {
                        drawIntoCanvas { canvas ->
                            canvas.nativeCanvas.drawText(
                                noteLabel(key.note),
                                key.rect.center.x,
                                size.height - 7.dp.toPx(),
                                labelPaint
                            )
                        }
                    }
                }
            }
        }
    ) { }
}

@Composable
private fun PianoKeyOverlay(
    whiteKeys: List<PianoKey>,
    blackKeys: List<PianoKey>,
    activeNotes: Map<Int, Int>,
    externalActiveNotes: Set<Int>,
    accent: Color,
    colors: KeyboardColors,
    noteLabels: Boolean,
    whiteCount: Int,
    modifier: Modifier = Modifier
) {
    val labelPaint = remember(colors) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            color = colors.label.toArgb()
        }
    }
    Canvas(modifier) {
        if (activeNotes.isEmpty() && externalActiveNotes.isEmpty()) return@Canvas
        val corner = CornerRadius(4.dp.toPx(), 4.dp.toPx())
        val activeWhiteBrush = Brush.verticalGradient(
            listOf(accent, accent.copy(alpha = 0.72f))
        )
        val activeBlackBrush = Brush.verticalGradient(
            listOf(accent, accent.copy(alpha = 0.6f))
        )
        val whiteWidth = size.width / whiteCount
        labelPaint.textSize = if (whiteWidth > 34.dp.toPx()) 10.sp.toPx() else 7.sp.toPx()

        // Only active keys are painted here. The static background stays
        // cached while notes change.
        for (key in whiteKeys) {
            if (!activeNotes.containsKey(key.note) &&
                !externalActiveNotes.contains(key.note)
            ) {
                continue
            }
            val rect = Rect(
                key.rect.left + 1.dp.toPx(),
                key.rect.top + 3.dp.toPx(),
                key.rect.right - 1.dp.toPx(),
                key.rect.bottom - 1.dp.toPx()
            )
            drawRoundRect(
                brush = activeWhiteBrush,
                topLeft = rect.topLeft,
                size = rect.size,
                cornerRadius = corner
            )
            drawLine(
                color = accent.copy(alpha = 0.9f),
                start = Offset(rect.left, rect.bottom),
                end = Offset(rect.right, rect.bottom),
                strokeWidth = 1.dp.toPx()
            )
            if (noteLabels) {
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawText(
                        noteLabel(key.note),
                        key.rect.center.x,
                        size.height - 7.dp.toPx(),
                        labelPaint
                    )
                }
            }
        }
        for (key in blackKeys) {
            if (!activeNotes.containsKey(key.note) &&
                !externalActiveNotes.contains(key.note)
            ) {
                continue
            }
            val rect = Rect(
                key.rect.left,
                key.rect.top + 2.dp.toPx(),
                key.rect.right,
                key.rect.bottom
            )
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.55f),
                topLeft = Offset(rect.left, rect.top + 3.dp.toPx()),
                size = Size(rect.width, rect.height),
                cornerRadius = corner
            )
            drawRoundRect(
                brush = activeBlackBrush,
                topLeft = rect.topLeft,
                size = rect.size,
                cornerRadius = corner
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.35f),
                topLeft = Offset(rect.left + 3.dp.toPx(), rect.top + 4.dp.toPx()),
                size = Size(rect.width - 6.dp.toPx(), 2.dp.toPx()),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
            )
        }
    }
}

private fun noteLabel(note: Int): String {
    val names = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    return "${names[note.mod(12)]}${note / 12 - 1}"
}

private fun layoutKeys(width: Float, height: Float, baseNote: Int, whiteCount: Int): List<PianoKey> {
    val keys = mutableListOf<PianoKey>()
    val whiteWidth = width / whiteCount
    val blackWidth = whiteWidth * 0.62f
    val blackHeight = height * 0.62f
    val whitePcs = setOf(0, 2, 4, 5, 7, 9, 11)
    var whites = 0
    var note = baseNote
    while (whites < whiteCount && note <= 127) {
        val pc = note % 12
        if (pc in whitePcs) {
            keys += PianoKey(
                note = note,
                rect = Rect(
                    whites * whiteWidth,
                    0f,
                    (whites + 1) * whiteWidth,
                    height
                ),
                black = false
            )
            whites++
        } else {
            val centerX = whites * whiteWidth
            keys += PianoKey(
                note = note,
                rect = Rect(
                    centerX - blackWidth / 2f,
                    -1.dp.value,
                    centerX + blackWidth / 2f,
                    blackHeight
                ),
                black = true
            )
        }
        note++
    }
    return keys
}
