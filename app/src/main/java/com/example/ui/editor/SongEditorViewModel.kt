package com.example.ui.editor

import android.content.Context
import android.net.Uri
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.SampleWorshipSong
import com.example.data.model.Tag
import com.example.data.repository.RepertoireRepository
import com.example.domain.chord.AccidentalSpelling
import com.example.domain.chord.ChordEditorFormatter
import com.example.domain.chord.ChordTransposer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SongEditorUiState(
    val isEditing: Boolean = false,
    val title: String = "",
    val artist: String = "",
    val originalKey: String = "A",
    val timeSignature: String = "4/4",
    val tempoText: String = "",
    val contentValue: TextFieldValue = TextFieldValue(""),
    val selectedTagIds: Set<String> = emptySet(),
    val canUndo: Boolean = false,
    val isSaving: Boolean = false,
    val isLoadingExisting: Boolean = false,
    val errorMessage: String? = null,
    val noticeMessage: String? = null
) {
    val content: String get() = contentValue.text
}

class SongEditorViewModel(
    private val repository: RepertoireRepository,
    private val editingSongId: String? = null,
    initialContent: String? = null,
    initialKey: String? = null,
    private val initialKeyIsAuthoritative: Boolean = false,
    initialTagId: String? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        SongEditorUiState(
            isEditing = editingSongId != null,
            isLoadingExisting = editingSongId != null,
            contentValue = TextFieldValue(
                text = initialContent ?: "",
                selection = TextRange((initialContent ?: "").length)
            ),
            originalKey = initialKey ?: "A",
            selectedTagIds = if (editingSongId == null && !initialTagId.isNullOrBlank()) {
                setOf(initialTagId)
            } else {
                emptySet()
            }
        )
    )
    val uiState: StateFlow<SongEditorUiState> = _uiState.asStateFlow()

    val allTags: StateFlow<List<Tag>> = repository.observeTags()
        .catch { emit(emptyList()) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    private val undoStack = ArrayDeque<TextFieldValue>()

    init {
        if (editingSongId != null) {
            loadExistingSong(editingSongId)
        } else if (!initialContent.isNullOrBlank()) {
            detectHeaderFromContent(preserveExistingKey = initialKeyIsAuthoritative && !initialKey.isNullOrBlank())
        }
    }

    private fun loadExistingSong(songId: String) {
        viewModelScope.launch {
            repository.observeSong(songId).collect { song ->
                if (song != null && _uiState.value.isLoadingExisting) {
                    _uiState.value = _uiState.value.copy(
                        title = song.title,
                        artist = song.artist,
                        originalKey = song.originalKey,
                        timeSignature = song.timeSignature,
                        tempoText = if (song.tempoBpm > 0) song.tempoBpm.toString() else "",
                        contentValue = TextFieldValue(
                            text = song.content,
                            selection = TextRange(song.content.length)
                        ),
                        selectedTagIds = song.effectiveTagIds(),
                        isLoadingExisting = false
                    )
                } else if (song == null && _uiState.value.isLoadingExisting) {
                    _uiState.value = _uiState.value.copy(
                        isLoadingExisting = false,
                        errorMessage = "No se encontró la canción."
                    )
                }
            }
        }
    }

    fun onTitleChange(value: String) {
        _uiState.value = _uiState.value.copy(title = value.take(150), errorMessage = null)
    }

    fun onArtistChange(value: String) {
        _uiState.value = _uiState.value.copy(artist = value.take(120), errorMessage = null)
    }

    fun onOriginalKeyChange(value: String) {
        _uiState.value = _uiState.value.copy(originalKey = value.take(10), errorMessage = null)
    }

    fun onTimeSignatureChange(value: String) {
        _uiState.value = _uiState.value.copy(timeSignature = value.take(12), errorMessage = null)
    }

    fun onTempoChange(value: String) {
        val digitsOnly = value.filter { it.isDigit() }.take(3)
        _uiState.value = _uiState.value.copy(tempoText = digitsOnly, errorMessage = null)
    }

    fun onContentValueChange(value: TextFieldValue) {
        val bounded = if (value.text.length > 25000) {
            val truncated = value.text.take(25000)
            TextFieldValue(
                text = truncated,
                selection = TextRange(
                    value.selection.start.coerceAtMost(truncated.length),
                    value.selection.end.coerceAtMost(truncated.length)
                )
            )
        } else {
            value
        }
        if (bounded.text != _uiState.value.contentValue.text) {
            pushUndo(_uiState.value.contentValue)
        }
        _uiState.value = _uiState.value.copy(
            contentValue = bounded,
            canUndo = undoStack.isNotEmpty(),
            errorMessage = null
        )
    }

    fun toggleTag(tagId: String) {
        val current = _uiState.value.selectedTagIds
        val next = if (current.contains(tagId)) current - tagId else current + tagId
        _uiState.value = _uiState.value.copy(selectedTagIds = next)
    }

    fun insertToolbarSnippet(snippet: ChordEditorFormatter.ToolbarSnippet) {
        val current = _uiState.value.contentValue
        val updated = ChordEditorFormatter.applySnippet(current, snippet)
        if (updated.text != current.text) {
            pushUndo(current)
        }
        _uiState.value = _uiState.value.copy(
            contentValue = updated,
            canUndo = undoStack.isNotEmpty(),
            errorMessage = null
        )
    }

    fun tidyBars() {
        val current = _uiState.value.contentValue
        val updated = ChordEditorFormatter.tidyMeasureBars(current)
        if (updated.text != current.text) {
            pushUndo(current)
            _uiState.value = _uiState.value.copy(
                contentValue = updated,
                canUndo = undoStack.isNotEmpty()
            )
        }
    }

    fun undoContentChange() {
        val previous = undoStack.removeLastOrNull() ?: return
        _uiState.value = _uiState.value.copy(
            contentValue = previous,
            canUndo = undoStack.isNotEmpty()
        )
    }

    fun loadSampleTemplate() {
        pushUndo(_uiState.value.contentValue)
        _uiState.value = _uiState.value.copy(
            title = SampleWorshipSong.TITLE,
            artist = SampleWorshipSong.ARTIST,
            originalKey = SampleWorshipSong.ORIGINAL_KEY,
            timeSignature = SampleWorshipSong.TIME_SIGNATURE,
            tempoText = SampleWorshipSong.TEMPO_BPM.toString(),
            contentValue = TextFieldValue(
                text = SampleWorshipSong.CONTENT,
                selection = TextRange(SampleWorshipSong.CONTENT.length)
            ),
            canUndo = undoStack.isNotEmpty(),
            errorMessage = null
        )
    }

    fun detectHeaderFromContent(preserveExistingKey: Boolean = false): Boolean {
        val extracted = ChordTransposer.extractMetadataFromPaste(_uiState.value.contentValue.text)
        if (extracted == null) {
            if (!preserveExistingKey) {
                _uiState.value = _uiState.value.copy(
                    noticeMessage = "No se encontró encabezado tipo \"# Título. Tono 4/4\" o \"*Título. Tono 4/4*\"."
                )
            }
            return false
        }
        pushUndo(_uiState.value.contentValue)
        val body = extracted.bodyWithoutHeader.take(25000)
        val effectiveKey = if (preserveExistingKey && _uiState.value.originalKey.isNotBlank()) {
            _uiState.value.originalKey
        } else {
            extracted.originalKey.take(10)
        }
        _uiState.value = _uiState.value.copy(
            title = _uiState.value.title.ifBlank { extracted.title }.take(150),
            artist = _uiState.value.artist.ifBlank { extracted.artist }.take(120),
            originalKey = effectiveKey,
            timeSignature = extracted.timeSignature.take(12),
            contentValue = TextFieldValue(text = body, selection = TextRange(body.length)),
            canUndo = undoStack.isNotEmpty(),
            errorMessage = null,
            noticeMessage = "Encabezado detectado: $effectiveKey ${extracted.timeSignature}"
        )
        return true
    }

    fun importPlainTextFromUri(context: Context, uri: Uri, fallbackName: String = "") {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader(Charsets.UTF_8).readText()
                    } ?: error("No se pudo leer el archivo.")
                }
            }.onSuccess { raw ->
                if (raw.isBlank()) {
                    _uiState.value = _uiState.value.copy(errorMessage = "El archivo seleccionado está vacío.")
                    return@onSuccess
                }
                val normalized = ChordTransposer.normalizeSpaces(raw).trim()
                pushUndo(_uiState.value.contentValue)
                val extracted = ChordTransposer.extractMetadataFromPaste(normalized)
                if (extracted != null) {
                    val body = extracted.bodyWithoutHeader.take(25000)
                    _uiState.value = _uiState.value.copy(
                        title = extracted.title.take(150),
                        artist = extracted.artist.take(120),
                        originalKey = extracted.originalKey.take(10),
                        timeSignature = extracted.timeSignature.take(12),
                        contentValue = TextFieldValue(text = body, selection = TextRange(0)),
                        canUndo = undoStack.isNotEmpty(),
                        errorMessage = null,
                        noticeMessage = "Archivo importado: ${extracted.title} (${extracted.originalKey} ${extracted.timeSignature})"
                    )
                } else {
                    val inferredKey = ChordTransposer.inferKeyFromFirstChord(normalized) ?: _uiState.value.originalKey
                    val cleanFallbackTitle = fallbackName
                        .substringBeforeLast('.')
                        .replace('_', ' ')
                        .trim()
                    val body = normalized.take(25000)
                    _uiState.value = _uiState.value.copy(
                        title = _uiState.value.title.ifBlank { cleanFallbackTitle }.take(150),
                        originalKey = inferredKey,
                        contentValue = TextFieldValue(text = body, selection = TextRange(0)),
                        canUndo = undoStack.isNotEmpty(),
                        errorMessage = null,
                        noticeMessage = "Texto plano cargado (tono detectado: $inferredKey)."
                    )
                }
            }.onFailure { e ->
                _uiState.value = _uiState.value.copy(
                    errorMessage = e.localizedMessage ?: "No se pudo importar el archivo de texto."
                )
            }
        }
    }

    fun clearNotice() {
        _uiState.value = _uiState.value.copy(noticeMessage = null)
    }

    fun saveSong(onSaved: (String) -> Unit) {
        val state = _uiState.value
        val cleanTitle = state.title.trim()
        val cleanContent = state.contentValue.text.trim()
        if (cleanTitle.isEmpty()) {
            _uiState.value = state.copy(errorMessage = "Escribe un título para la canción.")
            return
        }
        if (cleanContent.isEmpty()) {
            _uiState.value = state.copy(errorMessage = "Escribe o pega los acordes de la canción.")
            return
        }
        val tempoBpm = state.tempoText.toLongOrNull()?.coerceIn(0L, 300L) ?: 0L
        val key = state.originalKey.trim().ifEmpty { "C" }
        val timeSig = state.timeSignature.trim().ifEmpty { "4/4" }
        val tagList = state.selectedTagIds.toList()
        val isFav = state.selectedTagIds.contains(Tag.FAVORITES_ID)

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSaving = true, errorMessage = null)
            if (editingSongId == null) {
                repository.addSong(
                    title = cleanTitle,
                    artist = state.artist.trim(),
                    originalKey = key,
                    timeSignature = timeSig,
                    tempoBpm = tempoBpm,
                    content = cleanContent,
                    preferredSemitones = 0L,
                    spellingPreference = AccidentalSpelling.AUTO,
                    favorite = isFav,
                    tagIds = tagList
                ).onSuccess { newId ->
                    _uiState.value = _uiState.value.copy(isSaving = false)
                    onSaved(newId)
                }.onFailure { e ->
                    _uiState.value = _uiState.value.copy(
                        isSaving = false,
                        errorMessage = e.localizedMessage ?: "No se pudo guardar la canción."
                    )
                }
            } else {
                repository.updateSong(
                    songId = editingSongId,
                    title = cleanTitle,
                    artist = state.artist.trim(),
                    originalKey = key,
                    timeSignature = timeSig,
                    tempoBpm = tempoBpm,
                    content = cleanContent,
                    tagIds = tagList
                ).onSuccess {
                    _uiState.value = _uiState.value.copy(isSaving = false)
                    onSaved(editingSongId)
                }.onFailure { e ->
                    _uiState.value = _uiState.value.copy(
                        isSaving = false,
                        errorMessage = e.localizedMessage ?: "No se pudieron guardar los cambios."
                    )
                }
            }
        }
    }

    private fun pushUndo(snapshot: TextFieldValue) {
        if (undoStack.lastOrNull()?.text == snapshot.text) return
        if (undoStack.size >= 25) undoStack.removeFirst()
        undoStack.addLast(snapshot)
    }
}
