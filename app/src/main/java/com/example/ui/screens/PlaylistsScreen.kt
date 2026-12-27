package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AudioTrack
import com.example.data.model.CoverStyle
import com.example.data.model.Playlist
import com.example.playback.PlaybackUiState
import com.example.ui.components.ArtworkImage
import com.example.ui.components.EmptyStateView
import com.example.ui.components.TrackRow
import com.example.ui.viewmodel.BenMusicViewModel

@Composable
fun PlaylistsScreen(
    playlists: List<Playlist>,
    allTracks: List<AudioTrack>,
    selectedPlaylistId: Long?,
    playbackState: PlaybackUiState,
    bottomPaddingDp: Int,
    viewModel: BenMusicViewModel,
    onCreatePlaylist: (String, String, String) -> Unit,
    onUpdatePlaylist: (Playlist) -> Unit,
    onDeletePlaylist: (Playlist) -> Unit,
    onOpenPlaylist: (Long?) -> Unit,
    onOpenFolders: () -> Unit,
    onPlayTrack: (AudioTrack, List<AudioTrack>) -> Unit,
    onPlayAll: (List<AudioTrack>, Boolean) -> Unit,
    onToggleFavorite: (AudioTrack) -> Unit,
    onAddToPlaylistSheet: (AudioTrack) -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }

    if (selectedPlaylistId != null) {
        PlaylistDetailScreen(
            playlistId = selectedPlaylistId,
            allTracks = allTracks,
            playbackState = playbackState,
            bottomPaddingDp = bottomPaddingDp,
            viewModel = viewModel,
            onBack = { onOpenPlaylist(null) },
            onUpdatePlaylist = onUpdatePlaylist,
            onDeletePlaylist = onDeletePlaylist,
            onPlayTrack = onPlayTrack,
            onPlayAll = onPlayAll,
            onToggleFavorite = onToggleFavorite,
            onAddToPlaylistSheet = onAddToPlaylistSheet
        )
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Playlists",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${playlists.size} collection${if (playlists.size > 1) "s" else ""} locale${if (playlists.size > 1) "s" else ""}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = onOpenFolders,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.testTag("playlists_open_folders_btn")
                    ) {
                        Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Dossiers")
                    }
                    Button(
                        onClick = { showCreateDialog = true },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.testTag("create_playlist_header_btn")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Créer")
                    }
                }
            }

            if (playlists.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Rounded.QueueMusic,
                    title = "Créez votre première playlist",
                    message = "Organisez vos morceaux par ambiance, louange, sport, travail ou voyage. Tout reste enregistré hors ligne.",
                    modifier = Modifier.weight(1f),
                    actionContent = {
                        Button(
                            onClick = { showCreateDialog = true },
                            modifier = Modifier.testTag("empty_create_playlist_btn")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Nouvelle playlist")
                        }
                    }
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 156.dp),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 6.dp,
                        bottom = (bottomPaddingDp + 88).dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(playlists, key = { it.id }) { playlist ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenPlaylist(playlist.id) }
                                .testTag("playlist_card_${playlist.id}"),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            tonalElevation = 2.dp
                        ) {
                            Column {
                                Box {
                                    ArtworkImage(
                                        artworkUri = null,
                                        seedId = playlist.id.toString(),
                                        coverKey = playlist.coverKey,
                                        contentDescription = playlist.name,
                                        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1f)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .matchParentSize()
                                            .background(
                                                Brush.verticalGradient(
                                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.48f))
                                                )
                                            )
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = Color.Black.copy(alpha = 0.55f),
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(10.dp)
                                    ) {
                                        Text(
                                            text = "${playlist.trackCount} titre${if (playlist.trackCount > 1) "s" else ""}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = playlist.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (playlist.description.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = playlist.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showCreateDialog = true },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = (bottomPaddingDp + 16).dp)
                .testTag("playlists_fab")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Nouvelle playlist")
        }
    }

    if (showCreateDialog) {
        PlaylistEditorDialog(
            title = "Nouvelle playlist",
            initialName = "",
            initialDescription = "",
            initialCoverKey = CoverStyle.MIDNIGHT.key,
            confirmLabel = "Créer",
            onDismiss = { showCreateDialog = false },
            onConfirm = { name, desc, cover ->
                onCreatePlaylist(name, desc, cover)
                showCreateDialog = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaylistDetailScreen(
    playlistId: Long,
    allTracks: List<AudioTrack>,
    playbackState: PlaybackUiState,
    bottomPaddingDp: Int,
    viewModel: BenMusicViewModel,
    onBack: () -> Unit,
    onUpdatePlaylist: (Playlist) -> Unit,
    onDeletePlaylist: (Playlist) -> Unit,
    onPlayTrack: (AudioTrack, List<AudioTrack>) -> Unit,
    onPlayAll: (List<AudioTrack>, Boolean) -> Unit,
    onToggleFavorite: (AudioTrack) -> Unit,
    onAddToPlaylistSheet: (AudioTrack) -> Unit
) {
    BackHandler(onBack = onBack)

    val playlist by remember(playlistId) { viewModel.observePlaylist(playlistId) }
        .collectAsStateWithLifecycle(initialValue = null)
    val tracks by remember(playlistId) { viewModel.observePlaylistTracks(playlistId) }
        .collectAsStateWithLifecycle(initialValue = emptyList())

    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showPickerSheet by remember { mutableStateOf(false) }

    val currentPlaylist = playlist

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 8.dp,
            bottom = (bottomPaddingDp + 28).dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "detail_top") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("playlist_back_btn")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
                }
                Row {
                    IconButton(
                        onClick = { showEditDialog = true },
                        modifier = Modifier.testTag("playlist_edit_btn")
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Modifier la playlist")
                    }
                    IconButton(
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.testTag("playlist_delete_btn")
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Supprimer la playlist",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        if (currentPlaylist != null) {
            item(key = "detail_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ArtworkImage(
                        artworkUri = null,
                        seedId = currentPlaylist.id.toString(),
                        coverKey = currentPlaylist.coverKey,
                        contentDescription = currentPlaylist.name,
                        modifier = Modifier.size(116.dp),
                        shape = RoundedCornerShape(22.dp)
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentPlaylist.name,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (currentPlaylist.description.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = currentPlaylist.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "${tracks.size} titre${if (tracks.size > 1) "s" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            item(key = "detail_actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onPlayAll(tracks, false) },
                        enabled = tracks.isNotEmpty(),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Lire")
                    }
                    OutlinedButton(
                        onClick = { onPlayAll(tracks, true) },
                        enabled = tracks.isNotEmpty(),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Aléatoire")
                    }
                    OutlinedButton(
                        onClick = { showPickerSheet = true },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.testTag("playlist_add_tracks_btn")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Ajouter des titres", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        if (tracks.isEmpty()) {
            item(key = "detail_empty") {
                EmptyStateView(
                    icon = Icons.Rounded.QueueMusic,
                    title = "Playlist vide",
                    message = "Ajoutez des morceaux de votre bibliothèque locale pour commencer l'écoute.",
                    actionContent = {
                        Button(onClick = { showPickerSheet = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Ajouter des titres")
                        }
                    }
                )
            }
        } else {
            items(tracks, key = { it.id }) { track ->
                val isCurrent = playbackState.currentTrack?.id == track.id
                TrackRow(
                    track = track,
                    isCurrent = isCurrent,
                    isPlaying = isCurrent && playbackState.isPlaying,
                    onPlayClick = { onPlayTrack(track, tracks) },
                    onToggleFavorite = { onToggleFavorite(track) },
                    onAddToPlaylist = { onAddToPlaylistSheet(track) },
                    onRemoveFromPlaylist = { viewModel.removeTrackFromPlaylist(playlistId, track) }
                )
            }
        }
    }

    if (showEditDialog && currentPlaylist != null) {
        PlaylistEditorDialog(
            title = "Modifier la playlist",
            initialName = currentPlaylist.name,
            initialDescription = currentPlaylist.description,
            initialCoverKey = currentPlaylist.coverKey,
            confirmLabel = "Enregistrer",
            onDismiss = { showEditDialog = false },
            onConfirm = { name, desc, cover ->
                onUpdatePlaylist(currentPlaylist.copy(name = name, description = desc, coverKey = cover))
                showEditDialog = false
            }
        )
    }

    if (showDeleteConfirm && currentPlaylist != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Supprimer cette playlist ?") },
            text = { Text("« ${currentPlaylist.name} » sera supprimée. Vos fichiers audio resteront intacts sur l'appareil.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeletePlaylist(currentPlaylist)
                    }
                ) {
                    Text("Supprimer", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Annuler")
                }
            }
        )
    }

    if (showPickerSheet && currentPlaylist != null) {
        val existingIds = remember(tracks) { tracks.map { it.id }.toSet() }
        ModalBottomSheet(
            onDismissRequest = { showPickerSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                Text(
                    text = "Ajouter à « ${currentPlaylist.name} »",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(12.dp))
                if (allTracks.isEmpty()) {
                    Text(
                        text = "Aucun morceau disponible. Scannez ou importez des fichiers dans l'onglet Musique.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(allTracks, key = { it.id }) { track ->
                            val alreadyIn = track.id in existingIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(enabled = !alreadyIn) {
                                        viewModel.addTrackToPlaylist(
                                            currentPlaylist.id,
                                            track,
                                            currentPlaylist.name
                                        )
                                    }
                                    .padding(vertical = 8.dp, horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ArtworkImage(
                                    artworkUri = track.artworkUri,
                                    seedId = track.id,
                                    contentDescription = track.title,
                                    modifier = Modifier.size(46.dp),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = track.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = track.artist,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = if (alreadyIn) Icons.Rounded.Check else Icons.Rounded.Add,
                                    contentDescription = if (alreadyIn) "Déjà ajouté" else "Ajouter",
                                    tint = if (alreadyIn) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PlaylistEditorDialog(
    title: String,
    initialName: String,
    initialDescription: String,
    initialCoverKey: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String, String, String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var description by remember { mutableStateOf(initialDescription) }
    var coverKey by remember { mutableStateOf(initialCoverKey) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nom de la playlist") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("playlist_name_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (facultatif)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Pochette",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CoverStyle.entries.forEach { style ->
                        val selected = coverKey == style.key
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .border(
                                    width = if (selected) 2.5.dp else 0.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable { coverKey = style.key }
                        ) {
                            ArtworkImage(
                                artworkUri = null,
                                seedId = style.key,
                                coverKey = style.key,
                                contentDescription = style.label,
                                modifier = Modifier.fillMaxSize(),
                                shape = RoundedCornerShape(14.dp)
                            )
                            if (selected) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name.trim(), description.trim(), coverKey) },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("playlist_dialog_confirm_btn")
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annuler")
            }
        }
    )
}
