package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.backup.BackupImportPreview
import com.example.data.backup.BackupManager
import com.example.data.backup.BackupPayload
import com.example.data.backup.ImportMode
import com.example.data.local.LocalRepertoireStore
import com.example.data.model.EventSongItem
import com.example.data.model.SampleWorshipSong
import com.example.data.model.Song
import com.example.data.model.Tag
import com.example.data.model.WorshipEvent
import com.example.domain.chord.AccidentalSpelling
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

interface RepertoireRepository {
    val isOffline: Boolean

    fun observeSongs(): Flow<List<Song>>
    fun observeSong(songId: String): Flow<Song?>
    fun observeTags(): Flow<List<Tag>>
    fun observeEvents(): Flow<List<WorshipEvent>>
    fun observeEvent(eventId: String): Flow<WorshipEvent?>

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
    ): Result<String>

    suspend fun updateSong(
        songId: String,
        title: String,
        artist: String,
        originalKey: String,
        timeSignature: String,
        tempoBpm: Long,
        content: String,
        tagIds: List<String>? = null
    ): Result<Unit>

    suspend fun updateTransposition(
        songId: String,
        preferredSemitones: Long,
        spellingPreference: AccidentalSpelling
    ): Result<Unit>

    suspend fun setSongTags(songId: String, tagIds: Set<String>): Result<Unit>

    suspend fun setSongSingerKeys(songId: String, singerKeys: Map<String, String>): Result<Unit>

    suspend fun toggleFavorite(song: Song): Result<Unit>

    suspend fun deleteSong(songId: String): Result<Unit>

    suspend fun importSampleSong(): Result<String>

    suspend fun addTag(name: String, colorIndex: Long): Result<String>

    suspend fun updateTag(tagId: String, name: String, colorIndex: Long): Result<Unit>

    suspend fun reorderTags(orderedTagIds: List<String>): Result<Unit>

    suspend fun deleteTag(tagId: String): Result<Unit>

    suspend fun addEvent(
        name: String,
        dateText: String,
        notes: String,
        items: List<EventSongItem> = emptyList()
    ): Result<String>

    suspend fun updateEvent(
        eventId: String,
        name: String,
        dateText: String,
        notes: String
    ): Result<Unit>

    suspend fun setEventItems(eventId: String, items: List<EventSongItem>): Result<Unit>

    suspend fun updateEventItemKey(
        eventId: String,
        itemId: String,
        targetKey: String,
        semitones: Long,
        spellingPreference: AccidentalSpelling,
        singerName: String? = null
    ): Result<Unit>

    suspend fun deleteEvent(eventId: String): Result<Unit>

    suspend fun applyBackupImport(
        payload: BackupPayload,
        mode: ImportMode,
        currentSongs: List<Song>,
        currentTags: List<Tag>
    ): Result<BackupImportSummary>
}

data class BackupImportSummary(
    val songsAdded: Int,
    val songsSkipped: Int,
    val tagsAdded: Int
)

/**
 * Offline local implementation backed by [LocalRepertoireStore].
 */
class OfflineRepertoireRepository(
    private val localStore: LocalRepertoireStore
) : RepertoireRepository {

    override val isOffline: Boolean = true

    override fun observeSongs(): Flow<List<Song>> = localStore.observeSongs()

    override fun observeSong(songId: String): Flow<Song?> = localStore.observeSong(songId)

    override fun observeTags(): Flow<List<Tag>> = localStore.observeTags()

    override fun observeEvents(): Flow<List<WorshipEvent>> = localStore.observeEvents()

    override fun observeEvent(eventId: String): Flow<WorshipEvent?> = localStore.observeEvent(eventId)

    override suspend fun addSong(
        title: String,
        artist: String,
        originalKey: String,
        timeSignature: String,
        tempoBpm: Long,
        content: String,
        preferredSemitones: Long,
        spellingPreference: AccidentalSpelling,
        favorite: Boolean,
        tagIds: List<String>,
        singerKeys: Map<String, String>
    ): Result<String> = localStore.addSong(
        title = title,
        artist = artist,
        originalKey = originalKey,
        timeSignature = timeSignature,
        tempoBpm = tempoBpm,
        content = content,
        preferredSemitones = preferredSemitones,
        spellingPreference = spellingPreference,
        favorite = favorite,
        tagIds = tagIds,
        singerKeys = singerKeys
    )

    override suspend fun updateSong(
        songId: String,
        title: String,
        artist: String,
        originalKey: String,
        timeSignature: String,
        tempoBpm: Long,
        content: String,
        tagIds: List<String>?
    ): Result<Unit> = localStore.updateSong(
        songId = songId,
        title = title,
        artist = artist,
        originalKey = originalKey,
        timeSignature = timeSignature,
        tempoBpm = tempoBpm,
        content = content,
        tagIds = tagIds
    )

    override suspend fun updateTransposition(
        songId: String,
        preferredSemitones: Long,
        spellingPreference: AccidentalSpelling
    ): Result<Unit> = localStore.updateTransposition(songId, preferredSemitones, spellingPreference)

    override suspend fun setSongTags(songId: String, tagIds: Set<String>): Result<Unit> =
        localStore.setSongTags(songId, tagIds)

    override suspend fun setSongSingerKeys(songId: String, singerKeys: Map<String, String>): Result<Unit> =
        localStore.setSongSingerKeys(songId, singerKeys)

    override suspend fun toggleFavorite(song: Song): Result<Unit> {
        val next = song.effectiveTagIds().toMutableSet()
        if (next.contains(Tag.FAVORITES_ID)) {
            next.remove(Tag.FAVORITES_ID)
        } else {
            next.add(Tag.FAVORITES_ID)
        }
        return localStore.setSongTags(song.id, next)
    }

    override suspend fun deleteSong(songId: String): Result<Unit> = localStore.deleteSong(songId)

    override suspend fun importSampleSong(): Result<String> = localStore.addSong(
        title = SampleWorshipSong.TITLE,
        artist = SampleWorshipSong.ARTIST,
        originalKey = SampleWorshipSong.ORIGINAL_KEY,
        timeSignature = SampleWorshipSong.TIME_SIGNATURE,
        tempoBpm = SampleWorshipSong.TEMPO_BPM,
        content = SampleWorshipSong.CONTENT,
        preferredSemitones = 0L,
        spellingPreference = AccidentalSpelling.AUTO,
        favorite = true,
        tagIds = listOf(Tag.FAVORITES_ID)
    )

    override suspend fun addTag(name: String, colorIndex: Long): Result<String> =
        localStore.addTag(name, colorIndex)

    override suspend fun updateTag(tagId: String, name: String, colorIndex: Long): Result<Unit> =
        localStore.updateTag(tagId, name, colorIndex)

    override suspend fun reorderTags(orderedTagIds: List<String>): Result<Unit> =
        localStore.reorderTags(orderedTagIds)

    override suspend fun deleteTag(tagId: String): Result<Unit> =
        localStore.deleteTag(tagId)

    override suspend fun addEvent(
        name: String,
        dateText: String,
        notes: String,
        items: List<EventSongItem>
    ): Result<String> = localStore.addEvent(name, dateText, notes, items)

    override suspend fun updateEvent(
        eventId: String,
        name: String,
        dateText: String,
        notes: String
    ): Result<Unit> = localStore.updateEvent(eventId, name, dateText, notes)

    override suspend fun setEventItems(eventId: String, items: List<EventSongItem>): Result<Unit> =
        localStore.setEventItems(eventId, items)

    override suspend fun updateEventItemKey(
        eventId: String,
        itemId: String,
        targetKey: String,
        semitones: Long,
        spellingPreference: AccidentalSpelling,
        singerName: String?
    ): Result<Unit> = localStore.updateEventItemKey(
        eventId = eventId,
        itemId = itemId,
        targetKey = targetKey,
        semitones = semitones,
        spellingPreference = spellingPreference,
        singerName = singerName
    )

    override suspend fun deleteEvent(eventId: String): Result<Unit> =
        localStore.deleteEvent(eventId)

    override suspend fun applyBackupImport(
        payload: BackupPayload,
        mode: ImportMode,
        currentSongs: List<Song>,
        currentTags: List<Tag>
    ): Result<BackupImportSummary> = runCatching {
        if (mode == ImportMode.REPLACE) {
            localStore.replaceAll(payload.songs, payload.tags, payload.events).getOrThrow()
            BackupImportSummary(
                songsAdded = payload.songs.size,
                songsSkipped = 0,
                tagsAdded = payload.tags.size
            )
        } else {
            val tagIdRemap = mutableMapOf<String, String>()
            tagIdRemap[Tag.FAVORITES_ID] = Tag.FAVORITES_ID
            val existingTagsByName = currentTags.associateBy { it.name.trim().lowercase() }
            val mergedTags = currentTags.toMutableList()
            var tagsAdded = 0
            var nextSort = (currentTags.maxOfOrNull { it.sortOrder } ?: -1L) + 1L

            payload.tags.forEach { incoming ->
                val match = existingTagsByName[incoming.name.trim().lowercase()]
                if (match != null) {
                    tagIdRemap[incoming.id] = match.id
                } else {
                    val createdId = localStore.addTag(incoming.name, incoming.colorIndex).getOrThrow()
                    tagIdRemap[incoming.id] = createdId
                    mergedTags.add(incoming.copy(id = createdId, sortOrder = nextSort++))
                    tagsAdded++
                }
            }

            val existingSongKeys = currentSongs.map { BackupManager.songDedupKey(it) }.toMutableSet()
            val songIdRemap = mutableMapOf<String, String>()
            currentSongs.forEach { songIdRemap[it.id] = it.id }
            val existingSongIdByDedup = currentSongs.associate { BackupManager.songDedupKey(it) to it.id }.toMutableMap()
            var songsAdded = 0
            var songsSkipped = 0

            payload.songs.forEach { incoming ->
                val key = BackupManager.songDedupKey(incoming)
                val existingId = existingSongIdByDedup[key]
                if (key in existingSongKeys && existingId != null) {
                    songIdRemap[incoming.id] = existingId
                    songsSkipped++
                } else {
                    val mappedTags = incoming.effectiveTagIds()
                        .mapNotNull { tagIdRemap[it] ?: if (it == Tag.FAVORITES_ID) Tag.FAVORITES_ID else null }
                        .distinct()
                    val createdId = localStore.addSong(
                        title = incoming.title,
                        artist = incoming.artist,
                        originalKey = incoming.originalKey,
                        timeSignature = incoming.timeSignature,
                        tempoBpm = incoming.tempoBpm,
                        content = incoming.content,
                        preferredSemitones = incoming.preferredSemitones,
                        spellingPreference = incoming.resolvedSpelling(),
                        favorite = incoming.favorite || mappedTags.contains(Tag.FAVORITES_ID),
                        tagIds = mappedTags,
                        singerKeys = incoming.singerKeys
                    ).getOrThrow()
                    songIdRemap[incoming.id] = createdId
                    existingSongIdByDedup[key] = createdId
                    existingSongKeys.add(key)
                    songsAdded++
                }
            }

            val existingEventKeys = localStore.snapshotEvents()
                .map { "${it.name.trim().lowercase()}|${it.dateText.trim().lowercase()}" }
                .toMutableSet()
            payload.events.forEach { ev ->
                val key = "${ev.name.trim().lowercase()}|${ev.dateText.trim().lowercase()}"
                if (key !in existingEventKeys) {
                    val mappedItems = ev.sortedItems().mapNotNull { item ->
                        val mappedSongId = songIdRemap[item.songId] ?: item.songId
                        if (mappedSongId.isBlank()) null else item.copy(songId = mappedSongId)
                    }
                    localStore.addEvent(
                        name = ev.name,
                        dateText = ev.dateText,
                        notes = ev.notes,
                        items = mappedItems
                    ).getOrThrow()
                    existingEventKeys.add(key)
                }
            }

            BackupImportSummary(songsAdded, songsSkipped, tagsAdded)
        }
    }
}

/**
 * Cloud Firestore implementation scoped strictly under `/users/{uid}/songs` and `/users/{uid}/tags`.
 */
class FirestoreRepertoireRepository(
    private val db: FirebaseFirestore,
    private val currentUserId: String,
    private val auth: FirebaseAuth = Firebase.auth
) : RepertoireRepository {

    override val isOffline: Boolean = false

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        check(!uid.isNullOrBlank() && uid == currentUserId) {
            "Debes iniciar sesión con Google para sincronizar tus canciones."
        }
        return uid
    }

    override fun observeSongs(): Flow<List<Song>> {
        if (currentUserId.isBlank()) return emptyFlow()
        val path = "users/$currentUserId/songs"
        return db.collection("users").document(currentUserId).collection("songs")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    Song::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedWith(
                    compareByDescending<Song> { it.favorite || it.hasTag(Tag.FAVORITES_ID) }
                        .thenByDescending { it.updatedAt?.seconds ?: 0L }
                        .thenBy { it.title.lowercase() }
                )
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == currentUserId) {
                    handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                }
                throw error
            }
    }

    override fun observeSong(songId: String): Flow<Song?> {
        if (currentUserId.isBlank() || songId.isBlank()) return emptyFlow()
        val path = "users/$currentUserId/songs/$songId"
        return db.collection("users").document(currentUserId).collection("songs").document(songId)
            .snapshots()
            .map { snapshot ->
                if (snapshot.exists()) {
                    snapshot.toObject(
                        Song::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                } else {
                    null
                }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == currentUserId) {
                    handleFirestoreError(exceptionToLog, OperationType.GET, path)
                }
                throw error
            }
    }

    override fun observeTags(): Flow<List<Tag>> {
        if (currentUserId.isBlank()) return emptyFlow()
        val path = "users/$currentUserId/tags"
        return db.collection("users").document(currentUserId).collection("tags")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    Tag::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedWith(compareBy<Tag> { it.sortOrder }.thenBy { it.name.lowercase() })
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == currentUserId) {
                    handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                }
                throw error
            }
    }

    override fun observeEvents(): Flow<List<WorshipEvent>> {
        if (currentUserId.isBlank()) return emptyFlow()
        val path = "users/$currentUserId/events"
        return db.collection("users").document(currentUserId).collection("events")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    WorshipEvent::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedWith(
                    compareByDescending<WorshipEvent> { it.updatedAt?.seconds ?: 0L }
                        .thenBy { it.name.lowercase() }
                )
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == currentUserId) {
                    handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                }
                throw error
            }
    }

    override fun observeEvent(eventId: String): Flow<WorshipEvent?> {
        if (currentUserId.isBlank() || eventId.isBlank()) return emptyFlow()
        val path = "users/$currentUserId/events/$eventId"
        return db.collection("users").document(currentUserId).collection("events").document(eventId)
            .snapshots()
            .map { snapshot ->
                if (snapshot.exists()) {
                    snapshot.toObject(
                        WorshipEvent::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                } else {
                    null
                }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == currentUserId) {
                    handleFirestoreError(exceptionToLog, OperationType.GET, path)
                }
                throw error
            }
    }

    override suspend fun addSong(
        title: String,
        artist: String,
        originalKey: String,
        timeSignature: String,
        tempoBpm: Long,
        content: String,
        preferredSemitones: Long,
        spellingPreference: AccidentalSpelling,
        favorite: Boolean,
        tagIds: List<String>,
        singerKeys: Map<String, String>
    ): Result<String> {
        var docPath = "users/$currentUserId/songs"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim()
            val cleanArtist = artist.trim()
            val cleanKey = originalKey.trim().ifEmpty { "C" }
            val cleanTimeSig = timeSignature.trim().ifEmpty { "4/4" }
            val cleanContent = content.trim()
            val boundedTempo = tempoBpm.coerceIn(0L, 300L)
            val boundedSemi = preferredSemitones.coerceIn(-11L, 11L)
            val tagSet = tagIds.filter { it.isNotBlank() }.toMutableSet()
            if (favorite) tagSet.add(Tag.FAVORITES_ID)
            val cleanTags = tagSet.take(Tag.MAX_TAGS_PER_SONG)
            val cleanSingerKeys = singerKeys.entries
                .map { it.key.trim().take(Song.MAX_SINGER_NAME_LENGTH) to it.value.trim().take(10) }
                .filter { it.first.isNotEmpty() && it.second.isNotEmpty() }
                .take(Song.MAX_SINGER_KEYS)
                .toMap()

            require(cleanTitle.length in 1..150) { "El título debe tener entre 1 y 150 caracteres." }
            require(cleanArtist.length <= 120) { "El artista no puede superar los 120 caracteres." }
            require(cleanKey.length in 1..10) { "La tonalidad original debe tener entre 1 y 10 caracteres." }
            require(cleanTimeSig.length in 1..12) { "El compás debe tener entre 1 y 12 caracteres." }
            require(cleanContent.length in 1..25000) { "Los acordes deben tener entre 1 y 25000 caracteres." }

            val docRef = db.collection("users").document(uid).collection("songs").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "title" to cleanTitle,
                "artist" to cleanArtist,
                "originalKey" to cleanKey,
                "timeSignature" to cleanTimeSig,
                "tempoBpm" to boundedTempo,
                "content" to cleanContent,
                "preferredSemitones" to boundedSemi,
                "spellingPreference" to spellingPreference.name,
                "favorite" to (favorite || cleanTags.contains(Tag.FAVORITES_ID)),
                "tagIds" to cleanTags,
                "singerKeys" to cleanSingerKeys,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun updateSong(
        songId: String,
        title: String,
        artist: String,
        originalKey: String,
        timeSignature: String,
        tempoBpm: Long,
        content: String,
        tagIds: List<String>?
    ): Result<Unit> {
        var docPath = "users/$currentUserId/songs/$songId"
        return try {
            val uid = requireUserId()
            require(songId.isNotBlank()) { "El ID de la canción es inválido." }
            val cleanTitle = title.trim()
            val cleanArtist = artist.trim()
            val cleanKey = originalKey.trim().ifEmpty { "C" }
            val cleanTimeSig = timeSignature.trim().ifEmpty { "4/4" }
            val cleanContent = content.trim()
            val boundedTempo = tempoBpm.coerceIn(0L, 300L)

            require(cleanTitle.length in 1..150) { "El título debe tener entre 1 y 150 caracteres." }
            require(cleanArtist.length <= 120) { "El artista no puede superar los 120 caracteres." }
            require(cleanKey.length in 1..10) { "La tonalidad original debe tener entre 1 y 10 caracteres." }
            require(cleanTimeSig.length in 1..12) { "El compás debe tener entre 1 y 12 caracteres." }
            require(cleanContent.length in 1..25000) { "Los acordes deben tener entre 1 y 25000 caracteres." }

            val updates = mutableMapOf<String, Any>(
                "title" to cleanTitle,
                "artist" to cleanArtist,
                "originalKey" to cleanKey,
                "timeSignature" to cleanTimeSig,
                "tempoBpm" to boundedTempo,
                "content" to cleanContent,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (tagIds != null) {
                val cleanTags = tagIds.filter { it.isNotBlank() }.distinct().take(Tag.MAX_TAGS_PER_SONG)
                updates["tagIds"] = cleanTags
                updates["favorite"] = cleanTags.contains(Tag.FAVORITES_ID)
            }
            val docRef = db.collection("users").document(uid).collection("songs").document(songId)
            docPath = docRef.path
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun updateTransposition(
        songId: String,
        preferredSemitones: Long,
        spellingPreference: AccidentalSpelling
    ): Result<Unit> {
        var docPath = "users/$currentUserId/songs/$songId"
        return try {
            val uid = requireUserId()
            require(songId.isNotBlank()) { "El ID de la canción es inválido." }
            val boundedSemi = preferredSemitones.coerceIn(-11L, 11L)
            val docRef = db.collection("users").document(uid).collection("songs").document(songId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "preferredSemitones" to boundedSemi,
                    "spellingPreference" to spellingPreference.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun setSongTags(songId: String, tagIds: Set<String>): Result<Unit> {
        var docPath = "users/$currentUserId/songs/$songId"
        return try {
            val uid = requireUserId()
            require(songId.isNotBlank()) { "El ID de la canción es inválido." }
            val cleanTags = tagIds.filter { it.isNotBlank() }.take(Tag.MAX_TAGS_PER_SONG)
            val isFav = cleanTags.contains(Tag.FAVORITES_ID)
            val docRef = db.collection("users").document(uid).collection("songs").document(songId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "favorite" to isFav,
                    "tagIds" to cleanTags,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun setSongSingerKeys(songId: String, singerKeys: Map<String, String>): Result<Unit> {
        var docPath = "users/$currentUserId/songs/$songId"
        return try {
            val uid = requireUserId()
            require(songId.isNotBlank()) { "El ID de la canción es inválido." }
            val cleanMap = singerKeys.entries
                .map { it.key.trim().take(Song.MAX_SINGER_NAME_LENGTH) to it.value.trim().take(10) }
                .filter { it.first.isNotEmpty() && it.second.isNotEmpty() }
                .take(Song.MAX_SINGER_KEYS)
                .toMap()
            val docRef = db.collection("users").document(uid).collection("songs").document(songId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "singerKeys" to cleanMap,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun toggleFavorite(song: Song): Result<Unit> {
        val next = song.effectiveTagIds().toMutableSet()
        if (next.contains(Tag.FAVORITES_ID)) next.remove(Tag.FAVORITES_ID)
        else next.add(Tag.FAVORITES_ID)
        return setSongTags(song.id, next)
    }

    override suspend fun deleteSong(songId: String): Result<Unit> {
        var docPath = "users/$currentUserId/songs/$songId"
        return try {
            val uid = requireUserId()
            require(songId.isNotBlank()) { "El ID de la canción es inválido." }
            val docRef = db.collection("users").document(uid).collection("songs").document(songId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun importSampleSong(): Result<String> = addSong(
        title = SampleWorshipSong.TITLE,
        artist = SampleWorshipSong.ARTIST,
        originalKey = SampleWorshipSong.ORIGINAL_KEY,
        timeSignature = SampleWorshipSong.TIME_SIGNATURE,
        tempoBpm = SampleWorshipSong.TEMPO_BPM,
        content = SampleWorshipSong.CONTENT,
        preferredSemitones = 0L,
        spellingPreference = AccidentalSpelling.AUTO,
        favorite = true,
        tagIds = listOf(Tag.FAVORITES_ID)
    )

    override suspend fun addTag(name: String, colorIndex: Long): Result<String> {
        var docPath = "users/$currentUserId/tags"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim()
            require(cleanName.length in 1..Tag.MAX_NAME_LENGTH) {
                "El nombre debe tener entre 1 y ${Tag.MAX_NAME_LENGTH} caracteres."
            }
            require(!cleanName.equals(Tag.FAVORITES_NAME, ignoreCase = true)) {
                "Favoritos ya existe como etiqueta especial."
            }
            val existingSnap = db.collection("users").document(uid).collection("tags").get().await()
            val existingTags = existingSnap.toObjects(Tag::class.java)
            require(existingTags.none { it.name.equals(cleanName, ignoreCase = true) }) {
                "Ya existe una etiqueta con ese nombre."
            }
            val nextOrder = ((existingTags.maxOfOrNull { it.sortOrder } ?: -1L) + 1L).coerceIn(0L, 10000L)
            val docRef = db.collection("users").document(uid).collection("tags").document()
            docPath = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "name" to cleanName,
                    "colorIndex" to colorIndex.coerceIn(0L, 5L),
                    "sortOrder" to nextOrder,
                    "systemTag" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun updateTag(tagId: String, name: String, colorIndex: Long): Result<Unit> {
        var docPath = "users/$currentUserId/tags/$tagId"
        return try {
            val uid = requireUserId()
            require(tagId != Tag.FAVORITES_ID && tagId.isNotBlank()) { "Etiqueta inválida." }
            val cleanName = name.trim()
            require(cleanName.length in 1..Tag.MAX_NAME_LENGTH) {
                "El nombre debe tener entre 1 y ${Tag.MAX_NAME_LENGTH} caracteres."
            }
            val docRef = db.collection("users").document(uid).collection("tags").document(tagId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "name" to cleanName,
                    "colorIndex" to colorIndex.coerceIn(0L, 5L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun reorderTags(orderedTagIds: List<String>): Result<Unit> {
        return try {
            val uid = requireUserId()
            val tagsRef = db.collection("users").document(uid).collection("tags")
            val validOps = orderedTagIds.mapIndexedNotNull { idx, id ->
                if (id != Tag.FAVORITES_ID && id.isNotBlank()) {
                    tagsRef.document(id) to mapOf(
                        "sortOrder" to idx.toLong().coerceIn(0L, 10000L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                } else {
                    null
                }
            }
            FirestoreBatchUtils.executeInBatches(
                operations = validOps,
                createBatch = { db.batch() },
                applyOp = { batch, (ref, updates) -> batch.update(ref, updates) },
                commitBatch = { batch -> batch.commit().await() }
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$currentUserId/tags")
            Result.failure(e)
        }
    }

    override suspend fun deleteTag(tagId: String): Result<Unit> {
        var docPath = "users/$currentUserId/tags/$tagId"
        return try {
            val uid = requireUserId()
            require(tagId != Tag.FAVORITES_ID && tagId.isNotBlank()) {
                "No puedes eliminar la etiqueta especial Favoritos."
            }
            val userRef = db.collection("users").document(uid)
            val songsSnap = userRef.collection("songs").get().await()

            // Remove tagId from every affected song FIRST in safe chunks (<= 450 ops/batch).
            // Only delete the tag document LAST so retries are safe and never leave orphaned tagIds.
            val songUpdates = songsSnap.documents.mapNotNull { doc ->
                val song = doc.toObject(Song::class.java) ?: return@mapNotNull null
                if (song.tagIds.contains(tagId)) {
                    val cleaned = song.tagIds.filterNot { it == tagId }
                    doc.reference to mapOf(
                        "tagIds" to cleaned,
                        "favorite" to (song.favorite || cleaned.contains(Tag.FAVORITES_ID)),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                } else {
                    null
                }
            }
            FirestoreBatchUtils.executeInBatches(
                operations = songUpdates,
                createBatch = { db.batch() },
                applyOp = { batch, (ref, updates) -> batch.update(ref, updates) },
                commitBatch = { batch -> batch.commit().await() }
            )
            userRef.collection("tags").document(tagId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun addEvent(
        name: String,
        dateText: String,
        notes: String,
        items: List<EventSongItem>
    ): Result<String> {
        var docPath = "users/$currentUserId/events"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(WorshipEvent.MAX_NAME_LENGTH)
            val cleanDate = dateText.trim().take(WorshipEvent.MAX_DATE_LENGTH)
            val cleanNotes = notes.trim().take(WorshipEvent.MAX_NOTES_LENGTH)
            require(cleanName.isNotEmpty()) { "El nombre del evento es obligatorio." }
            val cleanItems = items.take(WorshipEvent.MAX_ITEMS).mapIndexed { idx, item ->
                item.copy(sortOrder = idx.toLong()).toFirestoreMap()
            }
            val docRef = db.collection("users").document(uid).collection("events").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "name" to cleanName,
                "dateText" to cleanDate,
                "notes" to cleanNotes,
                "items" to cleanItems,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun updateEvent(
        eventId: String,
        name: String,
        dateText: String,
        notes: String
    ): Result<Unit> {
        var docPath = "users/$currentUserId/events/$eventId"
        return try {
            val uid = requireUserId()
            require(eventId.isNotBlank()) { "Evento inválido." }
            val cleanName = name.trim().take(WorshipEvent.MAX_NAME_LENGTH)
            require(cleanName.isNotEmpty()) { "El nombre del evento es obligatorio." }
            val docRef = db.collection("users").document(uid).collection("events").document(eventId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "name" to cleanName,
                    "dateText" to dateText.trim().take(WorshipEvent.MAX_DATE_LENGTH),
                    "notes" to notes.trim().take(WorshipEvent.MAX_NOTES_LENGTH),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun setEventItems(eventId: String, items: List<EventSongItem>): Result<Unit> {
        var docPath = "users/$currentUserId/events/$eventId"
        return try {
            val uid = requireUserId()
            require(eventId.isNotBlank()) { "Evento inválido." }
            val cleanItems = items.take(WorshipEvent.MAX_ITEMS).mapIndexed { idx, item ->
                item.copy(sortOrder = idx.toLong()).toFirestoreMap()
            }
            val docRef = db.collection("users").document(uid).collection("events").document(eventId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "items" to cleanItems,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun updateEventItemKey(
        eventId: String,
        itemId: String,
        targetKey: String,
        semitones: Long,
        spellingPreference: AccidentalSpelling,
        singerName: String?
    ): Result<Unit> {
        var docPath = "users/$currentUserId/events/$eventId"
        return try {
            val uid = requireUserId()
            require(eventId.isNotBlank() && itemId.isNotBlank()) { "Datos del evento inválidos." }
            val docRef = db.collection("users").document(uid).collection("events").document(eventId)
            docPath = docRef.path
            val cleanTargetKey = targetKey.trim().ifEmpty { "C" }.take(10)
            db.runTransaction { tx ->
                val snap = tx.get(docRef)
                val event = snap.toObject(WorshipEvent::class.java)
                    ?: throw IllegalStateException("El evento no existe.")
                val updatedItems = event.sortedItems().mapIndexed { idx, item ->
                    val nextItem = if (item.id == itemId) {
                        item.copy(
                            targetKey = cleanTargetKey,
                            semitones = semitones.coerceIn(-11L, 11L),
                            spellingPreference = spellingPreference.name,
                            singerName = (singerName ?: item.singerName)
                                .trim()
                                .take(Song.MAX_SINGER_NAME_LENGTH),
                            sortOrder = idx.toLong()
                        )
                    } else {
                        item.copy(sortOrder = idx.toLong())
                    }
                    nextItem.toFirestoreMap()
                }
                tx.update(
                    docRef,
                    mapOf(
                        "items" to updatedItems,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun deleteEvent(eventId: String): Result<Unit> {
        var docPath = "users/$currentUserId/events/$eventId"
        return try {
            val uid = requireUserId()
            require(eventId.isNotBlank()) { "Evento inválido." }
            val docRef = db.collection("users").document(uid).collection("events").document(eventId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun applyBackupImport(
        payload: BackupPayload,
        mode: ImportMode,
        currentSongs: List<Song>,
        currentTags: List<Tag>
    ): Result<BackupImportSummary> = try {
        val uid = requireUserId()
        val userRef = db.collection("users").document(uid)
        val tagsCol = userRef.collection("tags")
        val songsCol = userRef.collection("songs")

        // Snapshot existing references before any mutation (only needed for REPLACE cleanup)
        val oldSongRefs = if (mode == ImportMode.REPLACE) {
            songsCol.get().await().documents.map { it.reference }
        } else {
            emptyList()
        }
        val oldTagRefs = if (mode == ImportMode.REPLACE) {
            tagsCol.get().await().documents.map { it.reference }
        } else {
            emptyList()
        }

        val effectiveCurrentTags = if (mode == ImportMode.REPLACE) emptyList() else currentTags
        val effectiveCurrentSongs = if (mode == ImportMode.REPLACE) emptyList() else currentSongs

        // 1. Prepare all new tags and songs in memory (fresh document IDs avoid collisions)
        val tagIdRemap = mutableMapOf<String, String>()
        tagIdRemap[Tag.FAVORITES_ID] = Tag.FAVORITES_ID
        val existingTagsByName = effectiveCurrentTags.associateBy { it.name.trim().lowercase() }
        var nextSort = if (mode == ImportMode.REPLACE) {
            0L
        } else {
            (effectiveCurrentTags.maxOfOrNull { it.sortOrder } ?: -1L) + 1L
        }

        val newTagWrites = mutableListOf<Pair<com.google.firebase.firestore.DocumentReference, Map<String, Any>>>()
        val seenNewTagNames = mutableSetOf<String>()
        payload.tags.forEach { incoming ->
            val cleanName = incoming.name.trim()
            if (cleanName.isEmpty() || cleanName.equals(Tag.FAVORITES_NAME, ignoreCase = true)) return@forEach
            val key = cleanName.lowercase()
            val match = existingTagsByName[key]
            if (match != null) {
                tagIdRemap[incoming.id] = match.id
            } else if (seenNewTagNames.add(key)) {
                val newRef = tagsCol.document()
                tagIdRemap[incoming.id] = newRef.id
                newTagWrites.add(
                    newRef to mapOf(
                        "userId" to uid,
                        "name" to cleanName.take(Tag.MAX_NAME_LENGTH),
                        "colorIndex" to incoming.colorIndex.coerceIn(0L, 5L),
                        "sortOrder" to (nextSort++).coerceIn(0L, 10000L),
                        "systemTag" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
        }

        val eventsCol = userRef.collection("events")
        val oldEventRefs = if (mode == ImportMode.REPLACE) {
            eventsCol.get().await().documents.map { it.reference }
        } else {
            emptyList()
        }

        val existingSongKeys = effectiveCurrentSongs.map { BackupManager.songDedupKey(it) }.toMutableSet()
        val songIdRemap = mutableMapOf<String, String>()
        effectiveCurrentSongs.forEach { songIdRemap[it.id] = it.id }
        val existingSongIdByDedup = effectiveCurrentSongs.associate { BackupManager.songDedupKey(it) to it.id }.toMutableMap()
        val newSongWrites = mutableListOf<Pair<com.google.firebase.firestore.DocumentReference, Map<String, Any>>>()
        var songsSkipped = 0
        payload.songs.forEach { incoming ->
            val dedupKey = BackupManager.songDedupKey(incoming)
            val existingId = existingSongIdByDedup[dedupKey]
            if (mode == ImportMode.MERGE && dedupKey in existingSongKeys && existingId != null) {
                songIdRemap[incoming.id] = existingId
                songsSkipped++
            } else {
                val mappedTags = incoming.effectiveTagIds()
                    .mapNotNull { tagIdRemap[it] ?: if (it == Tag.FAVORITES_ID) Tag.FAVORITES_ID else null }
                    .distinct()
                    .take(Tag.MAX_TAGS_PER_SONG)
                val cleanTitle = incoming.title.trim()
                val cleanContent = incoming.content.trim()
                require(cleanTitle.length in 1..150) { "Título inválido en copia de seguridad: \"$cleanTitle\"." }
                require(cleanContent.length in 1..25000) { "Acordes vacíos o extensos en \"$cleanTitle\"." }

                val newRef = songsCol.document()
                songIdRemap[incoming.id] = newRef.id
                existingSongIdByDedup[dedupKey] = newRef.id
                newSongWrites.add(
                    newRef to mapOf(
                        "userId" to uid,
                        "title" to cleanTitle,
                        "artist" to incoming.artist.trim().take(120),
                        "originalKey" to incoming.originalKey.trim().ifEmpty { "C" }.take(10),
                        "timeSignature" to incoming.timeSignature.trim().ifEmpty { "4/4" }.take(12),
                        "tempoBpm" to incoming.tempoBpm.coerceIn(0L, 300L),
                        "content" to cleanContent,
                        "preferredSemitones" to incoming.preferredSemitones.coerceIn(-11L, 11L),
                        "spellingPreference" to incoming.resolvedSpelling().name,
                        "favorite" to (incoming.favorite || mappedTags.contains(Tag.FAVORITES_ID)),
                        "tagIds" to mappedTags,
                        "singerKeys" to incoming.singerKeys.entries
                            .map { it.key.trim().take(Song.MAX_SINGER_NAME_LENGTH) to it.value.trim().take(10) }
                            .filter { it.first.isNotEmpty() && it.second.isNotEmpty() }
                            .take(Song.MAX_SINGER_KEYS)
                            .toMap(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                existingSongKeys.add(dedupKey)
            }
        }

        val existingEventKeys = if (mode == ImportMode.MERGE && payload.events.isNotEmpty()) {
            eventsCol.get().await().toObjects(WorshipEvent::class.java)
                .map { "${it.name.trim().lowercase()}|${it.dateText.trim().lowercase()}" }
                .toMutableSet()
        } else {
            mutableSetOf()
        }
        val newEventWrites = mutableListOf<Pair<com.google.firebase.firestore.DocumentReference, Map<String, Any>>>()
        payload.events.forEach { ev ->
            val cleanName = ev.name.trim().take(WorshipEvent.MAX_NAME_LENGTH)
            if (cleanName.isEmpty()) return@forEach
            val key = "${cleanName.lowercase()}|${ev.dateText.trim().lowercase()}"
            if (mode == ImportMode.MERGE && key in existingEventKeys) return@forEach
            val mappedItems = ev.sortedItems().take(WorshipEvent.MAX_ITEMS).mapIndexed { idx, item ->
                item.copy(
                    songId = songIdRemap[item.songId] ?: item.songId,
                    sortOrder = idx.toLong()
                ).toFirestoreMap()
            }
            val newRef = eventsCol.document()
            newEventWrites.add(
                newRef to mapOf(
                    "userId" to uid,
                    "name" to cleanName,
                    "dateText" to ev.dateText.trim().take(WorshipEvent.MAX_DATE_LENGTH),
                    "notes" to ev.notes.trim().take(WorshipEvent.MAX_NOTES_LENGTH),
                    "items" to mappedItems,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            existingEventKeys.add(key)
        }

        // 2. Write-new-first with rollback cleanup so old data is NEVER destroyed before new data lands
        val createdRefs = mutableListOf<com.google.firebase.firestore.DocumentReference>()
        try {
            FirestoreBatchUtils.executeInBatches(
                operations = newTagWrites,
                createBatch = { db.batch() },
                applyOp = { batch, (ref, data) ->
                    batch.set(ref, data)
                },
                commitBatch = { batch ->
                    batch.commit().await()
                }
            )
            createdRefs.addAll(newTagWrites.map { it.first })

            FirestoreBatchUtils.executeInBatches(
                operations = newSongWrites,
                createBatch = { db.batch() },
                applyOp = { batch, (ref, data) ->
                    batch.set(ref, data)
                },
                commitBatch = { batch ->
                    batch.commit().await()
                }
            )
            createdRefs.addAll(newSongWrites.map { it.first })

            if (newEventWrites.isNotEmpty()) {
                FirestoreBatchUtils.executeInBatches(
                    operations = newEventWrites,
                    createBatch = { db.batch() },
                    applyOp = { batch, (ref, data) -> batch.set(ref, data) },
                    commitBatch = { batch -> batch.commit().await() }
                )
                createdRefs.addAll(newEventWrites.map { it.first })
            }
        } catch (writeError: Exception) {
            // Best-effort rollback of any newly written docs; original data remains intact
            val rollbackRefs = (newEventWrites.map { it.first } + newSongWrites.map { it.first } + newTagWrites.map { it.first })
            runCatching {
                FirestoreBatchUtils.executeInBatches(
                    operations = rollbackRefs,
                    createBatch = { db.batch() },
                    applyOp = { batch, ref -> batch.delete(ref) },
                    commitBatch = { batch -> batch.commit().await() }
                )
            }
            throw IllegalStateException(
                "No se completó la importación. Tus datos anteriores se conservaron intactos.",
                writeError
            )
        }

        // 3. Only after ALL new tags, songs & events are written, remove old docs in safe chunks (REPLACE mode)
        if (mode == ImportMode.REPLACE) {
            try {
                val allOldRefs = oldSongRefs + oldTagRefs + oldEventRefs
                FirestoreBatchUtils.executeInBatches(
                    operations = allOldRefs,
                    createBatch = { db.batch() },
                    applyOp = { batch, ref -> batch.delete(ref) },
                    commitBatch = { batch -> batch.commit().await() }
                )
            } catch (cleanupError: Exception) {
                throw IllegalStateException(
                    "Las nuevas canciones se guardaron, pero falló la limpieza de datos anteriores. Puedes reintentar o eliminar duplicados.",
                    cleanupError
                )
            }
        }

        Result.success(
            BackupImportSummary(
                songsAdded = newSongWrites.size,
                songsSkipped = songsSkipped,
                tagsAdded = newTagWrites.size
            )
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "users/$currentUserId")
        Result.failure(e)
    }

    companion object {
        fun create(context: Context, userId: String): FirestoreRepertoireRepository {
            val db = FirebaseFirestore.getInstance(
                context.applicationContext.getString(R.string.firestore_database_id)
            )
            return FirestoreRepertoireRepository(db = db, currentUserId = userId)
        }
    }
}
