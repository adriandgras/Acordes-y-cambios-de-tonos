package com.example.ui.detail

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.EventSongItem
import com.example.data.model.Song
import com.example.data.model.Tag
import com.example.data.repository.RepertoireRepository
import com.example.domain.chord.AccidentalSpelling
import com.example.domain.chord.ChordTransposer
import com.example.ui.state.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class EventKeyOverride(
    val eventId: String,
    val eventName: String,
    val itemId: String,
    val initialTargetKey: String,
    val initialSemitones: Long,
    val initialSpelling: AccidentalSpelling,
    val initialSingerName: String = ""
)

class SongDetailViewModel(
    private val repository: RepertoireRepository,
    private val songId: String,
    private val eventOverride: EventKeyOverride? = null,
    private val debounceMillis: Long = 450L,
    private val flushScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) : ViewModel() {

    val eventBannerName: String? = eventOverride?.eventName
    val isEventIsolatedMode: Boolean = eventOverride != null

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

    private val _transpositionSaveError = MutableStateFlow<String?>(null)
    val transpositionSaveError: StateFlow<String?> = _transpositionSaveError.asStateFlow()

    private val _isSavingTransposition = MutableStateFlow(false)
    val isSavingTransposition: StateFlow<Boolean> = _isSavingTransposition.asStateFlow()

    private var initializedFromSong = false
    private var latestOriginalKey = "C"
    private var activeEventSingerName: String = eventOverride?.initialSingerName ?: ""
    private var confirmedSemitones = 0
    private var confirmedSpelling = AccidentalSpelling.AUTO
    private var confirmedSingerName: String = eventOverride?.initialSingerName ?: ""
    private var persistJob: Job? = null

    fun syncInitialTransposition(song: Song) {
        latestOriginalKey = song.originalKey
        if (!initializedFromSong) {
            initializedFromSong = true
            val initialSemi: Int
            val initialSpelling: AccidentalSpelling
            if (eventOverride != null) {
                val item = EventSongItem(
                    id = eventOverride.itemId,
                    songId = song.id,
                    targetKey = eventOverride.initialTargetKey,
                    semitones = eventOverride.initialSemitones,
                    spellingPreference = eventOverride.initialSpelling.name,
                    singerName = eventOverride.initialSingerName
                )
                initialSemi = item.computeSemitonesFrom(song.originalKey)
                initialSpelling = eventOverride.initialSpelling
            } else {
                initialSemi = song.preferredSemitones.toInt().coerceIn(-11, 11)
                initialSpelling = song.resolvedSpelling()
            }
            confirmedSemitones = initialSemi
            confirmedSpelling = initialSpelling
            _semitones.value = initialSemi
            _spelling.value = initialSpelling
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

    fun setTargetKey(originalKey: String, targetKey: String, singerName: String? = null) {
        latestOriginalKey = originalKey
        val diff = ChordTransposer.semitoneDistance(originalKey, targetKey) ?: return
        _semitones.value = diff
        if (eventOverride != null && singerName != null) {
            activeEventSingerName = singerName.trim()
        }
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

    fun retrySaveTransposition() {
        persistJob?.cancel()
        viewModelScope.launch {
            persistLatestNow()
        }
    }

    fun dismissTranspositionError() {
        _transpositionSaveError.value = null
    }

    /**
     * Flushes any unpersisted final transposition value immediately without being cancelled
     * when the user exits the screen before the debounce elapses.
     */
    fun flushPendingTransposition() {
        if (!initializedFromSong) return
        val targetSemi = _semitones.value
        val targetSpelling = _spelling.value
        val targetSinger = activeEventSingerName
        val unchanged = if (eventOverride != null) {
            targetSemi == confirmedSemitones &&
                targetSpelling == confirmedSpelling &&
                targetSinger == confirmedSingerName
        } else {
            targetSemi == confirmedSemitones && targetSpelling == confirmedSpelling
        }
        if (unchanged) {
            persistJob?.cancel()
            return
        }
        persistJob?.cancel()
        val origKey = latestOriginalKey
        flushScope.launch {
            withContext(NonCancellable) {
                val result = if (eventOverride != null) {
                    val targetKeyName = ChordTransposer.transposeKeyName(origKey, targetSemi, targetSpelling)
                    repository.updateEventItemKey(
                        eventId = eventOverride.eventId,
                        itemId = eventOverride.itemId,
                        targetKey = targetKeyName,
                        semitones = targetSemi.toLong(),
                        spellingPreference = targetSpelling,
                        singerName = targetSinger
                    )
                } else {
                    repository.updateTransposition(
                        songId = songId,
                        preferredSemitones = targetSemi.toLong(),
                        spellingPreference = targetSpelling
                    )
                }
                result.onSuccess {
                    confirmedSemitones = targetSemi
                    confirmedSpelling = targetSpelling
                    if (eventOverride != null) confirmedSingerName = targetSinger
                }.onFailure { e ->
                    Log.w(TAG, "Failed to flush preferred transposition for $songId", e)
                }
            }
        }
    }

    override fun onCleared() {
        flushPendingTransposition()
        super.onCleared()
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

    fun setSongSingerKeys(singerKeys: Map<String, String>) {
        viewModelScope.launch {
            repository.setSongSingerKeys(songId, singerKeys)
                .onSuccess {
                    _feedbackMessage.value = "Tonos por cantante guardados."
                }
                .onFailure { e ->
                    _feedbackMessage.value = e.localizedMessage ?: "No se pudieron guardar los tonos por cantante."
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
        val pendingSemi = _semitones.value
        val pendingSpelling = _spelling.value
        val unchanged = if (eventOverride != null) {
            pendingSemi == confirmedSemitones &&
                pendingSpelling == confirmedSpelling &&
                activeEventSingerName == confirmedSingerName
        } else {
            pendingSemi == confirmedSemitones && pendingSpelling == confirmedSpelling
        }
        if (unchanged) {
            _transpositionSaveError.value = null
            return
        }
        persistJob = viewModelScope.launch {
            if (debounceMillis > 0L) delay(debounceMillis)
            persistLatestNow()
        }
    }

    private suspend fun persistLatestNow() {
        val targetSemi = _semitones.value
        val targetSpelling = _spelling.value
        val targetSinger = activeEventSingerName
        val unchanged = if (eventOverride != null) {
            targetSemi == confirmedSemitones &&
                targetSpelling == confirmedSpelling &&
                targetSinger == confirmedSingerName
        } else {
            targetSemi == confirmedSemitones && targetSpelling == confirmedSpelling
        }
        if (unchanged) {
            _transpositionSaveError.value = null
            return
        }
        _isSavingTransposition.value = true
        val result = if (eventOverride != null) {
            val targetKeyName = ChordTransposer.transposeKeyName(latestOriginalKey, targetSemi, targetSpelling)
            repository.updateEventItemKey(
                eventId = eventOverride.eventId,
                itemId = eventOverride.itemId,
                targetKey = targetKeyName,
                semitones = targetSemi.toLong(),
                spellingPreference = targetSpelling,
                singerName = targetSinger
            )
        } else {
            repository.updateTransposition(
                songId = songId,
                preferredSemitones = targetSemi.toLong(),
                spellingPreference = targetSpelling
            )
        }
        result.onSuccess {
            confirmedSemitones = targetSemi
            confirmedSpelling = targetSpelling
            if (eventOverride != null) confirmedSingerName = targetSinger
            _transpositionSaveError.value = null
        }.onFailure { e ->
            val msg = e.localizedMessage ?: "No se pudo guardar el tono preferido."
            _transpositionSaveError.value = msg
            _feedbackMessage.value = msg
        }
        _isSavingTransposition.value = false
    }

    private companion object {
        const val TAG = "SongDetailVM"
    }
}
