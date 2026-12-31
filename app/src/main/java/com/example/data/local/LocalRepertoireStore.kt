package com.example.data.local

import android.content.Context
import com.example.data.model.EventSongItem
import com.example.data.model.Song
import com.example.data.model.Tag
import com.example.data.model.WorshipEvent
import com.example.domain.chord.AccidentalSpelling
import com.google.firebase.Timestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Date
import java.util.UUID

/**
 * Atomic JSON file-backed local storage for Offline Mode.
 * Stores songs, reusable tags, and events in app-private storage (`filesDir`) with zero extra permissions.
 */
class LocalRepertoireStore(context: Context) {

    private val songsFile = File(context.applicationContext.filesDir, "offline_songs.json")
    private val tagsFile = File(context.applicationContext.filesDir, "offline_tags.json")
    private val eventsFile = File(context.applicationContext.filesDir, "offline_events.json")
    private val mutex = Mutex()

    private val songsFlow = MutableStateFlow(readSongsFromDisk())
    private val tagsFlow = MutableStateFlow(readTagsFromDisk())
    private val eventsFlow = MutableStateFlow(readEventsFromDisk())

    fun observeSongs(): Flow<List<Song>> = songsFlow.map { list ->
        list.sortedWith(
            compareByDescending<Song> { it.favorite || it.hasTag(Tag.FAVORITES_ID) }
                .thenByDescending { it.updatedAt?.seconds ?: 0L }
                .thenBy { it.title.lowercase() }
        )
    }

    fun observeSong(songId: String): Flow<Song?> = songsFlow.map { list ->
        list.firstOrNull { it.id == songId }
    }

    fun observeTags(): Flow<List<Tag>> = tagsFlow.map { list ->
        list.sortedWith(compareBy<Tag> { it.sortOrder }.thenBy { it.name.lowercase() })
    }

    fun observeEvents(): Flow<List<WorshipEvent>> = eventsFlow.map { list ->
        list.sortedWith(
            compareByDescending<WorshipEvent> { it.updatedAt?.seconds ?: 0L }
                .thenBy { it.name.lowercase() }
        )
    }

    fun observeEvent(eventId: String): Flow<WorshipEvent?> = eventsFlow.map { list ->
        list.firstOrNull { it.id == eventId }
    }

    fun snapshotSongs(): List<Song> = songsFlow.value
    fun snapshotTags(): List<Tag> = tagsFlow.value
    fun snapshotEvents(): List<WorshipEvent> = eventsFlow.value

    fun hasLocalData(): Boolean =
        songsFlow.value.isNotEmpty() || tagsFlow.value.isNotEmpty() || eventsFlow.value.isNotEmpty()

    suspend fun addSong(
        title: String,
        artist: String,
        originalKey: String,
        timeSignature: String,
        tempoBpm: Long,
        content: String,
        preferredSemitones: Long = 0L,
        spellingPreference: AccidentalSpelling = AccidentalSpelling.AUTO,
        favorite: Boolean = false,
        tagIds: List<String> = emptyList(),
        singerKeys: Map<String, String> = emptyMap()
    ): Result<String> = mutex.withLock {
        runCatching {
            val now = Timestamp(Date())
            val id = "loc_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val cleanTagIds = normalizeTagIds(tagIds, favorite)
            val cleanSingerKeys = normalizeSingerKeys(singerKeys)
            val song = Song(
                id = id,
                userId = OFFLINE_USER_ID,
                title = title.trim(),
                artist = artist.trim(),
                originalKey = originalKey.trim().ifEmpty { "C" },
                timeSignature = timeSignature.trim().ifEmpty { "4/4" },
                tempoBpm = tempoBpm.coerceIn(0L, 300L),
                content = content.trim(),
                preferredSemitones = preferredSemitones.coerceIn(-11L, 11L),
                spellingPreference = spellingPreference.name,
                favorite = favorite || cleanTagIds.contains(Tag.FAVORITES_ID),
                tagIds = cleanTagIds,
                singerKeys = cleanSingerKeys,
                createdAt = now,
                updatedAt = now
            )
            val updated = songsFlow.value + song
            writeSongsToDisk(updated)
            songsFlow.value = updated
            id
        }
    }

    suspend fun updateSong(
        songId: String,
        title: String,
        artist: String,
        originalKey: String,
        timeSignature: String,
        tempoBpm: Long,
        content: String,
        tagIds: List<String>? = null
    ): Result<Unit> = mutex.withLock {
        runCatching {
            val now = Timestamp(Date())
            val updated = songsFlow.value.map { song ->
                if (song.id == songId) {
                    val mergedTagIds = if (tagIds != null) {
                        normalizeTagIds(tagIds, tagIds.contains(Tag.FAVORITES_ID))
                    } else {
                        song.tagIds
                    }
                    song.copy(
                        title = title.trim(),
                        artist = artist.trim(),
                        originalKey = originalKey.trim().ifEmpty { "C" },
                        timeSignature = timeSignature.trim().ifEmpty { "4/4" },
                        tempoBpm = tempoBpm.coerceIn(0L, 300L),
                        content = content.trim(),
                        favorite = if (tagIds != null) mergedTagIds.contains(Tag.FAVORITES_ID) else song.favorite,
                        tagIds = mergedTagIds,
                        updatedAt = now
                    )
                } else {
                    song
                }
            }
            writeSongsToDisk(updated)
            songsFlow.value = updated
        }
    }

    suspend fun updateTransposition(
        songId: String,
        preferredSemitones: Long,
        spellingPreference: AccidentalSpelling
    ): Result<Unit> = mutex.withLock {
        runCatching {
            val now = Timestamp(Date())
            val updated = songsFlow.value.map { song ->
                if (song.id == songId) {
                    song.copy(
                        preferredSemitones = preferredSemitones.coerceIn(-11L, 11L),
                        spellingPreference = spellingPreference.name,
                        updatedAt = now
                    )
                } else {
                    song
                }
            }
            writeSongsToDisk(updated)
            songsFlow.value = updated
        }
    }

    suspend fun setSongTags(songId: String, tagIds: Set<String>): Result<Unit> = mutex.withLock {
        runCatching {
            val now = Timestamp(Date())
            val isFav = tagIds.contains(Tag.FAVORITES_ID)
            val cleanList = tagIds.take(Tag.MAX_TAGS_PER_SONG)
            val updated = songsFlow.value.map { song ->
                if (song.id == songId) {
                    song.copy(
                        favorite = isFav,
                        tagIds = cleanList,
                        updatedAt = now
                    )
                } else {
                    song
                }
            }
            writeSongsToDisk(updated)
            songsFlow.value = updated
        }
    }

    suspend fun setSongSingerKeys(songId: String, singerKeys: Map<String, String>): Result<Unit> = mutex.withLock {
        runCatching {
            val now = Timestamp(Date())
            val cleanMap = normalizeSingerKeys(singerKeys)
            val updated = songsFlow.value.map { song ->
                if (song.id == songId) {
                    song.copy(
                        singerKeys = cleanMap,
                        updatedAt = now
                    )
                } else {
                    song
                }
            }
            writeSongsToDisk(updated)
            songsFlow.value = updated
        }
    }

    suspend fun deleteSong(songId: String): Result<Unit> = mutex.withLock {
        runCatching {
            val updated = songsFlow.value.filterNot { it.id == songId }
            writeSongsToDisk(updated)
            songsFlow.value = updated
        }
    }

    suspend fun addTag(name: String, colorIndex: Long): Result<String> = mutex.withLock {
        runCatching {
            val cleanName = name.trim()
            require(cleanName.length in 1..Tag.MAX_NAME_LENGTH) {
                "El nombre de la etiqueta debe tener entre 1 y ${Tag.MAX_NAME_LENGTH} caracteres."
            }
            require(!cleanName.equals(Tag.FAVORITES_NAME, ignoreCase = true)) {
                "Favoritos ya existe como etiqueta especial."
            }
            require(tagsFlow.value.none { it.name.equals(cleanName, ignoreCase = true) }) {
                "Ya existe una etiqueta con ese nombre."
            }
            val now = Timestamp(Date())
            val nextOrder = (tagsFlow.value.maxOfOrNull { it.sortOrder } ?: -1L) + 1L
            val id = "tag_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            val tag = Tag(
                id = id,
                userId = OFFLINE_USER_ID,
                name = cleanName,
                colorIndex = colorIndex.coerceIn(0L, 5L),
                sortOrder = nextOrder,
                systemTag = false,
                createdAt = now,
                updatedAt = now
            )
            val updated = tagsFlow.value + tag
            writeTagsToDisk(updated)
            tagsFlow.value = updated
            id
        }
    }

    suspend fun updateTag(tagId: String, name: String, colorIndex: Long): Result<Unit> = mutex.withLock {
        runCatching {
            require(tagId != Tag.FAVORITES_ID) { "No puedes editar la etiqueta especial Favoritos." }
            val cleanName = name.trim()
            require(cleanName.length in 1..Tag.MAX_NAME_LENGTH) {
                "El nombre debe tener entre 1 y ${Tag.MAX_NAME_LENGTH} caracteres."
            }
            require(tagsFlow.value.none { it.id != tagId && it.name.equals(cleanName, ignoreCase = true) }) {
                "Ya existe otra etiqueta con ese nombre."
            }
            val now = Timestamp(Date())
            val updated = tagsFlow.value.map { tag ->
                if (tag.id == tagId) {
                    tag.copy(
                        name = cleanName,
                        colorIndex = colorIndex.coerceIn(0L, 5L),
                        updatedAt = now
                    )
                } else {
                    tag
                }
            }
            writeTagsToDisk(updated)
            tagsFlow.value = updated
        }
    }

    suspend fun reorderTags(orderedTagIds: List<String>): Result<Unit> = mutex.withLock {
        runCatching {
            val now = Timestamp(Date())
            val indexMap = orderedTagIds.withIndex().associate { (idx, id) -> id to idx.toLong() }
            val updated = tagsFlow.value.map { tag ->
                val newOrder = indexMap[tag.id]
                if (newOrder != null) tag.copy(sortOrder = newOrder, updatedAt = now) else tag
            }.sortedBy { it.sortOrder }
            writeTagsToDisk(updated)
            tagsFlow.value = updated
        }
    }

    suspend fun deleteTag(tagId: String): Result<Unit> = mutex.withLock {
        runCatching {
            require(tagId != Tag.FAVORITES_ID) { "No puedes eliminar la etiqueta especial Favoritos." }
            val updatedTags = tagsFlow.value.filterNot { it.id == tagId }
            val updatedSongs = songsFlow.value.map { song ->
                if (song.tagIds.contains(tagId)) {
                    song.copy(tagIds = song.tagIds.filterNot { it == tagId })
                } else {
                    song
                }
            }
            writeTagsToDisk(updatedTags)
            writeSongsToDisk(updatedSongs)
            tagsFlow.value = updatedTags
            songsFlow.value = updatedSongs
        }
    }

    suspend fun addEvent(
        name: String,
        dateText: String,
        notes: String,
        items: List<EventSongItem> = emptyList()
    ): Result<String> = mutex.withLock {
        runCatching {
            val cleanName = name.trim().take(WorshipEvent.MAX_NAME_LENGTH)
            require(cleanName.isNotEmpty()) { "El nombre del evento es obligatorio." }
            val now = Timestamp(Date())
            val id = "evt_${UUID.randomUUID().toString().replace("-", "").take(14)}"
            val event = WorshipEvent(
                id = id,
                userId = OFFLINE_USER_ID,
                name = cleanName,
                dateText = dateText.trim().take(WorshipEvent.MAX_DATE_LENGTH),
                notes = notes.trim().take(WorshipEvent.MAX_NOTES_LENGTH),
                items = normalizeEventItems(items),
                createdAt = now,
                updatedAt = now
            )
            val updated = eventsFlow.value + event
            writeEventsToDisk(updated)
            eventsFlow.value = updated
            id
        }
    }

    suspend fun updateEvent(
        eventId: String,
        name: String,
        dateText: String,
        notes: String
    ): Result<Unit> = mutex.withLock {
        runCatching {
            val cleanName = name.trim().take(WorshipEvent.MAX_NAME_LENGTH)
            require(cleanName.isNotEmpty()) { "El nombre del evento es obligatorio." }
            val now = Timestamp(Date())
            val updated = eventsFlow.value.map { event ->
                if (event.id == eventId) {
                    event.copy(
                        name = cleanName,
                        dateText = dateText.trim().take(WorshipEvent.MAX_DATE_LENGTH),
                        notes = notes.trim().take(WorshipEvent.MAX_NOTES_LENGTH),
                        updatedAt = now
                    )
                } else {
                    event
                }
            }
            writeEventsToDisk(updated)
            eventsFlow.value = updated
        }
    }

    suspend fun setEventItems(eventId: String, items: List<EventSongItem>): Result<Unit> = mutex.withLock {
        runCatching {
            val now = Timestamp(Date())
            val cleanItems = normalizeEventItems(items)
            val updated = eventsFlow.value.map { event ->
                if (event.id == eventId) {
                    event.copy(items = cleanItems, updatedAt = now)
                } else {
                    event
                }
            }
            writeEventsToDisk(updated)
            eventsFlow.value = updated
        }
    }

    suspend fun updateEventItemKey(
        eventId: String,
        itemId: String,
        targetKey: String,
        semitones: Long,
        spellingPreference: AccidentalSpelling,
        singerName: String? = null
    ): Result<Unit> = mutex.withLock {
        runCatching {
            val now = Timestamp(Date())
            val cleanTargetKey = targetKey.trim().ifEmpty { "C" }.take(10)
            val updated = eventsFlow.value.map { event ->
                if (event.id == eventId) {
                    val updatedItems = event.items.map { item ->
                        if (item.id == itemId) {
                            item.copy(
                                targetKey = cleanTargetKey,
                                semitones = semitones.coerceIn(-11L, 11L),
                                spellingPreference = spellingPreference.name,
                                singerName = (singerName ?: item.singerName)
                                    .trim()
                                    .take(Song.MAX_SINGER_NAME_LENGTH)
                            )
                        } else {
                            item
                        }
                    }
                    event.copy(items = updatedItems, updatedAt = now)
                } else {
                    event
                }
            }
            writeEventsToDisk(updated)
            eventsFlow.value = updated
        }
    }

    suspend fun deleteEvent(eventId: String): Result<Unit> = mutex.withLock {
        runCatching {
            val updated = eventsFlow.value.filterNot { it.id == eventId }
            writeEventsToDisk(updated)
            eventsFlow.value = updated
        }
    }

    suspend fun replaceAll(
        songs: List<Song>,
        tags: List<Tag>,
        events: List<WorshipEvent>? = null
    ): Result<Unit> = mutex.withLock {
        runCatching {
            val cleanTags = tags.filterNot { it.systemTag || it.id == Tag.FAVORITES_ID }
                .mapIndexed { idx, t ->
                    t.copy(
                        userId = OFFLINE_USER_ID,
                        sortOrder = idx.toLong()
                    )
                }
            val cleanSongs = songs.map { s ->
                s.copy(
                    userId = OFFLINE_USER_ID,
                    tagIds = normalizeTagIds(s.tagIds, s.favorite),
                    favorite = s.favorite || s.tagIds.contains(Tag.FAVORITES_ID),
                    singerKeys = normalizeSingerKeys(s.singerKeys)
                )
            }
            withContext(Dispatchers.IO) {
                val prevTagsBytes = if (tagsFile.exists()) tagsFile.readBytes() else null
                val tagsJson = serializeTags(cleanTags)
                val songsJson = serializeSongs(cleanSongs)

                val tagsTmp = File(tagsFile.parentFile, "${tagsFile.name}.tmp")
                val songsTmp = File(songsFile.parentFile, "${songsFile.name}.tmp")
                tagsTmp.writeText(tagsJson, Charsets.UTF_8)
                songsTmp.writeText(songsJson, Charsets.UTF_8)

                try {
                    if (!tagsTmp.renameTo(tagsFile)) {
                        tagsFile.writeText(tagsJson, Charsets.UTF_8)
                        tagsTmp.delete()
                    }
                    if (!songsTmp.renameTo(songsFile)) {
                        songsFile.writeText(songsJson, Charsets.UTF_8)
                        songsTmp.delete()
                    }
                } catch (e: Exception) {
                    // Roll back tagsFile to keep offline state consistent
                    if (prevTagsBytes != null) {
                        tagsFile.writeBytes(prevTagsBytes)
                    } else if (tagsFile.exists()) {
                        tagsFile.delete()
                    }
                    tagsTmp.delete()
                    songsTmp.delete()
                    throw e
                }
            }
            tagsFlow.value = cleanTags
            songsFlow.value = cleanSongs
            if (events != null) {
                val cleanEvents = events.map { ev ->
                    ev.copy(
                        userId = OFFLINE_USER_ID,
                        name = ev.name.trim().take(WorshipEvent.MAX_NAME_LENGTH),
                        dateText = ev.dateText.trim().take(WorshipEvent.MAX_DATE_LENGTH),
                        notes = ev.notes.trim().take(WorshipEvent.MAX_NOTES_LENGTH),
                        items = normalizeEventItems(ev.items)
                    )
                }
                writeEventsToDisk(cleanEvents)
                eventsFlow.value = cleanEvents
            }
        }
    }

    suspend fun clearAll() = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (songsFile.exists()) songsFile.delete()
            if (tagsFile.exists()) tagsFile.delete()
            if (eventsFile.exists()) eventsFile.delete()
        }
        songsFlow.value = emptyList()
        tagsFlow.value = emptyList()
        eventsFlow.value = emptyList()
    }

    private fun normalizeTagIds(tagIds: List<String>, favorite: Boolean): List<String> {
        val set = tagIds.filter { it.isNotBlank() }.toMutableSet()
        if (favorite) set.add(Tag.FAVORITES_ID)
        return set.take(Tag.MAX_TAGS_PER_SONG)
    }

    private fun normalizeSingerKeys(singerKeys: Map<String, String>): Map<String, String> =
        singerKeys.entries
            .map { it.key.trim().take(Song.MAX_SINGER_NAME_LENGTH) to it.value.trim().take(10) }
            .filter { it.first.isNotEmpty() && it.second.isNotEmpty() }
            .take(Song.MAX_SINGER_KEYS)
            .toMap()

    private fun readSongsFromDisk(): List<Song> {
        if (!songsFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(songsFile.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val tagArr = obj.optJSONArray("tagIds")
                    val tags = buildList {
                        if (tagArr != null) {
                            for (j in 0 until tagArr.length()) {
                                val tid = tagArr.optString(j)
                                if (tid.isNotBlank()) add(tid)
                            }
                        }
                    }
                    val singerObj = obj.optJSONObject("singerKeys")
                    val singerKeys = buildMap {
                        if (singerObj != null) {
                            val keys = singerObj.keys()
                            while (keys.hasNext()) {
                                val k = keys.next().trim()
                                val v = singerObj.optString(k).trim()
                                if (k.isNotEmpty() && v.isNotEmpty()) put(k, v)
                            }
                        }
                    }
                    val createdSec = obj.optLong("createdAtSeconds", 0L)
                    val updatedSec = obj.optLong("updatedAtSeconds", createdSec)
                    add(
                        Song(
                            id = obj.optString("id"),
                            userId = obj.optString("userId", OFFLINE_USER_ID),
                            title = obj.optString("title"),
                            artist = obj.optString("artist"),
                            originalKey = obj.optString("originalKey", "C"),
                            timeSignature = obj.optString("timeSignature", "4/4"),
                            tempoBpm = obj.optLong("tempoBpm", 0L),
                            content = obj.optString("content"),
                            preferredSemitones = obj.optLong("preferredSemitones", 0L),
                            spellingPreference = obj.optString("spellingPreference", AccidentalSpelling.AUTO.name),
                            favorite = obj.optBoolean("favorite", false),
                            tagIds = tags,
                            singerKeys = singerKeys,
                            createdAt = if (createdSec > 0L) Timestamp(createdSec, 0) else null,
                            updatedAt = if (updatedSec > 0L) Timestamp(updatedSec, 0) else null
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun serializeSongs(songs: List<Song>): String {
        val arr = JSONArray()
        songs.forEach { s ->
            val obj = JSONObject().apply {
                put("id", s.id)
                put("userId", s.userId)
                put("title", s.title)
                put("artist", s.artist)
                put("originalKey", s.originalKey)
                put("timeSignature", s.timeSignature)
                put("tempoBpm", s.tempoBpm)
                put("content", s.content)
                put("preferredSemitones", s.preferredSemitones)
                put("spellingPreference", s.spellingPreference)
                put("favorite", s.favorite)
                put("tagIds", JSONArray(s.tagIds))
                put("singerKeys", JSONObject(s.singerKeys))
                put("createdAtSeconds", s.createdAt?.seconds ?: (System.currentTimeMillis() / 1000L))
                put("updatedAtSeconds", s.updatedAt?.seconds ?: (System.currentTimeMillis() / 1000L))
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    private suspend fun writeSongsToDisk(songs: List<Song>) = withContext(Dispatchers.IO) {
        writeAtomically(songsFile, serializeSongs(songs))
    }

    private fun readTagsFromDisk(): List<Tag> {
        if (!tagsFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(tagsFile.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val id = obj.optString("id")
                    if (id.isBlank() || id == Tag.FAVORITES_ID) continue
                    add(
                        Tag(
                            id = id,
                            userId = obj.optString("userId", OFFLINE_USER_ID),
                            name = obj.optString("name"),
                            colorIndex = obj.optLong("colorIndex", 0L),
                            sortOrder = obj.optLong("sortOrder", i.toLong()),
                            systemTag = obj.optBoolean("systemTag", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun serializeTags(tags: List<Tag>): String {
        val arr = JSONArray()
        tags.forEach { t ->
            val obj = JSONObject().apply {
                put("id", t.id)
                put("userId", t.userId)
                put("name", t.name)
                put("colorIndex", t.colorIndex)
                put("sortOrder", t.sortOrder)
                put("systemTag", t.systemTag)
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    private suspend fun writeTagsToDisk(tags: List<Tag>) = withContext(Dispatchers.IO) {
        writeAtomically(tagsFile, serializeTags(tags))
    }

    private fun normalizeEventItems(items: List<EventSongItem>): List<EventSongItem> =
        items.take(WorshipEvent.MAX_ITEMS).mapIndexed { idx, item ->
            item.copy(
                id = item.id.ifBlank { "itm_${UUID.randomUUID().toString().replace("-", "").take(12)}" },
                targetKey = item.targetKey.trim().ifEmpty { "C" }.take(10),
                semitones = item.semitones.coerceIn(-11L, 11L),
                spellingPreference = item.resolvedSpelling().name,
                singerName = item.singerName.trim().take(Song.MAX_SINGER_NAME_LENGTH),
                sortOrder = idx.toLong()
            )
        }

    private fun readEventsFromDisk(): List<WorshipEvent> {
        if (!eventsFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(eventsFile.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val id = obj.optString("id")
                    if (id.isBlank()) continue
                    val itemsArr = obj.optJSONArray("items")
                    val items = buildList {
                        if (itemsArr != null) {
                            for (j in 0 until itemsArr.length()) {
                                val itObj = itemsArr.optJSONObject(j) ?: continue
                                val songId = itObj.optString("songId")
                                if (songId.isBlank()) continue
                                add(
                                    EventSongItem(
                                        id = itObj.optString("id")
                                            .ifBlank { "itm_${UUID.randomUUID().toString().replace("-", "").take(12)}" },
                                        songId = songId,
                                        targetKey = itObj.optString("targetKey", "C"),
                                        semitones = itObj.optLong("semitones", 0L).coerceIn(-11L, 11L),
                                        spellingPreference = itObj.optString(
                                            "spellingPreference",
                                            AccidentalSpelling.AUTO.name
                                        ),
                                        singerName = itObj.optString("singerName", ""),
                                        sortOrder = itObj.optLong("sortOrder", j.toLong())
                                    )
                                )
                            }
                        }
                    }
                    val createdSec = obj.optLong("createdAtSeconds", 0L)
                    val updatedSec = obj.optLong("updatedAtSeconds", createdSec)
                    add(
                        WorshipEvent(
                            id = id,
                            userId = obj.optString("userId", OFFLINE_USER_ID),
                            name = obj.optString("name"),
                            dateText = obj.optString("dateText"),
                            notes = obj.optString("notes"),
                            items = items,
                            createdAt = if (createdSec > 0L) Timestamp(createdSec, 0) else null,
                            updatedAt = if (updatedSec > 0L) Timestamp(updatedSec, 0) else null
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun serializeEvents(events: List<WorshipEvent>): String {
        val arr = JSONArray()
        events.forEach { ev ->
            val itemsArr = JSONArray()
            ev.sortedItems().forEach { item ->
                itemsArr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("songId", item.songId)
                        put("targetKey", item.targetKey)
                        put("semitones", item.semitones)
                        put("spellingPreference", item.resolvedSpelling().name)
                        put("singerName", item.singerName)
                        put("sortOrder", item.sortOrder)
                    }
                )
            }
            arr.put(
                JSONObject().apply {
                    put("id", ev.id)
                    put("userId", ev.userId)
                    put("name", ev.name)
                    put("dateText", ev.dateText)
                    put("notes", ev.notes)
                    put("items", itemsArr)
                    put("createdAtSeconds", ev.createdAt?.seconds ?: (System.currentTimeMillis() / 1000L))
                    put("updatedAtSeconds", ev.updatedAt?.seconds ?: (System.currentTimeMillis() / 1000L))
                }
            )
        }
        return arr.toString()
    }

    private suspend fun writeEventsToDisk(events: List<WorshipEvent>) = withContext(Dispatchers.IO) {
        writeAtomically(eventsFile, serializeEvents(events))
    }

    private fun writeAtomically(target: File, content: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(content, Charsets.UTF_8)
            tmp.delete()
        }
    }

    companion object {
        const val OFFLINE_USER_ID = "offline_local_user"
    }
}
