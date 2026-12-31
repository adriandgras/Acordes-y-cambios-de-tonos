package com.example.ui.editor

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.SpaceBar
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.Tag
import com.example.domain.chord.AccidentalSpelling
import com.example.domain.chord.ChordEditorFormatter
import com.example.domain.chord.ChordTransposer
import com.example.ui.components.ChordChartView
import com.example.ui.components.ExpressiveSectionSurface
import com.example.ui.components.ExpressiveTopContentSpacer
import com.example.ui.components.ExpressiveTopHeader
import com.example.ui.components.FloatingBottomScrim
import com.example.ui.components.FloatingControlCapsule
import com.example.ui.components.expressiveHairlineBorder
import com.example.ui.components.floatingBottomInset
import com.example.ui.components.verticalFadeMask
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SongEditorScreen(
    viewModel: SongEditorViewModel,
    onBack: () -> Unit,
    onSaved: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val allTags by viewModel.allTags.collectAsStateWithLifecycle()
    var showPreview by remember { mutableStateOf(false) }
    val editorFocusRequester = remember { FocusRequester() }
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollState = rememberScrollState()
    val isScrolled by remember {
        derivedStateOf { scrollState.value > 12 }
    }

    val openTextLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val fileName = uri.lastPathSegment?.substringAfterLast('/') ?: ""
            viewModel.importPlainTextFromUri(context, uri, fallbackName = fileName)
        }
    }

    LaunchedEffect(uiState.noticeMessage) {
        uiState.noticeMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearNotice()
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (uiState.isLoadingExisting) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
                    .align(Alignment.TopCenter)
                    .verticalFadeMask(topFadeHeight = 80.dp, bottomFadeHeight = 32.dp)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ExpressiveTopContentSpacer(extraHeight = 76.dp)

                if (uiState.errorMessage != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = uiState.errorMessage ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }

                // Quick import & helper pill row
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            openTextLauncher.launch(arrayOf("text/markdown", "text/plain", "*/*"))
                        },
                        shape = CircleShape,
                        modifier = Modifier.testTag("import_plain_text_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.UploadFile,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Importar .md / .txt", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { viewModel.detectHeaderFromContent() },
                        shape = CircleShape,
                        modifier = Modifier.testTag("detect_header_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoFixHigh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.editor_detect_header),
                            maxLines = 1
                        )
                    }
                    if (!uiState.isEditing) {
                        OutlinedButton(
                            onClick = { viewModel.loadSampleTemplate() },
                            shape = CircleShape,
                            modifier = Modifier.testTag("load_template_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Description,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.editor_load_template))
                        }
                    }
                }

                // Tonal metadata section
                ExpressiveSectionSurface(
                    shape = RoundedCornerShape(24.dp),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = expressiveHairlineBorder(0.38f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = uiState.title,
                            onValueChange = viewModel::onTitleChange,
                            label = { Text(stringResource(R.string.editor_field_title)) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("editor_title_input")
                        )

                        OutlinedTextField(
                            value = uiState.artist,
                            onValueChange = viewModel::onArtistChange,
                            label = { Text(stringResource(R.string.editor_field_artist)) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("editor_artist_input")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = uiState.originalKey,
                                onValueChange = viewModel::onOriginalKeyChange,
                                label = { Text(stringResource(R.string.editor_field_key)) },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                colors = fieldColors,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("editor_key_input")
                            )
                            OutlinedTextField(
                                value = uiState.timeSignature,
                                onValueChange = viewModel::onTimeSignatureChange,
                                label = { Text(stringResource(R.string.editor_field_timesig)) },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                colors = fieldColors,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("editor_timesig_input")
                            )
                            OutlinedTextField(
                                value = uiState.tempoText,
                                onValueChange = viewModel::onTempoChange,
                                label = { Text(stringResource(R.string.editor_field_tempo)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = RoundedCornerShape(16.dp),
                                colors = fieldColors,
                                modifier = Modifier
                                    .weight(0.9f)
                                    .testTag("editor_tempo_input")
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ChordTransposer.ALL_KEYS.forEach { keyItem ->
                                val selected = uiState.originalKey.equals(keyItem, ignoreCase = false)
                                FilterChip(
                                    selected = selected,
                                    onClick = { viewModel.onOriginalKeyChange(keyItem) },
                                    shape = CircleShape,
                                    label = {
                                        Text(
                                            text = keyItem,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    },
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = selected,
                                        borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                    )
                                )
                            }
                        }
                    }
                }

                // Reusable tags selector
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Etiquetas",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    val editableTags = remember(allTags) {
                        listOf(Tag.favoritesVirtualTag()) + allTags.filterNot {
                            it.id == Tag.FAVORITES_ID || it.systemTag
                        }.sortedBy { it.sortOrder }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        editableTags.forEach { tag ->
                            val selected = uiState.selectedTagIds.contains(tag.id)
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.toggleTag(tag.id) },
                                shape = CircleShape,
                                leadingIcon = {
                                    if (tag.id == Tag.FAVORITES_ID) {
                                        Icon(
                                            Icons.Rounded.Favorite,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    } else if (selected) {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                },
                                label = { Text(tag.name) },
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                )
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = !showPreview,
                        onClick = { showPreview = false },
                        shape = CircleShape,
                        label = { Text(stringResource(R.string.editor_write_tab)) }
                    )
                    FilterChip(
                        selected = showPreview,
                        onClick = { showPreview = true },
                        shape = CircleShape,
                        label = { Text(stringResource(R.string.editor_preview_tab)) }
                    )
                }

                if (!showPreview) {
                    OutlinedTextField(
                        value = uiState.contentValue,
                        onValueChange = viewModel::onContentValueChange,
                        label = { Text(stringResource(R.string.editor_field_content)) },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.editor_content_hint),
                                fontFamily = JetBrainsMonoFontFamily
                            )
                        },
                        textStyle = TextStyle(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 14.sp,
                            lineHeight = 22.sp
                        ),
                        shape = RoundedCornerShape(22.dp),
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 280.dp)
                            .focusRequester(editorFocusRequester)
                            .testTag("editor_content_input")
                    )
                } else {
                    ChordChartView(
                        content = uiState.content,
                        semitones = 0,
                        originalKey = uiState.originalKey,
                        spelling = AccidentalSpelling.AUTO
                    )
                }

                // Bottom breathing space above floating toolbar & IME
                Spacer(
                    modifier = Modifier
                        .floatingBottomInset(extraBottom = if (!showPreview) 144.dp else 36.dp)
                )
            }

            // Floating IME-aware chord formatting capsule at bottom
            AnimatedVisibility(
                visible = !showPreview,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    FloatingBottomScrim(
                        height = 128.dp,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                    FloatingControlCapsule(
                        shape = RoundedCornerShape(26.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                        border = expressiveHairlineBorder(0.55f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .widthIn(max = 720.dp)
                            .floatingBottomInset(extraBottom = 10.dp)
                            .padding(horizontal = 14.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ChordEditorFormatter.DEFAULT_SNIPPETS.forEach { snippet ->
                                    AssistChip(
                                        onClick = {
                                            viewModel.insertToolbarSnippet(snippet)
                                            runCatching { editorFocusRequester.requestFocus() }
                                        },
                                        shape = CircleShape,
                                        label = {
                                            Text(
                                                text = snippet.label,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontWeight = if (
                                                    snippet.kind == ChordEditorFormatter.SnippetKind.BAR ||
                                                    snippet.kind == ChordEditorFormatter.SnippetKind.REPEAT_BAR
                                                ) {
                                                    FontWeight.Bold
                                                } else {
                                                    FontWeight.Medium
                                                }
                                            )
                                        },
                                        modifier = Modifier.testTag("toolbar_chip_${snippet.label}")
                                    )
                                }
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AssistChip(
                                    onClick = {
                                        viewModel.undoContentChange()
                                        runCatching { editorFocusRequester.requestFocus() }
                                    },
                                    enabled = uiState.canUndo,
                                    shape = CircleShape,
                                    leadingIcon = {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.Undo,
                                            contentDescription = "Deshacer",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = { Text("Deshacer") },
                                    modifier = Modifier.testTag("toolbar_undo_button")
                                )
                                AssistChip(
                                    onClick = {
                                        viewModel.tidyBars()
                                        runCatching { editorFocusRequester.requestFocus() }
                                    },
                                    shape = CircleShape,
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.SpaceBar,
                                            contentDescription = "Alinear compases",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = { Text("Alinear |") },
                                    modifier = Modifier.testTag("toolbar_tidy_bars_button")
                                )
                            }
                        }
                    }
                }
            }
        }

        // Overlay top header with pill save button
        ExpressiveTopHeader(
            title = if (uiState.isEditing) {
                stringResource(R.string.editor_edit_title)
            } else {
                stringResource(R.string.editor_new_title)
            },
            isScrolled = isScrolled,
            onBack = onBack,
            backTestTag = "editor_back_button",
            backContentDescription = stringResource(R.string.action_back),
            modifier = Modifier.align(Alignment.TopCenter),
            actions = {
                Button(
                    onClick = { viewModel.saveSong(onSaved) },
                    enabled = !uiState.isSaving && !uiState.isLoadingExisting,
                    shape = CircleShape,
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .testTag("save_song_button")
                ) {
                    if (uiState.isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_save))
                    }
                }
            }
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .floatingBottomInset(extraBottom = if (!showPreview) 118.dp else 18.dp)
                .padding(horizontal = 16.dp)
        )
    }
}
