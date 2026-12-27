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
import com.example.domain.chord.ChordTransposer
import com.example.ui.components.ChordChartView
import com.example.ui.components.TranspositionControlCard
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickTransposeScreen(
    onSaveToLibrary: (rawContent: String, originalKey: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var rawInput by rememberSaveable { mutableStateOf("") }
    var originalKey by rememberSaveable { mutableStateOf("A") }
    var semitones by rememberSaveable { mutableIntStateOf(0) }
    var spellingName by rememberSaveable { mutableStateOf(AccidentalSpelling.AUTO.name) }

    val spelling = remember(spellingName) {
        AccidentalSpelling.entries.firstOrNull { it.name == spellingName } ?: AccidentalSpelling.AUTO
    }

    val clipboardManager = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val copiedMsg = stringResource(R.string.copied_to_clipboard)

    fun applySmartKeyDetection(text: String) {
        val meta = ChordTransposer.extractMetadataFromPaste(text)
        if (meta != null) {
            originalKey = meta.originalKey
        }
    }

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
                                rawInput = clip
                                applySmartKeyDetection(clip)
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
                            rawInput = "*${SampleWorshipSong.TITLE} (${SampleWorshipSong.ARTIST}). ${SampleWorshipSong.ORIGINAL_KEY} ${SampleWorshipSong.TIME_SIGNATURE}*\n${SampleWorshipSong.CONTENT}"
                            originalKey = SampleWorshipSong.ORIGINAL_KEY
                            semitones = 0
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("quick_sample_button")
                    ) {
                        Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.quick_load_sample))
                    }
                    if (rawInput.isNotEmpty()) {
                        OutlinedButton(
                            onClick = {
                                rawInput = ""
                                semitones = 0
                            },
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
                    value = rawInput,
                    onValueChange = {
                        rawInput = it
                        applySmartKeyDetection(it)
                    },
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

                if (rawInput.isNotBlank()) {
                    TranspositionControlCard(
                        originalKey = originalKey,
                        semitones = semitones,
                        spelling = spelling,
                        onStepSemitones = { delta ->
                            semitones = (semitones + delta).let { raw ->
                                when {
                                    raw > 11 -> raw - 12
                                    raw < -11 -> raw + 12
                                    else -> raw
                                }
                            }
                        },
                        onSelectTargetKey = { targetKey ->
                            val origMatch = Regex("""^([A-G][#♯b♭]{0,2})""").find(originalKey.trim())?.groupValues?.get(1)
                            val origSemi = origMatch?.let { ChordTransposer.parseNoteToSemitone(it.take(1), it.drop(1)) } ?: 9
                            val targetSemi = ChordTransposer.parseNoteToSemitone(targetKey.take(1), targetKey.drop(1)) ?: 9
                            var diff = ChordTransposer.normalizeMod12(targetSemi - origSemi)
                            if (diff > 6) diff -= 12
                            semitones = diff
                        },
                        onSelectSpelling = { spellingName = it.name },
                        onReset = {
                            semitones = 0
                            spellingName = AccidentalSpelling.AUTO.name
                        }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val transposed = ChordTransposer.transposeChartText(
                                    content = rawInput,
                                    semitones = semitones,
                                    originalKey = originalKey,
                                    spelling = spelling
                                )
                                clipboardManager.setText(AnnotatedString(transposed))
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
                                val transposed = ChordTransposer.transposeChartText(
                                    content = rawInput,
                                    semitones = semitones,
                                    originalKey = originalKey,
                                    spelling = spelling
                                )
                                val newKey = ChordTransposer.transposeKeyName(originalKey, semitones, spelling)
                                onSaveToLibrary(transposed, newKey)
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
                        content = rawInput,
                        semitones = semitones,
                        originalKey = originalKey,
                        spelling = spelling
                    )
                }

                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }
}
