package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.AppSettings
import com.example.data.model.AudioTrack
import com.example.data.model.LibraryTab
import com.example.data.model.SortOption
import com.example.data.model.ThemeMode
import com.example.playback.PlaybackUiState
import com.example.ui.components.AnimatedAudioBars
import com.example.ui.components.ArtworkImage
import com.example.ui.components.EmptyStateView
import com.example.ui.components.StatBadgePill
import com.example.ui.components.TrackRow
import com.example.ui.viewmodel.LibraryFilterState

private data class FolderBucket(
    val path: String,
    val name: String,
    val count: Int,
    val totalDurationMs: Long
)

@Composable
fun LibraryScreen(
    allTracks: List<AudioTrack>,
    filteredTracks: List<AudioTrack>,
    playlistCount: Int,
    filterState: LibraryFilterState,
    settings: AppSettings,
    playbackState: PlaybackUiState,
    bottomPaddingDp: Int,
    onSearchChange: (String) -> Unit,
    onSelectTab: (LibraryTab) -> Unit,
    onSelectFolder: (String?) -> Unit,
    onSelectArtist: (String?) -> Unit,
    onSelectAlbum: (String?) -> Unit,
    onSortChange: (SortOption) -> Unit,
    onToggleDjMode: () -> Unit,
    onScanClick: () -> Unit,
    onImportClick: () -> Unit,
    onPlayTrack: (AudioTrack, List<AudioTrack>) -> Unit,
    onPlayAll: (List<AudioTrack>, Boolean) -> Unit,
    onToggleFavorite: (AudioTrack) -> Unit,
    onAddToPlaylist: (AudioTrack) -> Unit,
    onDeleteImported: (AudioTrack) -> Unit,
    onToggleTheme: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenSleepTimer: () -> Unit
) {
    var sortMenuOpen by remember { mutableStateOf(false) }

    val isSubSelectionOpen = filterState.selectedFolder != null ||
        filterState.selectedArtist != null ||
        filterState.selectedAlbum != null

    BackHandler(enabled = isSubSelectionOpen) {
        onSelectFolder(null)
        onSelectArtist(null)
        onSelectAlbum(null)
    }

    val isDark = when (settings.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val foldersGrouped = remember(allTracks, filterState.searchQuery) {
        val q = filterState.searchQuery.trim().lowercase()
        allTracks
            .groupBy { it.folderPath }
            .map { (path, list) ->
                val name = list.firstOrNull()?.folderName?.ifBlank { path.substringAfterLast('/') } ?: path
                FolderBucket(
                    path = path,
                    name = name,
                    count = list.size,
                    totalDurationMs = list.sumOf { it.durationMs }
                )
            }
            .filter { q.isEmpty() || it.name.lowercase().contains(q) || it.path.lowercase().contains(q) }
            .sortedBy { it.name.lowercase() }
    }

    val artistsGrouped = remember(allTracks, filterState.searchQuery) {
        val q = filterState.searchQuery.trim().lowercase()
        allTracks
            .groupBy { it.artist }
            .map { (name, list) -> Triple(name, list.size, list.firstOrNull()) }
            .filter { q.isEmpty() || it.first.lowercase().contains(q) }
            .sortedBy { it.first.lowercase() }
    }

    val albumsGrouped = remember(allTracks, filterState.searchQuery) {
        val q = filterState.searchQuery.trim().lowercase()
        allTracks
            .groupBy { it.album }
            .map { (name, list) -> Triple(name, list.size, list.firstOrNull()) }
            .filter { q.isEmpty() || it.first.lowercase().contains(q) }
            .sortedBy { it.first.lowercase() }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = (bottomPaddingDp + 24).dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Brand Header Row
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Benediction Music",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Lecteur local • Hors ligne",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onOpenSleepTimer,
                        modifier = Modifier.testTag("header_sleep_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bedtime,
                            contentDescription = "Minuteur de sommeil",
                            tint = if (playbackState.sleepTimerRemainingSec > 0 || playbackState.sleepAtEndOfTrack) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    IconButton(
                        onClick = onOpenEqualizer,
                        modifier = Modifier.testTag("header_eq_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = "Ouvrir l'égaliseur",
                            tint = if (settings.equalizer.enabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    IconButton(
                        onClick = onToggleTheme,
                        modifier = Modifier.testTag("header_theme_toggle_btn")
                    ) {
                        Icon(
                            imageVector = if (isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            contentDescription = if (isDark) "Passer en mode jour" else "Passer en mode sombre",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Studio Hero Banner with Mode DJ button (Scanner/Importer removed from banner!)
        item(key = "hero_banner") {
            val previewPainter = if (LocalInspectionMode.current) {
                painterResource(R.drawable.img_hero_studio_1798381019721)
            } else null

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 8.2f)
                    .clip(RoundedCornerShape(24.dp))
            ) {
                AsyncImage(
                    model = R.drawable.img_hero_studio_1798381019721,
                    contentDescription = "Studio audio Benediction Music",
                    placeholder = previewPainter,
                    error = painterResource(R.drawable.img_hero_studio_1798381019721),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xEC0C0D12),
                                    Color(0xAC12141C),
                                    Color(0x2812141C)
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (playbackState.isDjMode) {
                                Color(0xFFE87A5D).copy(alpha = 0.88f)
                            } else {
                                Color(0xFFF5B74F).copy(alpha = 0.22f)
                            }
                        ) {
                            Text(
                                text = if (playbackState.isDjMode) {
                                    "MODE DJ ACTIF • FONDU"
                                } else if (settings.ignoreAudioFocus) {
                                    "Lecture continue active"
                                } else {
                                    "Focus audio standard"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (playbackState.isDjMode) Color.White else Color(0xFFFFDEA4),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        if (playbackState.sleepTimerRemainingSec > 0 || playbackState.sleepAtEndOfTrack) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.Black.copy(alpha = 0.52f)
                            ) {
                                Text(
                                    text = if (playbackState.sleepAtEndOfTrack) {
                                        "Fin du titre"
                                    } else {
                                        val mins = (playbackState.sleepTimerRemainingSec + 59) / 60
                                        "Veille ${mins}m"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFFFDEA4),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    Column {
                        Text(
                            text = if (playbackState.isDjMode) {
                                "Mix aléatoire\nen continu"
                            } else {
                                "Ambiance\nsans pause"
                            },
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color(0xFFF8F4EC),
                            maxLines = 2
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (playbackState.isDjMode) Color(0xFFE87A5D) else Color(0xFFF5B74F),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable(onClick = onToggleDjMode)
                                    .testTag("hero_dj_mode_btn")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (playbackState.isDjMode) {
                                        Icon(
                                            imageVector = Icons.Rounded.Stop,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.AutoAwesome,
                                            contentDescription = null,
                                            tint = Color(0xFF281900),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (playbackState.isDjMode) "Arrêter Mode DJ" else "Mode DJ",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (playbackState.isDjMode) Color.White else Color(0xFF281900)
                                    )
                                }
                            }
                            if (playbackState.isDjMode) {
                                AnimatedAudioBars(
                                    isPlaying = playbackState.isPlaying,
                                    color = Color(0xFFFFDEA4),
                                    modifier = Modifier.size(width = 24.dp, height = 18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick Library Metrics
        item(key = "stats") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatBadgePill(
                    label = "Titres",
                    value = allTracks.size.toString(),
                    modifier = Modifier.weight(1f)
                )
                StatBadgePill(
                    label = "Dossiers",
                    value = foldersGrouped.size.toString(),
                    modifier = Modifier.weight(1f)
                )
                StatBadgePill(
                    label = "Playlists",
                    value = playlistCount.toString(),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Search Field
        item(key = "search_bar") {
            OutlinedTextField(
                value = filterState.searchQuery,
                onValueChange = onSearchChange,
                placeholder = {
                    Text(
                        text = "Rechercher un titre, dossier, artiste…",
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingIcon = {
                    if (filterState.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Effacer la recherche"
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = Color.Transparent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("library_search_input")
            )
        }

        // Category Filter Chips (including Dossiers right next to Titres / Artistes!)
        item(key = "category_chips") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(LibraryTab.entries) { tab ->
                    val selected = filterState.activeTab == tab
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectTab(tab) },
                        leadingIcon = if (tab == LibraryTab.FOLDERS) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Folder,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null,
                        label = {
                            Text(
                                text = tab.label,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier.testTag("library_tab_${tab.name.lowercase()}")
                    )
                }
            }
        }

        // Sub-selection breadcrumb if browsing inside a Folder, Artist, or Album
        if (isSubSelectionOpen) {
            item(key = "sub_header") {
                val selectedTitle = when {
                    filterState.selectedFolder != null -> filterState.selectedFolder.substringAfterLast('/')
                    filterState.selectedArtist != null -> filterState.selectedArtist
                    else -> filterState.selectedAlbum.orEmpty()
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = {
                        onSelectFolder(null)
                        onSelectArtist(null)
                        onSelectAlbum(null)
                    }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Retour"
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedTitle,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (filterState.selectedFolder != null) {
                            Text(
                                text = filterState.selectedFolder,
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

        val showingTracks = filterState.activeTab == LibraryTab.TRACKS ||
            filterState.activeTab == LibraryTab.FAVORITES ||
            filterState.selectedFolder != null ||
            filterState.selectedArtist != null ||
            filterState.selectedAlbum != null

        if (showingTracks && filteredTracks.isNotEmpty()) {
            item(key = "toolbar") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onPlayAll(filteredTracks, false) },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("library_play_all_btn")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Tout lire")
                    }
                    OutlinedButton(
                        onClick = { onPlayAll(filteredTracks, true) },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("library_shuffle_btn")
                    ) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Aléatoire")
                    }
                    Box {
                        IconButton(
                            onClick = { sortMenuOpen = true },
                            modifier = Modifier.testTag("library_sort_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = "Trier la bibliothèque"
                            )
                        }
                        DropdownMenu(
                            expanded = sortMenuOpen,
                            onDismissRequest = { sortMenuOpen = false }
                        ) {
                            SortOption.entries.forEach { opt ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = opt.label,
                                            fontWeight = if (settings.sortOption == opt) FontWeight.Bold else FontWeight.Normal,
                                            color = if (settings.sortOption == opt) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            }
                                        )
                                    },
                                    onClick = {
                                        sortMenuOpen = false
                                        onSortChange(opt)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Main Content Body
        if (filterState.activeTab == LibraryTab.FOLDERS && filterState.selectedFolder == null) {
            if (foldersGrouped.isEmpty()) {
                item(key = "empty_folders") {
                    EmptyStateView(
                        icon = Icons.Rounded.Folder,
                        title = "Aucun dossier audio",
                        message = "Les dossiers du téléphone contenant de la musique apparaîtront ici automatiquement."
                    )
                }
            } else {
                items(foldersGrouped, key = { "folder_${it.path}" }) { folder ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .clickable { onSelectFolder(folder.path) }
                            .padding(14.dp)
                            .testTag("folder_row_${folder.name}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = folder.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${folder.path}  •  ${folder.count} titre${if (folder.count > 1) "s" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "Ouvrir le dossier",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else if (filterState.activeTab == LibraryTab.ARTISTS && filterState.selectedArtist == null) {
            if (artistsGrouped.isEmpty()) {
                item(key = "empty_artists") {
                    EmptyStateView(
                        icon = Icons.Rounded.Person,
                        title = "Aucun artiste trouvé",
                        message = "Votre musique locale s'affichera ici dès qu'elle sera détectée."
                    )
                }
            } else {
                items(artistsGrouped, key = { "artist_${it.first}" }) { (artist, count, sample) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .clickable { onSelectArtist(artist) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ArtworkImage(
                            artworkUri = sample?.artworkUri,
                            seedId = artist,
                            contentDescription = artist,
                            modifier = Modifier.size(52.dp),
                            shape = CircleShape
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = artist,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$count titre${if (count > 1) "s" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else if (filterState.activeTab == LibraryTab.ALBUMS && filterState.selectedAlbum == null) {
            if (albumsGrouped.isEmpty()) {
                item(key = "empty_albums") {
                    EmptyStateView(
                        icon = Icons.Rounded.Album,
                        title = "Aucun album trouvé",
                        message = "Vos albums locaux apparaîtront ici dès que vos titres seront ajoutés."
                    )
                }
            } else {
                items(albumsGrouped, key = { "album_${it.first}" }) { (album, count, sample) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .clickable { onSelectAlbum(album) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ArtworkImage(
                            artworkUri = sample?.artworkUri,
                            seedId = album,
                            contentDescription = album,
                            modifier = Modifier.size(56.dp),
                            shape = RoundedCornerShape(12.dp)
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = album,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${sample?.artist ?: "Artiste inconnu"} • $count titre${if (count > 1) "s" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        } else {
            if (filteredTracks.isEmpty()) {
                item(key = "empty_tracks") {
                    when {
                        filterState.searchQuery.isNotBlank() -> EmptyStateView(
                            icon = Icons.Rounded.Search,
                            title = "Aucun résultat trouvé",
                            message = "Essayez un autre mot-clé."
                        )
                        filterState.activeTab == LibraryTab.FAVORITES -> EmptyStateView(
                            icon = Icons.Rounded.FavoriteBorder,
                            title = "Aucun favori pour l'instant",
                            message = "Touchez le cœur sur un morceau pour le retrouver instantanément ici."
                        )
                        else -> EmptyStateView(
                            icon = Icons.Rounded.LibraryMusic,
                            title = "Votre bibliothèque est prête",
                            message = "Autorisez l'accès audio pour afficher automatiquement vos fichiers MP3, FLAC, WAV, M4A et OGG, ou importez-les manuellement.",
                            actionContent = {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(onClick = onScanClick) {
                                        Text("Autoriser")
                                    }
                                    OutlinedButton(onClick = onImportClick) {
                                        Text("Importer")
                                    }
                                }
                            }
                        )
                    }
                }
            } else {
                items(filteredTracks, key = { it.id }) { track ->
                    val isCurrent = playbackState.currentTrack?.id == track.id
                    TrackRow(
                        track = track,
                        isCurrent = isCurrent,
                        isPlaying = isCurrent && playbackState.isPlaying,
                        onPlayClick = { onPlayTrack(track, filteredTracks) },
                        onToggleFavorite = { onToggleFavorite(track) },
                        onAddToPlaylist = { onAddToPlaylist(track) },
                        onDeleteImported = if (track.isImported) {
                            { onDeleteImported(track) }
                        } else null
                    )
                }
            }
        }
    }
}
