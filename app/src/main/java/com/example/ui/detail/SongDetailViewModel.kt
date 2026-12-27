package com.example.ui.detail

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.Song
import com.example.data.model.Tag
import com.example.data.repository.RepertoireRepository
import com.example.domain.chord.AccidentalSpelling
import com.example.domain.chord.ChordTransposer
import com.example.ui.state.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SongDetailViewModel(
    private val repository: RepertoireRepository,
    private val songId: String
) : ViewModel() {

    val songState: StateFlow<UiState<Song?>> = repository.observeSong(songId)
        .map<Song?, UiState<Song?>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing song $songId", rootError)
            emit(UiState.Error(rootError.localizedMessage ?: "No se pudo cargar la canción."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    val allTags: StateFlow<List<Tag>> = repository.observeTags()
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    private val _semitones = MutableStateFlow(0)
    val semitones: StateFlow<Int> = _semitones.asStateFlow()

    private val _spelling = MutableStateFlow(AccidentalSpelling.AUTO)
    val spelling: StateFlow<AccidentalSpelling> = _spelling.asStateFlow()

    private val _fontScale = MutableStateFlow(1.0f)
    val fontScale: StateFlow<Float> = _fontScale.asStateFlow()

    private val _keepScreenOn = MutableStateFlow(true)
    val keepScreenOn: StateFlow<Boolean> = _keepScreenOn.asStateFlow()

    private val _rawViewMode = MutableStateFlow(false)
    val rawViewMode: StateFlow<Boolean> = _rawViewMode.asStateFlow()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    private var initializedFromSong = false
    private var persistJob: Job? = null

    fun syncInitialTransposition(song: Song) {
        if (!initializedFromSong) {
            initializedFromSong = true
            _semitones.value = song.preferredSemitones.toInt().coerceIn(-11, 11)
            _spelling.value = song.resolvedSpelling()
        }
    }

    fun stepSemitones(delta: Int) {
        val next = (_semitones.value + delta).let { raw ->
            when {
                raw > 11 -> raw - 12
                raw < -11 -> raw + 12
                else -> raw
            }
        }
        _semitones.value = next
        schedulePersistTransposition()
    }

    fun setTargetKey(originalKey: String, targetKey: String) {
        val origMatch = Regex("""^([A-G][#♯b♭]{0,2})""").find(originalKey.trim())?.groupValues?.get(1) ?: return
        val origSemi = ChordTransposer.parseNoteToSemitone(origMatch.take(1), origMatch.drop(1)) ?: return
        val targetSemi = ChordTransposer.parseNoteToSemitone(targetKey.take(1), targetKey.drop(1)) ?: return
        var diff = ChordTransposer.normalizeMod12(targetSemi - origSemi)
        if (diff > 6) diff -= 12
        _semitones.value = diff
        schedulePersistTransposition()
    }

    fun resetTransposition() {
        _semitones.value = 0
        _spelling.value = AccidentalSpelling.AUTO
        schedulePersistTransposition()
    }

    fun setSpelling(spelling: AccidentalSpelling) {
        _spelling.value = spelling
        schedulePersistTransposition()
    }

    fun adjustFontScale(delta: Float) {
        _fontScale.value = (_fontScale.value + delta).coerceIn(0.8f, 1.55f)
    }

    fun toggleKeepScreenOn() {
        _keepScreenOn.value = !_keepScreenOn.value
    }

    fun toggleRawViewMode() {
        _rawViewMode.value = !_rawViewMode.value
    }

    fun toggleFavorite(song: Song) {
        viewModelScope.launch {
            repository.toggleFavorite(song)
                .onFailure { e ->
                    _feedbackMessage.value = e.localizedMessage ?: "No se pudo actualizar Favoritos."
                }
        }
    }

    fun setSongTags(tagIds: Set<String>) {
        viewModelScope.launch {
            repository.setSongTags(songId, tagIds)
                .onFailure { e ->
                    _feedbackMessage.value = e.localizedMessage ?: "No se pudieron actualizar las etiquetas."
                }
        }
    }

    fun deleteSong(onDeleted: () -> Unit) {
        viewModelScope.launch {
            repository.deleteSong(songId)
                .onSuccess { onDeleted() }
                .onFailure { e ->
                    _feedbackMessage.value = e.localizedMessage ?: "No se pudo eliminar la canción."
                }
        }
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }

    private fun schedulePersistTransposition() {
        persistJob?.cancel()
        persistJob = viewModelScope.launch {
            delay(450L)
            repository.updateTransposition(
                songId = songId,
                preferredSemitones = _semitones.value.toLong(),
                spellingPreference = _spelling.value
            )
        }
    }

    private companion object {
        const val TAG = "SongDetailVM"
    }
}
