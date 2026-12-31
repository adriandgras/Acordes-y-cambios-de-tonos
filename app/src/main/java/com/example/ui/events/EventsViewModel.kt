package com.example.ui.events

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.EventSongItem
import com.example.data.model.Song
import com.example.data.model.WorshipEvent
import com.example.data.repository.RepertoireRepository
import com.example.domain.chord.AccidentalSpelling
import com.example.domain.chord.ChordTransposer
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

class EventsViewModel(
    private val repository: RepertoireRepository
) : ViewModel() {

    val events: StateFlow<List<WorshipEvent>> = repository.observeEvents()
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing events", firestoreError ?: error)
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    val songs: StateFlow<List<Song>> = repository.observeSongs()
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing songs for events", firestoreError ?: error)
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    fun createEvent(
        name: String,
        dateText: String,
        notes: String,
        onCreated: ((String) -> Unit)? = null
    ) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            _statusMessage.value = "Escribe un nombre para el evento."
            return
        }
        viewModelScope.launch {
            repository.addEvent(cleanName, dateText.trim(), notes.trim())
                .onSuccess { id ->
                    _statusMessage.value = "Evento \"$cleanName\" creado."
                    onCreated?.invoke(id)
                }
                .onFailure { e ->
                    _statusMessage.value = e.localizedMessage ?: "No se pudo crear el evento."
                }
        }
    }

    fun updateEvent(eventId: String, name: String, dateText: String, notes: String) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            _statusMessage.value = "Escribe un nombre para el evento."
            return
        }
        viewModelScope.launch {
            repository.updateEvent(eventId, cleanName, dateText.trim(), notes.trim())
                .onSuccess {
                    _statusMessage.value = "Evento actualizado."
                }
                .onFailure { e ->
                    _statusMessage.value = e.localizedMessage ?: "No se pudo actualizar el evento."
                }
        }
    }

    fun deleteEvent(eventId: String, onDeleted: (() -> Unit)? = null) {
        viewModelScope.launch {
            repository.deleteEvent(eventId)
                .onSuccess {
                    _statusMessage.value = "Evento eliminado."
                    onDeleted?.invoke()
                }
                .onFailure { e ->
                    _statusMessage.value = e.localizedMessage ?: "No se pudo eliminar el evento."
                }
        }
    }

    fun addSongToEvent(
        event: WorshipEvent,
        song: Song,
        targetKey: String,
        singerName: String
    ) {
        val current = event.sortedItems()
        if (current.size >= WorshipEvent.MAX_ITEMS) {
            _statusMessage.value = "Máximo ${WorshipEvent.MAX_ITEMS} canciones por evento."
            return
        }
        val cleanKey = targetKey.trim().ifEmpty { song.originalKey }
        val shift = ChordTransposer.semitoneDistance(song.originalKey, cleanKey) ?: 0
        val newItem = EventSongItem(
            id = "itm_${UUID.randomUUID().toString().replace("-", "").take(12)}",
            songId = song.id,
            targetKey = cleanKey,
            semitones = shift.toLong(),
            spellingPreference = AccidentalSpelling.AUTO.name,
            singerName = singerName.trim().take(Song.MAX_SINGER_NAME_LENGTH),
            sortOrder = current.size.toLong()
        )
        viewModelScope.launch {
            repository.setEventItems(event.id, current + newItem)
                .onSuccess {
                    _statusMessage.value = "\"${song.title}\" agregada en $cleanKey."
                }
                .onFailure { e ->
                    _statusMessage.value = e.localizedMessage ?: "No se pudo agregar la canción."
                }
        }
    }

    fun updateItemKey(
        event: WorshipEvent,
        item: EventSongItem,
        originalKey: String,
        targetKey: String,
        singerName: String
    ) {
        val cleanKey = targetKey.trim().ifEmpty { originalKey }
        val shift = ChordTransposer.semitoneDistance(originalKey, cleanKey) ?: 0
        viewModelScope.launch {
            repository.updateEventItemKey(
                eventId = event.id,
                itemId = item.id,
                targetKey = cleanKey,
                semitones = shift.toLong(),
                spellingPreference = item.resolvedSpelling(),
                singerName = singerName.trim()
            ).onSuccess {
                _statusMessage.value = "Tono del evento actualizado a $cleanKey."
            }.onFailure { e ->
                _statusMessage.value = e.localizedMessage ?: "No se pudo cambiar el tono del evento."
            }
        }
    }

    fun removeItemFromEvent(event: WorshipEvent, itemId: String) {
        val next = event.sortedItems()
            .filterNot { it.id == itemId }
            .mapIndexed { idx, item -> item.copy(sortOrder = idx.toLong()) }
        viewModelScope.launch {
            repository.setEventItems(event.id, next)
                .onFailure { e ->
                    _statusMessage.value = e.localizedMessage ?: "No se pudo quitar la canción."
                }
        }
    }

    fun moveItem(event: WorshipEvent, itemId: String, direction: Int) {
        val current = event.sortedItems().toMutableList()
        val index = current.indexOfFirst { it.id == itemId }
        if (index == -1) return
        val targetIndex = (index + direction).coerceIn(0, current.lastIndex)
        if (targetIndex == index) return
        val moved = current.removeAt(index)
        current.add(targetIndex, moved)
        val reindexed = current.mapIndexed { idx, item -> item.copy(sortOrder = idx.toLong()) }
        viewModelScope.launch {
            repository.setEventItems(event.id, reindexed)
                .onFailure { e ->
                    _statusMessage.value = e.localizedMessage ?: "No se pudo reordenar el evento."
                }
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    private companion object {
        const val TAG = "EventsVM"
    }
}
