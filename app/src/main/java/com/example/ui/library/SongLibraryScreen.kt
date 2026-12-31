package com.example.ui.library

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.backup.PlainTextLibraryIO
import com.example.data.model.Song
import com.example.data.model.Tag
import com.example.domain.chord.ChordTransposer
import com.example.ui.components.AssignTagsDialog
import com.example.ui.components.ExpressiveSectionSurface
import com.example.ui.components.ExpressiveTopContentSpacer
import com.example.ui.components.ExpressiveTopHeader
import com.example.ui.components.HeaderActionPill
import com.example.ui.components.M3InteractiveCard
import com.example.ui.components.OfflineModeBanner
import com.example.ui.components.SingerKeyPill
import com.example.ui.components.TagManagerDialog
import com.example.ui.components.TagPill
import com.example.ui.components.expressiveHairlineBorder
import com.example.ui.components.verticalFadeMask
import com.example.ui.state.UiState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.tagColorsForIndex

@Composable
fun SongLibraryScreen(
    viewModel: SongLibraryViewModel,
    onOpenSong: (String) -> Unit,
    onCreateSong: (initialFolderId: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val tags by viewModel.tagsState.collectAsStateWithLifecycle()
    val folders by viewModel.foldersState.collectAsStateWithLifecycle()
    val filterState by viewModel.filterState.collectAsStateWithLifecycle()
    val totalCount by viewModel.totalSongCount.collectAsStateWithLifecycle()
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var songPendingDelete by remember { mutableStateOf<Song?>(null) }
    var songPendingTags by remember { mutableStateOf<Song?>(null) }
    var showFolderManager by remember { mutableStateOf(false) }

    val activeFolder = remember(filterState.openFolderId, folders) {
        filterState.openFolderId?.let { id -> folders.firstOrNull { it.id == id } }
    }
    val isInsideFolder = filterState.openFolderId != null

    val listState = rememberLazyListState()
    val isScrolled by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 12
        }
    }

    LaunchedEffect(filterState.openFolderId) {
        listState.scrollToItem(0)
    }

    val importPlainTextLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importPlainTextFiles(context, uris)
        }
    }

    val exportFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        val folder = activeFolder
        val currentSongs = (uiState as? UiState.Success)?.data ?: emptyList()
        if (uri != null && folder != null && currentSongs.isNotEmpty()) {
            viewModel.exportFolderToMarkdownUri(context, uri, currentSongs, folder.name)
        }
    }

    BackHandler(enabled = isInsideFolder) {
        viewModel.openFolder(null)
    }

    val tagsById = remember(tags) {
        buildMap {
            put(Tag.FAVORITES_ID, Tag.favoritesVirtualTag())
            tags.forEach { put(it.id, it) }
        }
    }

    LaunchedEffect(actionMessage) {
        actionMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    val activeSongsCount = (uiState as? UiState.Success)?.data?.size ?: 0
    val headerTitle = if (isInsideFolder) {
        activeFolder?.name ?: "Carpeta"
    } else {
        stringResource(R.string.library_title)
    }
    val headerSubtitle = if (isInsideFolder) {
        "$activeSongsCount ${if (activeSongsCount == 1) "canción" else "canciones"} · ${filterState.sortOrder.labelEs}"
    } else if (totalCount > 0) {
        "${folders.size} carpetas · $totalCount ${if (totalCount == 1) "canción" else "canciones"}"
    } else {
        "Organiza tus canciones en carpetas"
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val isWide = maxWidth >= 600.dp
        val fabBottomPadding = if (isWide) 20.dp else 94.dp

        // Scrollable content sits directly under the overlay header with progressive fade mask
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 820.dp)
                .align(Alignment.TopCenter)
                .verticalFadeMask(topFadeHeight = 84.dp, bottomFadeHeight = 32.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                bottom = if (isWide) 108.dp else 176.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "top_header_spacer") {
                ExpressiveTopContentSpacer(extraHeight = 76.dp)
            }

            if (viewModel.isOffline) {
                item(key = "offline_banner") {
                    OfflineModeBanner()
                }
            }

            item(key = "search_capsule") {
                OutlinedTextField(
                    value = filterState.query,
                    onValueChange = viewModel::onSearchQueryChanged,
                    placeholder = {
                        Text(
                            if (isInsideFolder) {
                                "Buscar en ${activeFolder?.name ?: "esta carpeta"}…"
                            } else {
                                stringResource(R.string.library_search_hint)
                            },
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
                        if (filterState.query.isNotEmpty()) {
                            IconButton(onClick = { viewModel.onSearchQueryChanged("") }) {
                                Icon(
                                    imageVector = Icons.Rounded.Clear,
                                    contentDescription = "Limpiar búsqueda"
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = CircleShape,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_songs_input")
                )
            }

            when (val state = uiState) {
                is UiState.Loading -> {
                    item(key = "loading_state") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }

                is UiState.Error -> {
                    item(key = "error_state") {
                        ExpressiveSectionSurface(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        ) {
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp)
                            )
                        }
                    }
                }

                is UiState.Success -> {
                    val songs = state.data
                    val showFoldersRoot = !isInsideFolder && filterState.query.isBlank()

                    if (totalCount == 0 && !isInsideFolder && filterState.query.isBlank()) {
                        item(key = "empty_folders_grid") {
                            FolderGridSection(
                                folders = folders,
                                onOpenFolder = viewModel::openFolder,
                                onCreateFolder = { showFolderManager = true }
                            )
                        }
                        item(key = "empty_songbook") {
                            EmptySongbookState(
                                isBusy = isBusy,
                                onImportPlainText = {
                                    importPlainTextLauncher.launch(arrayOf("text/markdown", "text/plain", "*/*"))
                                },
                                onImportSample = {
                                    viewModel.importSampleSong { newId -> onOpenSong(newId) }
                                },
                                onAddSong = { onCreateSong(null) }
                            )
                        }
                    } else if (showFoldersRoot) {
                        item(key = "folders_label") {
                            Text(
                                text = "Carpetas",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        item(key = "folders_grid") {
                            FolderGridSection(
                                folders = folders,
                                onOpenFolder = viewModel::openFolder,
                                onCreateFolder = { showFolderManager = true }
                            )
                        }
                    } else if (songs.isEmpty()) {
                        item(key = "empty_folder_state") {
                            ExpressiveSectionSurface(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 36.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FolderOpen,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.outline,
                                        modifier = Modifier.size(48.dp)
                                    )
                                    Text(
                                        text = if (filterState.query.isNotBlank()) {
                                            stringResource(R.string.library_no_results)
                                        } else {
                                            "Esta carpeta está vacía."
                                        },
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                    if (isInsideFolder && filterState.query.isBlank()) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(
                                                onClick = {
                                                    importPlainTextLauncher.launch(
                                                        arrayOf("text/markdown", "text/plain", "*/*")
                                                    )
                                                },
                                                shape = CircleShape
                                            ) {
                                                Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Importar .md")
                                            }
                                            Button(
                                                onClick = {
                                                    val preselect = filterState.openFolderId?.takeIf {
                                                        it != LibraryFolderIds.ALL && it != LibraryFolderIds.UNFILED
                                                    }
                                                    onCreateSong(preselect)
                                                },
                                                shape = CircleShape
                                            ) {
                                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Agregar canción")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        items(songs, key = { it.id }) { song ->
                            val assignedTags = song.effectiveTagIds()
                                .mapNotNull { tagsById[it] }
                                .sortedBy { it.sortOrder }
                            SongCard(
                                song = song,
                                assignedTags = assignedTags,
                                onClick = { onOpenSong(song.id) },
                                onToggleFavorite = { viewModel.toggleSongFavorite(song) },
                                onAssignTags = { songPendingTags = song },
                                onDelete = { songPendingDelete = song }
                            )
                        }
                    }
                }
            }
        }

        // Overlay top header blending smoothly over the progressive fade mask
        ExpressiveTopHeader(
            title = headerTitle,
            subtitle = headerSubtitle,
            isScrolled = isScrolled,
            onBack = if (isInsideFolder) { { viewModel.openFolder(null) } } else null,
            backTestTag = "folder_back_button",
            backContentDescription = "Volver a carpetas",
            modifier = Modifier.align(Alignment.TopCenter),
            actions = {
                HeaderActionPill(isScrolled = isScrolled) {
                    IconButton(
                        onClick = {
                            importPlainTextLauncher.launch(arrayOf("text/markdown", "text/plain", "*/*"))
                        },
                        enabled = !isBusy,
                        modifier = Modifier.testTag("library_import_plaintext_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.UploadFile,
                            contentDescription = "Importar archivos .md / .txt"
                        )
                    }
                    if (isInsideFolder) {
                        if (activeSongsCount > 0 && activeFolder != null) {
                            IconButton(
                                onClick = {
                                    exportFolderLauncher.launch(
                                        PlainTextLibraryIO.suggestedMarkdownFilename(activeFolder.name)
                                    )
                                },
                                enabled = !isBusy,
                                modifier = Modifier.testTag("folder_export_md_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = "Exportar carpeta como .md"
                                )
                            }
                        }
                        IconButton(
                            onClick = viewModel::onCycleSortOrder,
                            modifier = Modifier.testTag("sort_songs_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = "Ordenar: ${filterState.sortOrder.labelEs}"
                            )
                        }
                    } else {
                        IconButton(
                            onClick = { showFolderManager = true },
                            modifier = Modifier.testTag("manage_folders_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CreateNewFolder,
                                contentDescription = "Gestionar carpetas"
                            )
                        }
                    }
                }
            }
        )

        // Detached Gemini-style floating FAB above the floating nav capsule
        FloatingActionButton(
            onClick = {
                val preselectTag = filterState.openFolderId?.takeIf {
                    it != LibraryFolderIds.ALL && it != LibraryFolderIds.UNFILED
                }
                onCreateSong(preselectTag)
            },
            shape = RoundedCornerShape(20.dp),
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            elevation = FloatingActionButtonDefaults.elevation(
                defaultElevation = 2.dp,
                pressedElevation = 3.dp
            ),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(end = 18.dp, bottom = fabBottomPadding)
                .testTag("add_song_fab")
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = stringResource(R.string.action_new_song)
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = fabBottomPadding + 68.dp, start = 16.dp, end = 16.dp)
        )
    }

    songPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { songPendingDelete = null },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(stringResource(R.string.delete_dialog_title)) },
            text = { Text(stringResource(R.string.delete_dialog_body, target.title)) },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteSong(target.id)
                        songPendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_delete_button")
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { songPendingDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    songPendingTags?.let { target ->
        AssignTagsDialog(
            songTitle = target.title,
            allTags = tags,
            initialSelectedIds = target.effectiveTagIds(),
            onDismiss = { songPendingTags = null },
            onSave = { updatedIds ->
                viewModel.setSongTags(target.id, updatedIds)
                songPendingTags = null
            }
        )
    }

    if (showFolderManager) {
        TagManagerDialog(
            tags = tags,
            onCreateTag = viewModel::createFolder,
            onUpdateTag = viewModel::updateFolder,
            onDeleteTag = viewModel::deleteFolder,
            onReorderTags = viewModel::reorderFolders,
            onDismiss = { showFolderManager = false }
        )
    }
}

@Composable
private fun FolderGridSection(
    folders: List<LibraryFolderItem>,
    onOpenFolder: (String) -> Unit,
    onCreateFolder: () -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= 560.dp) 3 else 2
        val itemsWithCreate: List<LibraryFolderItem?> = folders + null
        val rows = itemsWithCreate.chunked(columns)

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    rowItems.forEach { folder ->
                        if (folder != null) {
                            FolderCard(
                                folder = folder,
                                onClick = { onOpenFolder(folder.id) },
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            NewFolderCard(
                                onClick = onCreateFolder,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderCard(
    folder: LibraryFolderItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = tagColorsForIndex(folder.colorIndex)
    val icon = when {
        folder.id == LibraryFolderIds.FAVORITES -> Icons.Rounded.Favorite
        folder.isAllSongs -> Icons.Rounded.LibraryMusic
        folder.isUnfiled -> Icons.Rounded.FolderOpen
        else -> Icons.Rounded.Folder
    }

    M3InteractiveCard(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        modifier = modifier.testTag("folder_card_${folder.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = bg,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${folder.songCount} ${if (folder.songCount == 1) "canción" else "canciones"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun NewFolderCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    M3InteractiveCard(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        modifier = modifier.testTag("new_folder_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.CreateNewFolder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Nueva carpeta",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Crear o gestionar",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SongCard(
    song: Song,
    assignedTags: List<Tag>,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAssignTags: () -> Unit,
    onDelete: () -> Unit
) {
    val semitones = song.preferredSemitones.toInt()
    val currentKey = remember(song.originalKey, semitones, song.spellingPreference) {
        ChordTransposer.transposeKeyName(
            song.originalKey,
            semitones,
            song.resolvedSpelling()
        )
    }

    M3InteractiveCard(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("song_card_${song.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = if (semitones != 0) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.size(54.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = currentKey,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (semitones != 0) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            }
                        )
                        if (semitones != 0) {
                            Text(
                                text = if (semitones > 0) "+$semitones" else "$semitones",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (song.artist.isNotBlank()) {
                            Text(
                                text = song.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = CircleShape
                        ) {
                            Text(
                                text = song.timeSignature,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        if (song.tempoBpm > 0) {
                            Text(
                                text = "${song.tempoBpm} BPM",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onAssignTags,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("tags_button_${song.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = "Asignar carpetas",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("favorite_button_${song.id}")
                ) {
                    Icon(
                        imageVector = if (song.hasTag(Tag.FAVORITES_ID)) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = stringResource(R.string.action_favorite),
                        tint = if (song.hasTag(Tag.FAVORITES_ID)) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("delete_button_${song.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val singerEntries = remember(song.singerKeys) { song.sortedSingerKeys() }
            if (assignedTags.isNotEmpty() || singerEntries.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    singerEntries.forEach { (singer, keyName) ->
                        SingerKeyPill(singer = singer, keyName = keyName)
                    }
                    assignedTags.forEach { tag ->
                        TagPill(tag = tag)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptySongbookState(
    isBusy: Boolean,
    onImportPlainText: () -> Unit,
    onImportSample: () -> Unit,
    onAddSong: () -> Unit
) {
    ExpressiveSectionSurface(
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        border = expressiveHairlineBorder(0.4f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_worship_hero_1795615939983),
                contentDescription = stringResource(R.string.cd_worship_hero),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(20.dp)),
                contentScale = ContentScale.Crop
            )
            Spacer(modifier = Modifier.height(16.dp))
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(30.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.library_empty_title),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Importa tus archivos .md / .txt o agrega tu primera canción en texto plano.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onImportPlainText,
                enabled = !isBusy,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("empty_import_md_button")
            ) {
                Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Importar archivos .md / .txt")
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = onImportSample,
                enabled = !isBusy,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("import_sample_button")
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.library_import_sample))
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(
                onClick = onAddSong,
                enabled = !isBusy,
                modifier = Modifier.testTag("add_first_song_button")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.library_add_first))
            }
        }
    }
}
