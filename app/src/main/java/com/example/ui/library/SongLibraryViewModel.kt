package com.example.ui.library

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.backup.BackupManager
import com.example.data.backup.PlainTextLibraryIO
import com.example.data.model.Song
import com.example.data.model.Tag
import com.example.data.repository.RepertoireRepository
import com.example.domain.chord.AccidentalSpelling
import com.example.ui.state.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SongSortOrder(val labelEs: String) {
    RECENT("Recientes"),
    TITLE("Título A-Z"),
    KEY("Tono")
}

object LibraryFolderIds {
    const val ALL = "__all_songs__"
    const val UNFILED = "__unfiled_songs__"
    const val FAVORITES = Tag.FAVORITES_ID
}

data class LibraryFolderItem(
    val id: String,
    val name: String,
    val colorIndex: Long,
    val songCount: Int,
    val isSystem: Boolean = false,
    val isAllSongs: Boolean = false,
    val isUnfiled: Boolean = false
)

data class LibraryFilterState(
    val query: String = "",
    val openFolderId: String? = null,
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

    val allSongs: StateFlow<List<Song>> = songsSource.map { state ->
        (state as? UiState.Success)?.data ?: emptyList()
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList()
    )

    val foldersState: StateFlow<List<LibraryFolderItem>> = combine(songsSource, tagsState) { state, tags ->
        val songs = (state as? UiState.Success)?.data ?: emptyList()
        val customTags = tags.filterNot { it.systemTag || it.id == Tag.FAVORITES_ID }
            .sortedBy { it.sortOrder }
        val favCount = songs.count { it.hasTag(Tag.FAVORITES_ID) }
        val unfiledCount = songs.count { song -> song.effectiveTagIds().isEmpty() }

        buildList {
            add(
                LibraryFolderItem(
                    id = LibraryFolderIds.FAVORITES,
                    name = Tag.FAVORITES_NAME,
                    colorIndex = 2L,
                    songCount = favCount,
                    isSystem = true
                )
            )
            customTags.forEach { tag ->
                add(
                    LibraryFolderItem(
                        id = tag.id,
                        name = tag.name,
                        colorIndex = tag.colorIndex,
                        songCount = songs.count { it.hasTag(tag.id) }
                    )
                )
            }
            if (unfiledCount > 0) {
                add(
                    LibraryFolderItem(
                        id = LibraryFolderIds.UNFILED,
                        name = "Sin carpeta",
                        colorIndex = 4L,
                        songCount = unfiledCount,
                        isSystem = true,
                        isUnfiled = true
                    )
                )
            }
            add(
                LibraryFolderItem(
                    id = LibraryFolderIds.ALL,
                    name = "Todas",
                    colorIndex = 0L,
                    songCount = songs.size,
                    isSystem = true,
                    isAllSongs = true
                )
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList()
    )

    val uiState: StateFlow<UiState<List<Song>>> = combine(songsSource, _filterState) { state, filter ->
        when (state) {
            is UiState.Success -> {
                val query = filter.query.trim().lowercase()
                val filtered = state.data.filter { song ->
                    val matchesFolder = when (filter.openFolderId) {
                        null, LibraryFolderIds.ALL -> true
                        LibraryFolderIds.UNFILED -> song.effectiveTagIds().isEmpty()
                        else -> song.hasTag(filter.openFolderId)
                    }
                    val matchesQuery = query.isEmpty() ||
                        song.title.lowercase().contains(query) ||
                        song.artist.lowercase().contains(query) ||
                        song.originalKey.lowercase().contains(query) ||
                        song.matchesSingerQuery(query)
                    matchesFolder && matchesQuery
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

    fun openFolder(folderId: String?) {
        _filterState.value = _filterState.value.copy(openFolderId = folderId, query = "")
    }

    fun onCycleSortOrder() {
        val entries = SongSortOrder.entries
        val next = entries[(entries.indexOf(_filterState.value.sortOrder) + 1) % entries.size]
        _filterState.value = _filterState.value.copy(sortOrder = next)
    }

    fun createFolder(name: String, colorIndex: Long) {
        viewModelScope.launch {
            repository.addTag(name, colorIndex)
                .onSuccess { _actionMessage.value = "Carpeta \"$name\" creada." }
                .onFailure { e ->
                    _actionMessage.value = e.localizedMessage ?: "No se pudo crear la carpeta."
                }
        }
    }

    fun updateFolder(tagId: String, name: String, colorIndex: Long) {
        viewModelScope.launch {
            repository.updateTag(tagId, name, colorIndex)
                .onSuccess { _actionMessage.value = "Carpeta actualizada." }
                .onFailure { e ->
                    _actionMessage.value = e.localizedMessage ?: "No se pudo actualizar la carpeta."
                }
        }
    }

    fun deleteFolder(tagId: String) {
        viewModelScope.launch {
            repository.deleteTag(tagId)
                .onSuccess {
                    if (_filterState.value.openFolderId == tagId) {
                        openFolder(null)
                    }
                    _actionMessage.value = "Carpeta eliminada."
                }
                .onFailure { e ->
                    _actionMessage.value = e.localizedMessage ?: "No se pudo eliminar la carpeta."
                }
        }
    }

    fun reorderFolders(orderedIds: List<String>) {
        viewModelScope.launch {
            repository.reorderTags(orderedIds)
                .onFailure { e ->
                    _actionMessage.value = e.localizedMessage ?: "No se pudieron reordenar las carpetas."
                }
        }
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
                    _actionMessage.value = e.localizedMessage ?: "No se pudieron guardar las carpetas."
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

    fun importPlainTextFiles(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        val currentFolder = _filterState.value.openFolderId
        val assignFolderId = currentFolder?.takeIf {
            it != LibraryFolderIds.ALL && it != LibraryFolderIds.UNFILED
        }
        viewModelScope.launch {
            _isBusy.value = true
            var added = 0
            var skipped = 0
            val existingKeys = allSongs.value.map { BackupManager.songDedupKey(it) }.toMutableSet()

            for (uri in uris) {
                val raw = runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            stream.bufferedReader(Charsets.UTF_8).readText()
                        } ?: ""
                    }
                }.getOrDefault("")
                val fallbackName = uri.lastPathSegment?.substringAfterLast('/') ?: "cancion.md"
                val parsedList = PlainTextLibraryIO.parsePlainTextSongs(raw, fallbackTitle = fallbackName)
                if (parsedList.isEmpty()) {
                    skipped++
                    continue
                }
                parsedList.forEach { parsed ->
                    val dedupKey = "${parsed.title.trim().lowercase()}|${parsed.artist.trim().lowercase()}"
                    if (dedupKey in existingKeys) {
                        skipped++
                    } else {
                        val tagList = if (assignFolderId != null) listOf(assignFolderId) else emptyList()
                        val isFav = assignFolderId == Tag.FAVORITES_ID
                        repository.addSong(
                            title = parsed.title,
                            artist = parsed.artist,
                            originalKey = parsed.originalKey,
                            timeSignature = parsed.timeSignature,
                            tempoBpm = 0L,
                            content = parsed.content,
                            preferredSemitones = 0L,
                            spellingPreference = AccidentalSpelling.AUTO,
                            favorite = isFav,
                            tagIds = tagList
                        ).onSuccess {
                            existingKeys.add(dedupKey)
                            added++
                        }.onFailure {
                            skipped++
                        }
                    }
                }
            }

            _actionMessage.value =
                "Texto plano: $added ${if (added == 1) "canción importada" else "canciones importadas"}" +
                    if (skipped > 0) ", $skipped omitidas." else "."
            _isBusy.value = false
        }
    }

    fun exportFolderToMarkdownUri(context: Context, uri: Uri, songsToExport: List<Song>, folderLabel: String) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val md = PlainTextLibraryIO.exportSongsToMarkdownBundle(songsToExport)
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(md.toByteArray(Charsets.UTF_8))
                        stream.flush()
                    } ?: error("No se pudo abrir el archivo destino.")
                }
            }.onSuccess {
                _actionMessage.value = "Exportadas ${songsToExport.size} canciones de \"$folderLabel\" en texto plano (.md)."
            }.onFailure { e ->
                _actionMessage.value = e.localizedMessage ?: "No se pudo exportar la carpeta."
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
