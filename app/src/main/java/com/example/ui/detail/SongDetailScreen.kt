package com.example.ui.detail

import android.app.Activity
import android.content.Intent
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.lan.LocalSessionManager
import com.example.data.lan.LocalSessionRole
import com.example.data.model.Song
import com.example.data.model.Tag
import com.example.domain.chord.AccidentalSpelling
import com.example.domain.chord.ChordTransposer
import com.example.ui.components.AssignTagsDialog
import com.example.ui.components.ChordChartView
import com.example.ui.components.SingerKeysDialog
import com.example.ui.components.TagPill
import com.example.ui.components.TranspositionControlCard
import com.example.ui.state.UiState
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SongDetailScreen(
    viewModel: SongDetailViewModel,
    knownSingerNames: List<String> = emptyList(),
    onBack: () -> Unit,
    onEditSong: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val songState by viewModel.songState.collectAsStateWithLifecycle()
    val allTags by viewModel.allTags.collectAsStateWithLifecycle()
    val semitones by viewModel.semitones.collectAsStateWithLifecycle()
    val spelling by viewModel.spelling.collectAsStateWithLifecycle()
    val fontScale by viewModel.fontScale.collectAsStateWithLifecycle()
    val keepScreenOn by viewModel.keepScreenOn.collectAsStateWithLifecycle()
    val rawViewMode by viewModel.rawViewMode.collectAsStateWithLifecycle()
    val feedbackMessage by viewModel.feedbackMessage.collectAsStateWithLifecycle()
    val transpositionSaveError by viewModel.transpositionSaveError.collectAsStateWithLifecycle()
    val lanState by LocalSessionManager.state.collectAsStateWithLifecycle()

    var showTagsDialog by remember { mutableStateOf(false) }
    var showSingerKeysDialog by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val copiedMessage = stringResource(R.string.copied_to_clipboard)

    DisposableEffect(viewModel) {
        onDispose {
            viewModel.flushPendingTransposition()
        }
    }

    DisposableEffect(keepScreenOn, context) {
        val window = (context as? Activity)?.window
        if (keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    LaunchedEffect(feedbackMessage) {
        feedbackMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearFeedback()
        }
    }

    val currentSong = (songState as? UiState.Success)?.data
    LaunchedEffect(currentSong?.id) {
        currentSong?.let { viewModel.syncInitialTransposition(it) }
    }
    LaunchedEffect(
        currentSong?.id,
        currentSong?.content,
        semitones,
        spelling,
        lanState.role,
        lanState.autoBroadcastDetailSong
    ) {
        if (currentSong != null &&
            lanState.role == LocalSessionRole.MODERATOR &&
            lanState.autoBroadcastDetailSong
        ) {
            LocalSessionManager.broadcastSong(currentSong, semitones, spelling)
        }
    }

    val exportMdLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        val song = currentSong ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            scope.launch {
                val mdContent = buildShareableChart(song, semitones, spelling)
                runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { stream ->
                            stream.write(mdContent.toByteArray(Charsets.UTF_8))
                            stream.flush()
                        } ?: error("No se pudo abrir el archivo destino.")
                    }
                }.onSuccess {
                    snackbarHostState.showSnackbar("Archivo .md guardado.")
                }.onFailure { e ->
                    snackbarHostState.showSnackbar(e.localizedMessage ?: "No se pudo guardar el archivo .md.")
                }
            }
        }
    }

    val tagsById = remember(allTags) {
        buildMap {
            put(Tag.FAVORITES_ID, Tag.favoritesVirtualTag())
            allTags.forEach { put(it.id, it) }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                title = {
                    if (currentSong != null) {
                        Column {
                            Text(
                                text = currentSong.title,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val meta = buildString {
                                if (currentSong.artist.isNotBlank()) append(currentSong.artist).append(" • ")
                                append(currentSong.timeSignature)
                                if (currentSong.tempoBpm > 0) append(" • ${currentSong.tempoBpm} BPM")
                            }
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    if (currentSong != null) {
                        IconButton(
                            onClick = { showTagsDialog = true },
                            modifier = Modifier.testTag("detail_tags_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Label,
                                contentDescription = "Etiquetas"
                            )
                        }
                        IconButton(
                            onClick = { viewModel.toggleFavorite(currentSong) },
                            modifier = Modifier.testTag("detail_favorite_button")
                        ) {
                            Icon(
                                imageVector = if (currentSong.hasTag(Tag.FAVORITES_ID)) {
                                    Icons.Rounded.Favorite
                                } else {
                                    Icons.Rounded.FavoriteBorder
                                },
                                contentDescription = stringResource(R.string.action_favorite),
                                tint = if (currentSong.hasTag(Tag.FAVORITES_ID)) {
                                    MaterialTheme.colorScheme.tertiary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        IconButton(
                            onClick = {
                                val textToShare = buildShareableChart(currentSong, semitones, spelling)
                                clipboardManager.setText(AnnotatedString(textToShare))
                                scope.launch { snackbarHostState.showSnackbar(copiedMessage) }
                            },
                            modifier = Modifier.testTag("detail_copy_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = stringResource(R.string.action_copy)
                            )
                        }
                        IconButton(
                            onClick = {
                                val textToShare = buildShareableChart(currentSong, semitones, spelling)
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    putExtra(Intent.EXTRA_TEXT, textToShare)
                                    type = "text/plain"
                                }
                                context.startActivity(Intent.createChooser(sendIntent, currentSong.title))
                            },
                            modifier = Modifier.testTag("detail_share_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = stringResource(R.string.action_share)
                            )
                        }
                        IconButton(
                            onClick = {
                                val targetKey = ChordTransposer.transposeKeyName(
                                    currentSong.originalKey,
                                    semitones,
                                    spelling
                                )
                                val safeName = currentSong.title
                                    .replace(Regex("""[^\p{L}\p{N}]+"""), "_")
                                    .trim('_')
                                    .ifBlank { "cancion" }
                                exportMdLauncher.launch("${safeName}_$targetKey.md")
                            },
                            modifier = Modifier.testTag("detail_export_md_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = "Guardar como .md"
                            )
                        }
                        IconButton(
                            onClick = { onEditSong(currentSong.id) },
                            modifier = Modifier.testTag("detail_edit_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = stringResource(R.string.action_edit)
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (val state = songState) {
                is UiState.Loading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }

                is UiState.Error -> {
                    Text(
                        text = state.message,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp)
                    )
                }

                is UiState.Success -> {
                    val song = state.data
                    if (song == null) {
                        Text(
                            text = "Canción no encontrada.",
                            modifier = Modifier.align(Alignment.Center)
                        )
                    } else {
                        val assignedTags = remember(song.tagIds, song.favorite, tagsById) {
                            song.effectiveTagIds().mapNotNull { tagsById[it] }.sortedBy { it.sortOrder }
                        }
                        SongStageBody(
                            song = song,
                            assignedTags = assignedTags,
                            eventBannerName = viewModel.eventBannerName,
                            semitones = semitones,
                            spelling = spelling,
                            fontScale = fontScale,
                            keepScreenOn = keepScreenOn,
                            rawViewMode = rawViewMode,
                            transpositionSaveError = transpositionSaveError,
                            isModeratorActive = lanState.role == LocalSessionRole.MODERATOR,
                            connectedLanReaders = lanState.connectedClients,
                            isBroadcastingThisSong = lanState.moderatorActiveSong?.id == song.id,
                            onBroadcastNow = {
                                LocalSessionManager.broadcastSong(song, semitones, spelling)
                                scope.launch {
                                    snackbarHostState.showSnackbar("Transmitiendo \"${song.title}\" en vivo.")
                                }
                            },
                            onRetrySaveTransposition = viewModel::retrySaveTransposition,
                            onStepSemitones = viewModel::stepSemitones,
                            onSelectTargetKey = { target ->
                                viewModel.setTargetKey(song.originalKey, target)
                            },
                            onSelectSingerKey = { singer, targetKey ->
                                viewModel.setTargetKey(song.originalKey, targetKey, singerName = singer)
                                scope.launch {
                                    snackbarHostState.showSnackbar("Tono ajustado para $singer ($targetKey)")
                                }
                            },
                            onManageSingerKeys = { showSingerKeysDialog = true },
                            onSelectSpelling = viewModel::setSpelling,
                            onReset = viewModel::resetTransposition,
                            onAdjustFont = viewModel::adjustFontScale,
                            onToggleKeepScreenOn = viewModel::toggleKeepScreenOn,
                            onToggleRawView = viewModel::toggleRawViewMode
                        )
                    }
                }
            }
        }
    }

    if (showTagsDialog && currentSong != null) {
        AssignTagsDialog(
            songTitle = currentSong.title,
            allTags = allTags,
            initialSelectedIds = currentSong.effectiveTagIds(),
            onDismiss = { showTagsDialog = false },
            onSave = { updatedIds ->
                viewModel.setSongTags(updatedIds)
                showTagsDialog = false
            }
        )
    }

    if (showSingerKeysDialog && currentSong != null) {
        val currentKey = ChordTransposer.transposeKeyName(currentSong.originalKey, semitones, spelling)
        SingerKeysDialog(
            songTitle = currentSong.title,
            currentKey = currentKey,
            initialSingerKeys = currentSong.singerKeys,
            knownSingerNames = knownSingerNames,
            onSave = { updatedMap ->
                viewModel.setSongSingerKeys(updatedMap)
                showSingerKeysDialog = false
            },
            onDismiss = { showSingerKeysDialog = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SongStageBody(
    song: Song,
    assignedTags: List<Tag>,
    eventBannerName: String?,
    semitones: Int,
    spelling: AccidentalSpelling,
    fontScale: Float,
    keepScreenOn: Boolean,
    rawViewMode: Boolean,
    transpositionSaveError: String?,
    isModeratorActive: Boolean,
    connectedLanReaders: Int,
    isBroadcastingThisSong: Boolean,
    onBroadcastNow: () -> Unit,
    onRetrySaveTransposition: () -> Unit,
    onStepSemitones: (Int) -> Unit,
    onSelectTargetKey: (String) -> Unit,
    onSelectSingerKey: (String, String) -> Unit,
    onManageSingerKeys: () -> Unit,
    onSelectSpelling: (AccidentalSpelling) -> Unit,
    onReset: () -> Unit,
    onAdjustFont: (Float) -> Unit,
    onToggleKeepScreenOn: () -> Unit,
    onToggleRawView: () -> Unit
) {
    val transposedRawText = remember(song.content, semitones, song.originalKey, spelling) {
        ChordTransposer.transposeChartText(
            content = song.content,
            semitones = semitones,
            originalKey = song.originalKey,
            spelling = spelling
        )
    }
    val currentKeyName = remember(song.originalKey, semitones, spelling) {
        ChordTransposer.transposeKeyName(song.originalKey, semitones, spelling)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpanded = maxWidth >= 840.dp
        if (isExpanded) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.38f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (eventBannerName != null) {
                        EventIsolationBanner(eventName = eventBannerName)
                    }
                    if (isModeratorActive) {
                        ModeratorBroadcastBanner(
                            connectedReaders = connectedLanReaders,
                            isBroadcastingThisSong = isBroadcastingThisSong,
                            onBroadcastNow = onBroadcastNow
                        )
                    }
                    if (assignedTags.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            assignedTags.forEach { TagPill(tag = it) }
                        }
                    }
                    SingerKeysBar(
                        singerKeys = song.sortedSingerKeys(),
                        currentKey = currentKeyName,
                        onSelectSingerKey = onSelectSingerKey,
                        onManageSingerKeys = onManageSingerKeys
                    )
                    TranspositionControlCard(
                        originalKey = song.originalKey,
                        semitones = semitones,
                        spelling = spelling,
                        onStepSemitones = onStepSemitones,
                        onSelectTargetKey = onSelectTargetKey,
                        onSelectSpelling = onSelectSpelling,
                        onReset = onReset
                    )
                    if (transpositionSaveError != null) {
                        TranspositionSaveErrorBanner(
                            message = transpositionSaveError,
                            onRetry = onRetrySaveTransposition
                        )
                    }
                    StageDisplayControls(
                        fontScale = fontScale,
                        keepScreenOn = keepScreenOn,
                        rawViewMode = rawViewMode,
                        onAdjustFont = onAdjustFont,
                        onToggleKeepScreenOn = onToggleKeepScreenOn,
                        onToggleRawView = onToggleRawView
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(0.62f)
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 32.dp)
                ) {
                    ChartSurfaceContent(
                        rawViewMode = rawViewMode,
                        transposedRawText = transposedRawText,
                        song = song,
                        semitones = semitones,
                        spelling = spelling,
                        fontScale = fontScale
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (eventBannerName != null) {
                    EventIsolationBanner(eventName = eventBannerName)
                }
                if (isModeratorActive) {
                    ModeratorBroadcastBanner(
                        connectedReaders = connectedLanReaders,
                        isBroadcastingThisSong = isBroadcastingThisSong,
                        onBroadcastNow = onBroadcastNow
                    )
                }
                if (assignedTags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        assignedTags.forEach { TagPill(tag = it) }
                    }
                }
                SingerKeysBar(
                    singerKeys = song.sortedSingerKeys(),
                    currentKey = currentKeyName,
                    onSelectSingerKey = onSelectSingerKey,
                    onManageSingerKeys = onManageSingerKeys
                )
                TranspositionControlCard(
                    originalKey = song.originalKey,
                    semitones = semitones,
                    spelling = spelling,
                    onStepSemitones = onStepSemitones,
                    onSelectTargetKey = onSelectTargetKey,
                    onSelectSpelling = onSelectSpelling,
                    onReset = onReset
                )
                if (transpositionSaveError != null) {
                    TranspositionSaveErrorBanner(
                        message = transpositionSaveError,
                        onRetry = onRetrySaveTransposition
                    )
                }
                StageDisplayControls(
                    fontScale = fontScale,
                    keepScreenOn = keepScreenOn,
                    rawViewMode = rawViewMode,
                    onAdjustFont = onAdjustFont,
                    onToggleKeepScreenOn = onToggleKeepScreenOn,
                    onToggleRawView = onToggleRawView
                )
                ChartSurfaceContent(
                    rawViewMode = rawViewMode,
                    transposedRawText = transposedRawText,
                    song = song,
                    semitones = semitones,
                    spelling = spelling,
                    fontScale = fontScale
                )
                Spacer(modifier = Modifier.height(28.dp))
            }
        }
    }
}

@Composable
private fun StageDisplayControls(
    fontScale: Float,
    keepScreenOn: Boolean,
    rawViewMode: Boolean,
    onAdjustFont: (Float) -> Unit,
    onToggleKeepScreenOn: () -> Unit,
    onToggleRawView: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FilterChip(
            selected = !rawViewMode,
            onClick = { if (rawViewMode) onToggleRawView() },
            label = { Text(stringResource(R.string.stage_view_formatted)) },
            modifier = Modifier.testTag("view_formatted_chip")
        )
        FilterChip(
            selected = rawViewMode,
            onClick = { if (!rawViewMode) onToggleRawView() },
            label = { Text(stringResource(R.string.stage_view_raw)) },
            modifier = Modifier.testTag("view_raw_chip")
        )
        FilterChip(
            selected = keepScreenOn,
            onClick = onToggleKeepScreenOn,
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Visibility,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            },
            label = { Text(stringResource(R.string.stage_keep_screen_on)) },
            modifier = Modifier.testTag("keep_screen_on_chip")
        )
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onAdjustFont(-0.1f) },
                    enabled = fontScale > 0.85f,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("font_smaller_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ZoomOut,
                        contentDescription = stringResource(R.string.stage_font_smaller)
                    )
                }
                Text(
                    text = "${(fontScale * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
                IconButton(
                    onClick = { onAdjustFont(0.1f) },
                    enabled = fontScale < 1.5f,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("font_larger_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ZoomIn,
                        contentDescription = stringResource(R.string.stage_font_larger)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChartSurfaceContent(
    rawViewMode: Boolean,
    transposedRawText: String,
    song: Song,
    semitones: Int,
    spelling: AccidentalSpelling,
    fontScale: Float
) {
    if (rawViewMode) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            SelectionContainer {
                Text(
                    text = transposedRawText,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = (14.5f * fontScale).sp,
                    lineHeight = (22 * fontScale).sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .padding(16.dp)
                        .testTag("raw_chart_text")
                )
            }
        }
    } else {
        ChordChartView(
            content = song.content,
            semitones = semitones,
            originalKey = song.originalKey,
            spelling = spelling,
            fontScale = fontScale,
            modifier = Modifier.testTag("formatted_chord_chart")
        )
    }
}

@Composable
private fun TranspositionSaveErrorBanner(
    message: String,
    onRetry: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("transposition_save_error_banner")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f)
            )
            androidx.compose.material3.TextButton(
                onClick = onRetry,
                modifier = Modifier.testTag("retry_save_transposition_button")
            ) {
                Text("Reintentar", color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    }
}

@Composable
private fun EventIsolationBanner(eventName: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("detail_event_isolation_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Event,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "Evento: $eventName · Tono independiente (no cambia el cancionero)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

@Composable
private fun ModeratorBroadcastBanner(
    connectedReaders: Int,
    isBroadcastingThisSong: Boolean,
    onBroadcastNow: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.WifiTethering,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp)
                )
                androidx.compose.foundation.layout.Spacer(modifier = Modifier.size(8.dp))
                Text(
                    text = if (isBroadcastingThisSong) {
                        "En vivo · $connectedReaders ${if (connectedReaders == 1) "lector" else "lectores"}"
                    } else {
                        "Sala Wi-Fi activa · $connectedReaders ${if (connectedReaders == 1) "lector" else "lectores"}"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            androidx.compose.material3.TextButton(
                onClick = onBroadcastNow,
                modifier = Modifier.testTag("detail_broadcast_now_button")
            ) {
                Text(if (isBroadcastingThisSong) "Actualizar" else "Enviar en vivo")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SingerKeysBar(
    singerKeys: List<Pair<String, String>>,
    currentKey: String,
    onSelectSingerKey: (singer: String, keyName: String) -> Unit,
    onManageSingerKeys: () -> Unit
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        singerKeys.forEach { (singer, keyName) ->
            val isActive = currentKey.equals(keyName, ignoreCase = true)
            FilterChip(
                selected = isActive,
                onClick = { onSelectSingerKey(singer, keyName) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = {
                    Text("$singer · $keyName")
                },
                modifier = Modifier.testTag("singer_key_chip_${singer.lowercase()}")
            )
        }
        AssistChip(
            onClick = onManageSingerKeys,
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            },
            label = {
                Text(if (singerKeys.isEmpty()) "+ Cantante" else "Editar tonos")
            },
            modifier = Modifier.testTag("manage_singer_keys_chip")
        )
    }
}

private fun buildShareableChart(
    song: Song,
    semitones: Int,
    spelling: AccidentalSpelling
): String {
    return ChordTransposer.exportAsMarkdown(
        title = song.title,
        artist = song.artist,
        originalKey = song.originalKey,
        timeSignature = song.timeSignature,
        content = song.content,
        semitones = semitones,
        spelling = spelling
    )
}
