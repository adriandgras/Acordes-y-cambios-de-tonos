package com.example.ui.settings

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.backup.BackupImportPreview
import com.example.data.backup.BackupManager
import com.example.data.backup.BackupParseResult
import com.example.data.backup.ImportMode
import com.example.data.model.Song
import com.example.data.model.Tag
import com.example.data.repository.RepertoireRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsViewModel(
    private val repository: RepertoireRepository
) : ViewModel() {

    val isOffline: Boolean get() = repository.isOffline

    val songs: StateFlow<List<Song>> = repository.observeSongs()
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing songs in settings", firestoreError ?: error)
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    val tags: StateFlow<List<Tag>> = repository.observeTags()
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing tags in settings", firestoreError ?: error)
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    private val _importPreview = MutableStateFlow<BackupImportPreview?>(null)
    val importPreview: StateFlow<BackupImportPreview?> = _importPreview.asStateFlow()

    private val _importError = MutableStateFlow<String?>(null)
    val importError: StateFlow<String?> = _importError.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    fun exportBackupToUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val json = BackupManager.exportToJson(songs.value, tags.value)
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(json.toByteArray(Charsets.UTF_8))
                        stream.flush()
                    } ?: error("No se pudo abrir el destino para guardar el archivo.")
                }
            }.onSuccess {
                _statusMessage.value =
                    "Copia exportada (${songs.value.size} canciones, ${tags.value.size} etiquetas)."
            }.onFailure { e ->
                _statusMessage.value = e.localizedMessage ?: "No se pudo exportar la copia."
            }
            _isBusy.value = false
        }
    }

    fun prepareImportFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            _importError.value = null
            runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader(Charsets.UTF_8).readText()
                    } ?: error("No se pudo leer el archivo seleccionado.")
                }
            }.onSuccess { raw ->
                when (val result = BackupManager.parseAndValidate(raw)) {
                    is BackupParseResult.Success -> {
                        _importPreview.value = BackupManager.buildPreview(
                            payload = result.payload,
                            existingSongs = songs.value,
                            existingTags = tags.value
                        )
                    }
                    is BackupParseResult.Error -> {
                        _importError.value = result.messageEs
                    }
                }
            }.onFailure { e ->
                _importError.value = e.localizedMessage ?: "Error al abrir el archivo JSON."
            }
            _isBusy.value = false
        }
    }

    fun confirmImport(mode: ImportMode) {
        val preview = _importPreview.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            _importPreview.value = null
            repository.applyBackupImport(
                payload = preview.payload,
                mode = mode,
                currentSongs = songs.value,
                currentTags = tags.value
            ).onSuccess { summary ->
                val modeLabel = if (mode == ImportMode.REPLACE) "reemplazo" else "fusión"
                _statusMessage.value =
                    "Importación ($modeLabel) completada: ${summary.songsAdded} canciones agregadas, ${summary.songsSkipped} omitidas, ${summary.tagsAdded} etiquetas nuevas."
            }.onFailure { e ->
                _importError.value = e.localizedMessage ?: "Error al importar los datos."
            }
            _isBusy.value = false
        }
    }

    fun dismissImportPreview() {
        _importPreview.value = null
    }

    fun dismissImportError() {
        _importError.value = null
    }

    fun importPlainTextSongsFromUris(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            var added = 0
            var skipped = 0
            val existingKeys = songs.value.map { BackupManager.songDedupKey(it) }.toMutableSet()

            for (uri in uris) {
                val raw = runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            stream.bufferedReader(Charsets.UTF_8).readText()
                        } ?: ""
                    }
                }.getOrDefault("")
                if (raw.isBlank()) {
                    skipped++
                    continue
                }
                val normalized = com.example.domain.chord.ChordTransposer.normalizeSpaces(raw).trim()
                val extracted = com.example.domain.chord.ChordTransposer.extractMetadataFromPaste(normalized)
                val fallbackTitle = uri.lastPathSegment
                    ?.substringAfterLast('/')
                    ?.substringBeforeLast('.')
                    ?.replace('_', ' ')
                    ?.trim()
                    ?.ifBlank { "Canción importada" }
                    ?: "Canción importada"

                val title = (extracted?.title ?: fallbackTitle).take(150)
                val artist = (extracted?.artist ?: "").take(120)
                val key = (extracted?.originalKey
                    ?: com.example.domain.chord.ChordTransposer.inferKeyFromFirstChord(normalized)
                    ?: "C").take(10)
                val timeSig = (extracted?.timeSignature ?: "4/4").take(12)
                val body = (extracted?.bodyWithoutHeader ?: normalized).trim().take(25000)

                if (body.isBlank()) {
                    skipped++
                    continue
                }
                val dedupKey = "${title.trim().lowercase()}|${artist.trim().lowercase()}"
                if (dedupKey in existingKeys) {
                    skipped++
                    continue
                }
                repository.addSong(
                    title = title,
                    artist = artist,
                    originalKey = key,
                    timeSignature = timeSig,
                    tempoBpm = 0L,
                    content = body,
                    preferredSemitones = 0L,
                    spellingPreference = com.example.domain.chord.AccidentalSpelling.AUTO,
                    favorite = false,
                    tagIds = emptyList()
                ).onSuccess {
                    existingKeys.add(dedupKey)
                    added++
                }.onFailure {
                    skipped++
                }
            }

            _statusMessage.value =
                "Texto plano: $added ${if (added == 1) "canción importada" else "canciones importadas"}" +
                    if (skipped > 0) ", $skipped omitidas (vacías o duplicadas)." else "."
            _isBusy.value = false
        }
    }

    fun createTag(name: String, colorIndex: Long) {
        viewModelScope.launch {
            repository.addTag(name, colorIndex)
                .onSuccess { _statusMessage.value = "Etiqueta \"$name\" creada." }
                .onFailure { e ->
                    _statusMessage.value = e.localizedMessage ?: "No se pudo crear la etiqueta."
                }
        }
    }

    fun updateTag(tagId: String, name: String, colorIndex: Long) {
        viewModelScope.launch {
            repository.updateTag(tagId, name, colorIndex)
                .onSuccess { _statusMessage.value = "Etiqueta actualizada." }
                .onFailure { e ->
                    _statusMessage.value = e.localizedMessage ?: "No se pudo actualizar la etiqueta."
                }
        }
    }

    fun deleteTag(tagId: String) {
        viewModelScope.launch {
            repository.deleteTag(tagId)
                .onSuccess { _statusMessage.value = "Etiqueta eliminada." }
                .onFailure { e ->
                    _statusMessage.value = e.localizedMessage ?: "No se pudo eliminar la etiqueta."
                }
        }
    }

    fun reorderTags(orderedIds: List<String>) {
        viewModelScope.launch {
            repository.reorderTags(orderedIds)
                .onFailure { e ->
                    _statusMessage.value = e.localizedMessage ?: "No se pudo reordenar las etiquetas."
                }
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    private companion object {
        const val TAG = "SettingsVM"
    }
}
