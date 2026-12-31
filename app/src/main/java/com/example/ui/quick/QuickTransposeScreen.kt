package com.example.ui.quick

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.SampleWorshipSong
import com.example.domain.chord.AccidentalSpelling
import com.example.ui.components.ChordChartView
import com.example.ui.components.TranspositionControlCard
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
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

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.quick_title),
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = stringResource(R.string.quick_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val clip = clipboardManager.getText()?.text
                            if (!clip.isNullOrBlank()) {
                                applyState(QuickTransposeState.fromPastedText(clip))
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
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
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("quick_sample_button")
                    ) {
                        Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.quick_load_sample))
                    }
                    if (state.rawInput.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { applyState(QuickTransposeState.reset()) },
                            shape = RoundedCornerShape(12.dp),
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
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp, max = 220.dp)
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
                            shape = RoundedCornerShape(14.dp),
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
                            shape = RoundedCornerShape(14.dp),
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

                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }
}
