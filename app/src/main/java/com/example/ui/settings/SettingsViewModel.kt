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
import com.example.data.backup.ParsedPlainTextSong
import com.example.data.backup.PlainTextLibraryIO
import com.example.data.model.Song
import com.example.data.model.Tag
import com.example.data.model.WorshipEvent
import com.example.data.repository.RepertoireRepository
import com.example.domain.chord.AccidentalSpelling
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

    val events: StateFlow<List<WorshipEvent>> = repository.observeEvents()
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing events in settings", firestoreError ?: error)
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
                val json = BackupManager.exportToJson(songs.value, tags.value, events.value)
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

    fun exportAllMarkdownToUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val md = PlainTextLibraryIO.exportSongsToMarkdownBundle(songs.value)
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(md.toByteArray(Charsets.UTF_8))
                        stream.flush()
                    } ?: error("No se pudo abrir el destino para guardar el archivo .md.")
                }
            }.onSuccess {
                _statusMessage.value =
                    "Archivo Markdown exportado (${songs.value.size} ${if (songs.value.size == 1) "canción" else "canciones"})."
            }.onFailure { e ->
                _statusMessage.value = e.localizedMessage ?: "No se pudo exportar el archivo .md."
            }
            _isBusy.value = false
        }
    }

    fun exportLibraryZipToUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val zipBytes = withContext(Dispatchers.Default) {
                    PlainTextLibraryIO.exportLibraryToZipBytes(songs.value, tags.value)
                }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(zipBytes)
                        stream.flush()
                    } ?: error("No se pudo abrir el destino para guardar el archivo .zip.")
                }
            }.onSuccess {
                val folderCount = tags.value.count { !it.systemTag } + 1
                _statusMessage.value =
                    "Carpetas exportadas en .zip (${songs.value.size} canciones, $folderCount carpetas)."
            }.onFailure { e ->
                _statusMessage.value = e.localizedMessage ?: "No se pudo exportar el archivo .zip."
            }
            _isBusy.value = false
        }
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
                val fallbackTitle = uri.lastPathSegment
                    ?.substringAfterLast('/')
                    ?.substringBeforeLast('.')
                    ?.replace('_', ' ')
                    ?.trim()
                    ?.ifBlank { "Canción importada" }
                    ?: "Canción importada"

                val parsedSongs = PlainTextLibraryIO.parsePlainTextSongs(
                    rawText = raw,
                    fallbackTitle = fallbackTitle
                )
                if (parsedSongs.isEmpty()) {
                    skipped++
                    continue
                }
                for (parsed in parsedSongs) {
                    val dedupKey = "${parsed.title.trim().lowercase()}|${parsed.artist.trim().lowercase()}"
                    if (dedupKey in existingKeys) {
                        skipped++
                        continue
                    }
                    repository.addSong(
                        title = parsed.title,
                        artist = parsed.artist,
                        originalKey = parsed.originalKey,
                        timeSignature = parsed.timeSignature,
                        tempoBpm = 0L,
                        content = parsed.content,
                        preferredSemitones = 0L,
                        spellingPreference = AccidentalSpelling.AUTO,
                        favorite = false,
                        tagIds = emptyList()
                    ).onSuccess {
                        existingKeys.add(dedupKey)
                        added++
                    }.onFailure {
                        skipped++
                    }
                }
            }

            _statusMessage.value =
                "Texto plano: $added ${if (added == 1) "canción importada" else "canciones importadas"}" +
                    if (skipped > 0) ", $skipped omitidas (vacías o duplicadas)." else "."
            _isBusy.value = false
        }
    }

    fun importLibraryZipFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val bytes = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("No se pudo leer el archivo .zip seleccionado.")
                }
                withContext(Dispatchers.Default) {
                    PlainTextLibraryIO.parseSongsFromZipBytes(bytes)
                }
            }.onSuccess { parsedList ->
                if (parsedList.isEmpty()) {
                    _statusMessage.value = "El archivo .zip no contiene archivos .md ni .txt con acordes."
                    _isBusy.value = false
                    return@onSuccess
                }

                val existingKeys = songs.value.map { BackupManager.songDedupKey(it) }.toMutableSet()
                val tagIdsByLowerName = mutableMapOf<String, String>()
                tags.value.forEach { tag ->
                    tagIdsByLowerName[tag.name.trim().lowercase()] = tag.id
                }
                var nextColorIndex = (tags.value.count { !it.systemTag } % 6).toLong()
                var foldersCreated = 0
                var added = 0
                var skipped = 0

                // Group entries by song dedup key so songs exported into multiple folders retain all tags
                val grouped = linkedMapOf<String, Pair<ParsedPlainTextSong, MutableList<String>>>()
                for (entry in parsedList) {
                    val dedupKey = "${entry.title.trim().lowercase()}|${entry.artist.trim().lowercase()}"
                    val existing = grouped[dedupKey]
                    if (existing == null) {
                        val folders = mutableListOf<String>()
                        entry.folderTagName?.let { folders.add(it) }
                        grouped[dedupKey] = entry to folders
                    } else {
                        entry.folderTagName?.let { f ->
                            if (existing.second.none { it.equals(f, ignoreCase = true) }) {
                                existing.second.add(f)
                            }
                        }
                    }
                }

                for ((dedupKey, pair) in grouped) {
                    val (parsed, folderNames) = pair
                    if (dedupKey in existingKeys) {
                        skipped++
                        continue
                    }

                    val resolvedTagIds = mutableListOf<String>()
                    var isFavorite = false

                    for (folderName in folderNames) {
                        val lower = folderName.trim().lowercase()
                        if (lower == "favoritos" || lower == "favorites") {
                            isFavorite = true
                            resolvedTagIds.add(Tag.FAVORITES_ID)
                            continue
                        }
                        val existingId = tagIdsByLowerName[lower]
                        if (existingId != null) {
                            resolvedTagIds.add(existingId)
                        } else {
                            repository.addTag(folderName.trim().take(30), nextColorIndex)
                                .onSuccess { newId ->
                                    tagIdsByLowerName[lower] = newId
                                    resolvedTagIds.add(newId)
                                    nextColorIndex = (nextColorIndex + 1L) % 6L
                                    foldersCreated++
                                }
                        }
                    }

                    val distinctTags = resolvedTagIds.distinct()
                    repository.addSong(
                        title = parsed.title,
                        artist = parsed.artist,
                        originalKey = parsed.originalKey,
                        timeSignature = parsed.timeSignature,
                        tempoBpm = 0L,
                        content = parsed.content,
                        preferredSemitones = 0L,
                        spellingPreference = AccidentalSpelling.AUTO,
                        favorite = isFavorite,
                        tagIds = distinctTags
                    ).onSuccess {
                        existingKeys.add(dedupKey)
                        added++
                    }.onFailure {
                        skipped++
                    }
                }

                val folderNote = if (foldersCreated > 0) ", $foldersCreated carpetas creadas" else ""
                val skipNote = if (skipped > 0) ", $skipped omitidas" else ""
                _statusMessage.value =
                    "ZIP importado: $added ${if (added == 1) "canción" else "canciones"}$folderNote$skipNote."
            }.onFailure { e ->
                _importError.value = e.localizedMessage ?: "No se pudo leer el archivo .zip."
            }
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
