package com.example.ui.library

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.Song
import com.example.data.model.Tag
import com.example.data.repository.RepertoireRepository
import com.example.ui.state.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class SongSortOrder(val labelEs: String) {
    RECENT("Recientes"),
    TITLE("Título A-Z"),
    KEY("Tono")
}

data class LibraryFilterState(
    val query: String = "",
    val selectedTagId: String? = null,
    val sortOrder: SongSortOrder = SongSortOrder.RECENT
)

class SongLibraryViewModel(
    private val repository: RepertoireRepository
) : ViewModel() {

    val isOffline: Boolean get() = repository.isOffline

    private val _filterState = MutableStateFlow(LibraryFilterState())
    val filterState: StateFlow<LibraryFilterState> = _filterState.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    val tagsState: StateFlow<List<Tag>> = repository.observeTags()
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing tags", firestoreError ?: error)
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList()
        )

    private val songsSource: StateFlow<UiState<List<Song>>> = repository.observeSongs()
        .map<List<Song>, UiState<List<Song>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing songs", rootError)
            emit(UiState.Error(rootError.localizedMessage ?: "No se pudieron cargar las canciones."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val uiState: StateFlow<UiState<List<Song>>> = combine(songsSource, _filterState) { state, filter ->
        when (state) {
            is UiState.Success -> {
                val query = filter.query.trim().lowercase()
                val filtered = state.data.filter { song ->
                    val matchesTag = filter.selectedTagId == null || song.hasTag(filter.selectedTagId)
                    val matchesQuery = query.isEmpty() ||
                        song.title.lowercase().contains(query) ||
                        song.artist.lowercase().contains(query) ||
                        song.originalKey.lowercase().contains(query)
                    matchesTag && matchesQuery
                }
                val sorted = when (filter.sortOrder) {
                    SongSortOrder.RECENT -> filtered.sortedWith(
                        compareByDescending<Song> { it.hasTag(Tag.FAVORITES_ID) }
                            .thenByDescending { it.updatedAt?.seconds ?: 0L }
                            .thenBy { it.title.lowercase() }
                    )
                    SongSortOrder.TITLE -> filtered.sortedBy { it.title.lowercase() }
                    SongSortOrder.KEY -> filtered.sortedWith(
                        compareBy<Song> { it.originalKey.lowercase() }.thenBy { it.title.lowercase() }
                    )
                }
                UiState.Success(sorted)
            }
            else -> state
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading
    )

    val totalSongCount: StateFlow<Int> = songsSource.map { state ->
        (state as? UiState.Success)?.data?.size ?: 0
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = 0
    )

    fun onSearchQueryChanged(query: String) {
        _filterState.value = _filterState.value.copy(query = query)
    }

    fun onSelectTagFilter(tagId: String?) {
        _filterState.value = _filterState.value.copy(selectedTagId = tagId)
    }

    fun onCycleSortOrder() {
        val entries = SongSortOrder.entries
        val next = entries[(entries.indexOf(_filterState.value.sortOrder) + 1) % entries.size]
        _filterState.value = _filterState.value.copy(sortOrder = next)
    }

    fun toggleSongFavorite(song: Song) {
        viewModelScope.launch {
            repository.toggleFavorite(song)
                .onFailure { e ->
                    _actionMessage.value = e.localizedMessage ?: "No se pudo actualizar Favoritos."
                }
        }
    }

    fun setSongTags(songId: String, tagIds: Set<String>) {
        viewModelScope.launch {
            repository.setSongTags(songId, tagIds)
                .onFailure { e ->
                    _actionMessage.value = e.localizedMessage ?: "No se pudieron guardar las etiquetas."
                }
        }
    }

    fun deleteSong(songId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.deleteSong(songId)
                .onSuccess {
                    _actionMessage.value = "Canción eliminada del repertorio."
                }
                .onFailure { e ->
                    _actionMessage.value = e.localizedMessage ?: "No se pudo eliminar la canción."
                }
            _isBusy.value = false
        }
    }

    fun importSampleSong(onImported: (String) -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.importSampleSong()
                .onSuccess { newId ->
                    _actionMessage.value = "Canción de ejemplo agregada."
                    onImported(newId)
                }
                .onFailure { e ->
                    _actionMessage.value = e.localizedMessage ?: "Error al importar la canción de ejemplo."
                }
            _isBusy.value = false
        }
    }

    fun clearMessage() {
        _actionMessage.value = null
    }

    private companion object {
        const val TAG = "SongLibraryVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
