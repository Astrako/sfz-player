package com.astrako.sfzplayer.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.astrako.sfzplayer.R
import com.astrako.sfzplayer.model.EffectsState
import com.astrako.sfzplayer.model.formatDb
import com.astrako.sfzplayer.player.PlayerViewModel
import com.astrako.sfzplayer.preset.Preset
import com.astrako.sfzplayer.ui.components.CardHeader
import com.astrako.sfzplayer.ui.components.ConfirmDialog
import com.astrako.sfzplayer.ui.components.EffectSummary
import com.astrako.sfzplayer.ui.components.NameDialog
import com.astrako.sfzplayer.ui.components.SfzCard
import com.astrako.sfzplayer.ui.components.StatusChip

@Composable
fun PresetsScreen(
    viewModel: PlayerViewModel,
    modifier: Modifier = Modifier
) {
    val effects by viewModel.effects.collectAsStateWithLifecycle()
    val presets by viewModel.presets.collectAsStateWithLifecycle()
    val activePresetId by viewModel.activePresetId.collectAsStateWithLifecycle()
    val baseEffects by viewModel.baseEffects.collectAsStateWithLifecycle()

    val activePreset = presets.firstOrNull { it.id == activePresetId }
    val modified = activePresetId != null && effects != baseEffects
    val factory = presets.filter { it.factory }
    val user = presets.filterNot { it.factory }.sortedByDescending { it.createdAt }

    var saveDialog by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Preset?>(null) }
    val exportPresets = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let(viewModel::exportPresets) }
    val importPresets = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(viewModel::importPresets) }

    if (saveDialog) {
        NameDialog(
            title = stringResource(R.string.presets_save_current),
            label = stringResource(R.string.presets_name_label),
            placeholder = stringResource(R.string.presets_name_placeholder),
            initialValue = activePreset?.takeIf { !it.factory }?.name.orEmpty(),
            confirmLabel = stringResource(R.string.action_save),
            onConfirm = { viewModel.savePreset(it) },
            onDismiss = { saveDialog = false }
        )
    }
    pendingDelete?.let { preset ->
        ConfirmDialog(
            title = stringResource(R.string.presets_delete_title),
            body = stringResource(R.string.presets_delete_body, preset.name),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = { viewModel.deletePreset(preset) },
            onDismiss = { pendingDelete = null }
        )
    }

    val scrollState = rememberScrollState()
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val wide = maxWidth >= 760.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = if (wide) 24.dp else 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = stringResource(R.string.presets_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = { importPresets.launch(arrayOf("application/json", "text/plain", "*/*")) }) {
                    Text(stringResource(R.string.presets_import))
                }
                OutlinedButton(onClick = { exportPresets.launch("sfz-player-presets.json") }) {
                    Text(stringResource(R.string.presets_export))
                }
            }
            if (wide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1.05f),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CurrentSoundCard(
                            effects = effects,
                            activePreset = activePreset,
                            modified = modified,
                            onSave = { saveDialog = true },
                            onInit = { presets.firstOrNull { it.id == "factory-init" }?.let(viewModel::loadPreset) }
                        )
                        UserPresetsCard(
                            presets = user,
                            activeId = activePresetId,
                            onLoad = viewModel::loadPreset,
                            onDelete = { pendingDelete = it },
                            onSave = { saveDialog = true }
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        FactoryPresetsCard(
                            presets = factory,
                            activeId = activePresetId,
                            onLoad = viewModel::loadPreset
                        )
                    }
                }
            } else {
                CurrentSoundCard(
                    effects = effects,
                    activePreset = activePreset,
                    modified = modified,
                    onSave = { saveDialog = true },
                    onInit = { presets.firstOrNull { it.id == "factory-init" }?.let(viewModel::loadPreset) }
                )
                FactoryPresetsCard(
                    presets = factory,
                    activeId = activePresetId,
                    onLoad = viewModel::loadPreset
                )
                UserPresetsCard(
                    presets = user,
                    activeId = activePresetId,
                    onLoad = viewModel::loadPreset,
                    onDelete = { pendingDelete = it },
                    onSave = { saveDialog = true }
                )
            }
            Spacer(Modifier.height(2.dp))
        }
    }
}

@Composable
private fun CurrentSoundCard(
    effects: EffectsState,
    activePreset: Preset?,
    modified: Boolean,
    onSave: () -> Unit,
    onInit: () -> Unit
) {
    SfzCard(
        padding = androidx.compose.foundation.layout.PaddingValues(20.dp)
    ) {
        CardHeader(
            title = activePreset?.name ?: stringResource(R.string.presets_current),
            subtitle = stringResource(R.string.presets_subtitle),
            icon = {
                Icon(
                    Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            },
            trailing = {
                if (modified) {
                    StatusChip(
                        text = stringResource(R.string.status_preset_modified),
                        accent = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        )
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            EffectSummary(
                effects = effects,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(10.dp))
            StatusChip(
                text = stringResource(R.string.presets_gain, formatDb(effects.masterGainDb)),
                accent = MaterialTheme.colorScheme.secondary,
                dot = false
            )
        }
        if (modified) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.presets_modified_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onSave,
                modifier = Modifier.weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = 14.dp,
                    vertical = 11.dp
                )
            ) {
                Icon(
                    Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_save_preset))
            }
            TextButton(onClick = onInit) {
                Text(stringResource(R.string.presets_init))
            }
        }
    }
}

@Composable
private fun FactoryPresetsCard(
    presets: List<Preset>,
    activeId: String?,
    onLoad: (Preset) -> Unit
) {
    SfzCard {
        CardHeader(
            title = stringResource(R.string.presets_factory),
            subtitle = stringResource(R.string.presets_factory_readonly),
            icon = {
                Icon(
                    Icons.Rounded.Star,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        )
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            presets.forEach { preset ->
                PresetRow(
                    preset = preset,
                    active = preset.id == activeId,
                    onClick = { onLoad(preset) }
                )
            }
        }
    }
}

@Composable
private fun UserPresetsCard(
    presets: List<Preset>,
    activeId: String?,
    onLoad: (Preset) -> Unit,
    onDelete: (Preset) -> Unit,
    onSave: () -> Unit
) {
    SfzCard {
        CardHeader(
            title = stringResource(R.string.presets_user),
            subtitle = stringResource(R.string.presets_user_desc),
            icon = {
                Icon(
                    Icons.Rounded.Bookmarks,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(20.dp)
                )
            },
            trailing = {
                IconButton(onClick = onSave, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.action_save_preset),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        )
        Spacer(Modifier.height(12.dp))
        if (presets.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.3f),
                        RoundedCornerShape(14.dp)
                    )
                    .padding(16.dp)
            ) {
                Text(
                    text = stringResource(R.string.presets_none_user),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.forEach { preset ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PresetRow(
                            preset = preset,
                            active = preset.id == activeId,
                            onClick = { onLoad(preset) },
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(4.dp))
                        IconButton(onClick = { onDelete(preset) }, modifier = Modifier.size(34.dp)) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = stringResource(R.string.action_delete),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetRow(
    preset: Preset,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (active) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.28f)
        },
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            1.dp,
            if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = preset.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (active) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                EffectSummary(effects = preset.effects)
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = formatDb(preset.effects.masterGainDb),
                style = MaterialTheme.typography.labelSmall,
                color = accent.copy(alpha = 0.8f)
            )
        }
    }
}
