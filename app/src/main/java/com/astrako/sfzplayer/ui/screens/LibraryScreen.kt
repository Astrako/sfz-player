package com.astrako.sfzplayer.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistAddCheck
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.astrako.sfzplayer.R
import com.astrako.sfzplayer.library.InstrumentEntry
import com.astrako.sfzplayer.player.PlayerViewModel
import com.astrako.sfzplayer.ui.components.ConfirmDialog
import com.astrako.sfzplayer.ui.components.NameDialog
import com.astrako.sfzplayer.ui.components.SfzCard
import com.astrako.sfzplayer.ui.components.StatusChip
import com.astrako.sfzplayer.ui.formatBytes
import com.astrako.sfzplayer.ui.formatDate

@Composable
fun LibraryScreen(
    viewModel: PlayerViewModel,
    onBack: () -> Unit,
    onImportFolder: () -> Unit,
    onImportFile: () -> Unit,
    onLoadEntry: (InstrumentEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val entries by viewModel.instruments.collectAsStateWithLifecycle()
    val libraryReady by viewModel.libraryReady.collectAsStateWithLifecycle()
    val current by viewModel.currentEntry.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val demoBusy by viewModel.demoBusy.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<InstrumentEntry?>(null) }
    var deleteTarget by remember { mutableStateOf<InstrumentEntry?>(null) }
    var tagsTarget by remember { mutableStateOf<InstrumentEntry?>(null) }

    renameTarget?.let { entry ->
        NameDialog(
            title = stringResource(R.string.library_rename_title),
            label = stringResource(R.string.presets_name_label),
            placeholder = entry.displayName,
            initialValue = entry.displayName,
            confirmLabel = stringResource(R.string.action_save),
            onConfirm = { viewModel.renameInstrument(entry, it) },
            onDismiss = { renameTarget = null }
        )
    }
    deleteTarget?.let { entry ->
        ConfirmDialog(
            title = stringResource(R.string.library_delete_title),
            body = stringResource(R.string.library_delete_body, entry.displayName),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = { viewModel.deleteInstrument(entry) },
            onDismiss = { deleteTarget = null }
        )
    }
    tagsTarget?.let { entry ->
        NameDialog(
            title = stringResource(R.string.library_tags_title),
            label = stringResource(R.string.library_tags_label),
            placeholder = stringResource(R.string.library_tags_placeholder),
            initialValue = entry.tags.joinToString(", "),
            confirmLabel = stringResource(R.string.action_save),
            onConfirm = { viewModel.setInstrumentTags(entry, it) },
            onDismiss = { tagsTarget = null }
        )
    }

    val filtered = remember(entries, query, settings.favoriteIds) {
        val matched = if (query.isBlank()) {
            entries
        } else {
            entries.filter {
                it.displayName.contains(query, ignoreCase = true) ||
                    it.sfzPath.contains(query, ignoreCase = true) ||
                    it.tags.any { tag -> tag.contains(query, ignoreCase = true) }
            }
        }
        matched.sortedWith(
            compareByDescending<InstrumentEntry> { it.id in settings.favoriteIds }
                .thenBy { it.displayName.lowercase() }
        )
    }
    val hasDemo = entries.any { it.isDemo }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.library_title),
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = when {
                        !libraryReady -> stringResource(R.string.library_loading)
                        entries.isEmpty() -> stringResource(R.string.library_empty_title)
                        else -> pluralStringResource(
                            R.plurals.library_count,
                            entries.size,
                            entries.size
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!libraryReady || loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp
                )
                Spacer(Modifier.width(12.dp))
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                ImportCard(
                    demoBusy = demoBusy,
                    showDemo = !hasDemo,
                    onImportFolder = onImportFolder,
                    onImportFile = onImportFile,
                    onInstallDemo = viewModel::installDemo
                )
            }
            if (settings.setlistIds.isNotEmpty()) {
                item {
                    val byId = remember(entries) { entries.associateBy { it.id } }
                    SfzCard(padding = PaddingValues(14.dp)) {
                        Text(
                            text = stringResource(R.string.library_setlist),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Spacer(Modifier.height(6.dp))
                        settings.setlistIds.forEachIndexed { index, id ->
                            val entry = byId[id] ?: return@forEachIndexed
                            Text(
                                text = "${index + 1}. ${entry.displayName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            if (entries.isNotEmpty()) {
                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(stringResource(R.string.library_search)) },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp)
                    )
                }
            }
            if (!libraryReady) {
                item { LoadingLibrary() }
            } else if (entries.isEmpty()) {
                item {
                    EmptyLibrary(
                        onImportFolder = onImportFolder,
                        onImportFile = onImportFile
                    )
                }
            } else if (filtered.isEmpty()) {
                item {
                    SfzCard {
                        Text(
                            text = stringResource(R.string.library_no_results),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(filtered, key = { it.id }) { entry ->
                    InstrumentRow(
                        entry = entry,
                        isCurrent = current?.id == entry.id,
                        isFavorite = entry.id in settings.favoriteIds,
                        isInSetlist = entry.id in settings.setlistIds,
                        onLoad = { onLoadEntry(entry) },
                        onRename = { renameTarget = entry },
                        onDelete = { deleteTarget = entry },
                        onEditTags = { tagsTarget = entry },
                        onToggleFavorite = { viewModel.toggleFavorite(entry.id) },
                        onToggleSetlist = { viewModel.toggleSetlist(entry.id) }
                    )
                }
            }
            item {
                SfzCard(
                    padding = PaddingValues(14.dp)
                ) {
                    Row {
                        Icon(
                            Icons.Rounded.Star,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(9.dp))
                        Text(
                            text = stringResource(R.string.library_tip),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(18.dp)) }
        }
    }
}

@Composable
private fun ImportCard(
    demoBusy: Boolean,
    showDemo: Boolean,
    onImportFolder: () -> Unit,
    onImportFile: () -> Unit,
    onInstallDemo: () -> Unit
) {
    SfzCard(padding = PaddingValues(18.dp)) {
        Text(
            text = stringResource(R.string.library_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onImportFolder,
                modifier = Modifier.weight(1f),
                enabled = !demoBusy,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 11.dp)
            ) {
                Icon(
                    Icons.Rounded.FolderOpen,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_import_folder), maxLines = 1)
            }
            OutlinedButton(
                onClick = onImportFile,
                modifier = Modifier.weight(1f),
                enabled = !demoBusy,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 11.dp)
            ) {
                Icon(
                    Icons.Rounded.GridView,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_import_file), maxLines = 1)
            }
        }
        if (showDemo) {
            Spacer(Modifier.height(4.dp))
            TextButton(
                onClick = onInstallDemo,
                enabled = !demoBusy,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
            ) {
                if (demoBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(stringResource(R.string.library_demo))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.library_import_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun LoadingLibrary() {
    SfzCard(padding = PaddingValues(28.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.dp
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.library_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun EmptyLibrary(onImportFolder: () -> Unit, onImportFile: () -> Unit) {
    SfzCard(padding = PaddingValues(24.dp)) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .background(
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                    RoundedCornerShape(17.dp)
                )
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                    RoundedCornerShape(17.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(25.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.library_empty_title),
            style = MaterialTheme.typography.headlineSmall
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.library_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onImportFolder) {
                Text(stringResource(R.string.action_import_folder))
            }
            TextButton(onClick = onImportFile) {
                Text(stringResource(R.string.action_import_file))
            }
        }
    }
}

@Composable
private fun InstrumentRow(
    entry: InstrumentEntry,
    isCurrent: Boolean,
    isFavorite: Boolean,
    isInSetlist: Boolean,
    onLoad: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onEditTags: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleSetlist: () -> Unit
) {
    val accent = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = if (isCurrent) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.06f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            1.dp,
            if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
        )
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .background(accent.copy(alpha = 0.11f), RoundedCornerShape(13.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = entry.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (entry.isDemo) {
                            Spacer(Modifier.width(6.dp))
                            StatusChip(
                                text = stringResource(R.string.library_demo_badge),
                                accent = MaterialTheme.colorScheme.tertiary,
                                dot = false
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${formatBytes(entry.sizeBytes)} · ${formatDate(entry.importedAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (entry.tags.isNotEmpty()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = entry.tags.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (isCurrent) {
                    Spacer(Modifier.width(6.dp))
                    StatusChip(text = stringResource(R.string.library_current))
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    Text(
                        text = entry.sfzPath,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = onToggleFavorite, modifier = Modifier.size(32.dp)) {
                    Icon(
                        if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = stringResource(
                            if (isFavorite) R.string.library_favorite_remove
                            else R.string.library_favorite_add
                        ),
                        tint = if (isFavorite) MaterialTheme.colorScheme.secondary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onToggleSetlist, modifier = Modifier.size(32.dp)) {
                    Icon(
                        if (isInSetlist) Icons.AutoMirrored.Rounded.PlaylistAddCheck
                        else Icons.AutoMirrored.Rounded.PlaylistAdd,
                        contentDescription = stringResource(
                            if (isInSetlist) R.string.library_setlist_remove
                            else R.string.library_setlist_add
                        ),
                        tint = if (isInSetlist) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onEditTags, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Rounded.Label,
                        contentDescription = stringResource(R.string.library_tags_edit),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
                IconButton(onClick = onRename, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.action_rename),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Rounded.Delete,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onLoad,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    if (isCurrent) {
                        stringResource(R.string.action_reload)
                    } else {
                        stringResource(R.string.library_open)
                    }
                )
            }
        }
    }
}
