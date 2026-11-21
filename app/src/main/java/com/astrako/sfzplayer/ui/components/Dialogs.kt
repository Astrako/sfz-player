package com.astrako.sfzplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.astrako.sfzplayer.R
import com.astrako.sfzplayer.model.CurrentInstrument
import com.astrako.sfzplayer.model.Sf2Preset
import com.astrako.sfzplayer.player.ImportUiState
import com.astrako.sfzplayer.ui.formatBytes
import com.astrako.sfzplayer.ui.formatDate

@Composable
fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    dismissLabel: String = stringResource(R.string.action_cancel)
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            TextButton(onClick = {
                onConfirm()
                onDismiss()
            }) {
                Text(
                    text = confirmLabel,
                    color = if (destructive) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(dismissLabel) }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        iconContentColor = MaterialTheme.colorScheme.onSurface
    )
}

@Composable
fun NameDialog(
    title: String,
    label: String,
    placeholder: String,
    initialValue: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var value by rememberSaveable { mutableStateOf(initialValue) }
    val focusRequester = androidx.compose.runtime.remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it.take(64) },
                    label = { Text(label) },
                    placeholder = { Text(placeholder) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (value.isNotBlank()) {
                            onConfirm(value)
                            onDismiss()
                        }
                    })
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (value.isNotBlank()) {
                        onConfirm(value)
                        onDismiss()
                    }
                },
                enabled = value.isNotBlank()
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        iconContentColor = MaterialTheme.colorScheme.onSurface
    )
}

@Composable
fun ImportProgressDialog(
    state: ImportUiState,
    onCancel: () -> Unit
) {
    if (!state.active) return
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.library_import_progress)) },
        text = {
            Column {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .width(20.dp)
                            .height(20.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = state.currentName
                                ?: stringResource(R.string.loading),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = if (state.files > 0) {
                                stringResource(R.string.library_import_files, state.files)
                            } else {
                                formatBytes(state.bytes)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
                if (state.total > 0) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(
                            R.string.library_import_entries,
                            state.done,
                            state.total
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onCancel) {
                Text(stringResource(R.string.library_import_cancel))
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        iconContentColor = MaterialTheme.colorScheme.onSurface
    )
}

@Composable
fun Sf2PresetDialog(
    presets: List<Sf2Preset>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = androidx.compose.runtime.remember(presets, query) {
        presets.withIndex().filter { (_, preset) ->
            query.isBlank() || preset.name.contains(query, ignoreCase = true) ||
                preset.program.toString() == query.trim()
        }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(selectedIndex, query, presets) {
        if (query.isBlank() && presets.isNotEmpty()) {
            val target = selectedIndex.coerceIn(0, presets.lastIndex)
            listState.scrollToItem(target)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sf2_presets_title)) },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.sf2_presets_body, presets.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.take(48) },
                    label = { Text(stringResource(R.string.sf2_preset_search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(state = listState, modifier = Modifier.heightIn(max = 360.dp)) {
                    itemsIndexed(filtered, key = { _, entry -> entry.index }) { _, entry ->
                        val preset = entry.value
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (entry.index == selectedIndex) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                                    } else {
                                        androidx.compose.ui.graphics.Color.Transparent
                                    }
                                )
                                .clickable {
                                    onSelect(entry.index)
                                    onDismiss()
                                }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = preset.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = stringResource(
                                        R.string.sf2_preset_meta,
                                        preset.bank,
                                        preset.program
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (entry.index == selectedIndex) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        iconContentColor = MaterialTheme.colorScheme.onSurface
    )
}

@Composable
fun LoadReportDialog(
    warnings: List<String>,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.perform_warning_dialog_title)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (warnings.isEmpty()) {
                    Text(
                        text = stringResource(R.string.settings_load_report_empty),
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    warnings.forEachIndexed { index, warning ->
                        Row {
                            Text(
                                text = "${index + 1}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(24.dp)
                            )
                            Text(
                                text = warning,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        iconContentColor = MaterialTheme.colorScheme.onSurface
    )
}

@Composable
fun InstrumentInfoDialog(
    current: CurrentInstrument,
    onDismiss: () -> Unit
) {
    val opcodeText = buildString {
        append(current.usedOpcodes.take(48).joinToString(", "))
        if (current.usedOpcodes.size > 48) {
            append(' ')
            append(stringResource(R.string.instrument_info_more, current.usedOpcodes.size - 48))
        }
    }
    val unsupportedText = buildString {
        append(current.unsupportedOpcodes.take(48).joinToString(", "))
        if (current.unsupportedOpcodes.size > 48) {
            append(' ')
            append(
                stringResource(
                    R.string.instrument_info_more,
                    current.unsupportedOpcodes.size - 48
                )
            )
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.instrument_info_title)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                InfoRow(
                    label = stringResource(R.string.instrument_info_file),
                    value = current.sfzFile
                )
                if (current.filePath.isNotBlank() && current.filePath != current.sfzFile) {
                    InfoRow(
                        label = stringResource(R.string.instrument_info_path),
                        value = current.filePath
                    )
                }
                InfoRow(
                    label = stringResource(R.string.instrument_info_format),
                    value = buildString {
                        append(current.format.ifBlank { "—" })
                        if (current.fileSize > 0L) {
                            append(" · ")
                            append(formatBytes(current.fileSize))
                        }
                    }
                )
                if (current.presetName.isNotBlank()) {
                    InfoRow(
                        label = stringResource(R.string.instrument_info_preset),
                        value = current.presetName
                    )
                }
                InfoRow(
                    label = stringResource(R.string.label_regions),
                    value = current.regions.toString()
                )
                InfoRow(
                    label = stringResource(R.string.label_samples),
                    value = current.samples.toString()
                )
                if (current.mappedBytes > 0L || current.ownedBytes > 0L) {
                    InfoRow(
                        label = stringResource(R.string.instrument_info_memory),
                        value = stringResource(
                            R.string.instrument_info_memory_value,
                            formatBytes(current.mappedBytes),
                            formatBytes(current.ownedBytes)
                        )
                    )
                }
                InfoRow(
                    label = stringResource(R.string.instrument_info_layers),
                    value = stringResource(
                        R.string.instrument_info_layers_value,
                        current.maxAttackRegionsPerNote,
                        current.maxReleaseRegionsPerNote
                    )
                )
                if (unsupportedText.isNotBlank()) {
                    InfoRow(
                        label = stringResource(R.string.instrument_info_unsupported),
                        value = unsupportedText,
                        accent = MaterialTheme.colorScheme.secondary
                    )
                }
                if (current.warnings.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.instrument_info_warnings) +
                            " (${current.warnings.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    current.warnings.take(40).forEachIndexed { index, warning ->
                        Text(
                            text = "${index + 1}. $warning",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                }
                if (opcodeText.isNotBlank()) {
                    InfoRow(
                        label = stringResource(R.string.instrument_info_opcodes),
                        value = opcodeText
                    )
                }
                if (current.loadMs > 0L) {
                    InfoRow(
                        label = stringResource(R.string.instrument_info_load_time),
                        value = stringResource(
                            R.string.instrument_info_load_time_value,
                            current.loadMs
                        )
                    )
                }
                if (current.loadedAt > 0L) {
                    InfoRow(
                        label = stringResource(R.string.instrument_info_loaded_at),
                        value = formatDate(current.loadedAt)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        iconContentColor = MaterialTheme.colorScheme.onSurface
    )
}

@Composable
private fun InfoRow(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(118.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = accent,
            modifier = Modifier.weight(1f)
        )
    }
}
