package com.example.ui.quick

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.SampleWorshipSong
import com.example.domain.chord.AccidentalSpelling
import com.example.domain.chord.ChordTransposer
import com.example.ui.components.ChordChartView
import com.example.ui.components.ExpressiveTopContentSpacer
import com.example.ui.components.ExpressiveTopHeader
import com.example.ui.components.FloatingControlCapsule
import com.example.ui.components.TranspositionControlCard
import com.example.ui.components.expressiveHairlineBorder
import com.example.ui.components.floatingBottomInset
import com.example.ui.components.verticalFadeMask
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.launch

@Composable
fun QuickTransposeScreen(
    onSaveToLibrary: (transposedContent: String, effectiveKey: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var rawInput by rememberSaveable { mutableStateOf("") }
    var sourceKey by rememberSaveable { mutableStateOf(QuickTransposeState.DEFAULT_KEY) }
    var semitones by rememberSaveable { mutableIntStateOf(0) }
    var spellingName by rememberSaveable { mutableStateOf(AccidentalSpelling.AUTO.name) }

    val spelling = remember(spellingName) {
        AccidentalSpelling.entries.firstOrNull { it.name == spellingName } ?: AccidentalSpelling.AUTO
    }

    val state = QuickTransposeState(
        rawInput = rawInput,
        sourceKey = sourceKey,
        semitones = semitones,
        spelling = spelling
    )

    fun applyState(next: QuickTransposeState) {
        rawInput = next.rawInput
        sourceKey = next.sourceKey
        semitones = next.semitones
        spellingName = next.spelling.name
    }

    val clipboardManager = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val copiedMsg = stringResource(R.string.copied_to_clipboard)
    val scrollState = rememberScrollState()
    val isScrolled by remember {
        derivedStateOf { scrollState.value > 12 }
    }

    val currentKey = remember(state.sourceKey, state.semitones, state.spelling) {
        ChordTransposer.transposeKeyName(state.sourceKey, state.semitones, state.spelling)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val isWide = maxWidth >= 600.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .align(Alignment.TopCenter)
                .verticalFadeMask(topFadeHeight = 84.dp, bottomFadeHeight = 36.dp)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ExpressiveTopContentSpacer(extraHeight = 76.dp)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val clip = clipboardManager.getText()?.text
                        if (!clip.isNullOrBlank()) {
                            applyState(QuickTransposeState.fromPastedText(clip))
                        }
                    },
                    shape = CircleShape,
                    modifier = Modifier.testTag("quick_paste_button")
                ) {
                    Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.quick_paste))
                }
                OutlinedButton(
                    onClick = {
                        val sampleText = "*${SampleWorshipSong.TITLE} (${SampleWorshipSong.ARTIST}). ${SampleWorshipSong.ORIGINAL_KEY} ${SampleWorshipSong.TIME_SIGNATURE}*\n${SampleWorshipSong.CONTENT}"
                        applyState(
                            QuickTransposeState.fromSample(
                                content = sampleText,
                                originalKey = SampleWorshipSong.ORIGINAL_KEY
                            )
                        )
                    },
                    shape = CircleShape,
                    modifier = Modifier.testTag("quick_sample_button")
                ) {
                    Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.quick_load_sample))
                }
                if (state.rawInput.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { applyState(QuickTransposeState.reset()) },
                        shape = CircleShape,
                        modifier = Modifier.testTag("quick_clear_button")
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.quick_clear))
                    }
                }
            }

            OutlinedTextField(
                value = state.rawInput,
                onValueChange = { applyState(state.withEditedText(it)) },
                label = { Text(stringResource(R.string.editor_field_content)) },
                placeholder = {
                    Text(
                        text = stringResource(R.string.editor_content_hint),
                        fontFamily = JetBrainsMonoFontFamily
                    )
                },
                textStyle = TextStyle(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp
                ),
                shape = RoundedCornerShape(22.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 148.dp, max = 230.dp)
                    .testTag("quick_chord_input")
            )

            if (state.rawInput.isNotBlank()) {
                TranspositionControlCard(
                    originalKey = state.sourceKey,
                    semitones = state.semitones,
                    spelling = state.spelling,
                    onStepSemitones = { delta -> applyState(state.withSemitoneStep(delta)) },
                    onSelectTargetKey = { targetKey -> applyState(state.withTargetKey(targetKey)) },
                    onSelectSpelling = { newSpelling -> applyState(state.withSpelling(newSpelling)) },
                    onReset = { applyState(state.withResetTransposition()) }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            clipboardManager.setText(AnnotatedString(state.transposedText))
                            scope.launch { snackbarHostState.showSnackbar(copiedMsg) }
                        },
                        shape = CircleShape,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("quick_copy_button")
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_copy))
                    }

                    Button(
                        onClick = {
                            val (transposed, effectiveKey) = state.toEditorDraft()
                            onSaveToLibrary(transposed, effectiveKey)
                        },
                        shape = CircleShape,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("quick_save_button")
                    ) {
                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.quick_save_to_library))
                    }
                }

                ChordChartView(
                    content = state.rawInput,
                    semitones = state.semitones,
                    originalKey = state.sourceKey,
                    spelling = state.spelling
                )
            }

            Spacer(
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .height(if (state.rawInput.isNotBlank() && !isWide) 176.dp else 112.dp)
            )
        }

        // Detached floating quick-step capsule above bottom navigation when transposing
        if (state.rawInput.isNotBlank()) {
            FloatingControlCapsule(
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
                border = expressiveHairlineBorder(0.55f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 16.dp, vertical = if (isWide) 18.dp else 88.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = { applyState(state.withSemitoneStep(-1)) },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = stringResource(R.string.transpose_semitone_down)
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = expressiveHairlineBorder(0.32f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = currentKey,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = when {
                                    state.semitones > 0 -> "+${state.semitones}"
                                    state.semitones < 0 -> "${state.semitones}"
                                    else -> "orig"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (state.semitones != 0 || state.spelling != AccidentalSpelling.AUTO) {
                        IconButton(
                            onClick = { applyState(state.withResetTransposition()) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = stringResource(R.string.transpose_reset)
                            )
                        }
                    }
                    FilledTonalIconButton(
                        onClick = { applyState(state.withSemitoneStep(1)) },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.transpose_semitone_up)
                        )
                    }
                }
            }
        }

        ExpressiveTopHeader(
            title = stringResource(R.string.quick_title),
            subtitle = stringResource(R.string.quick_subtitle),
            isScrolled = isScrolled,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .floatingBottomInset(extraBottom = if (isWide) 84.dp else 156.dp)
                .padding(horizontal = 16.dp)
        )
    }
}
