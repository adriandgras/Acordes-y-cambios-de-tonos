package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.backup.BackupImportPreview
import com.example.data.backup.BackupManager
import com.example.data.backup.BackupPayload
import com.example.data.backup.ImportMode
import com.example.data.local.LocalRepertoireStore
import com.example.data.model.SampleWorshipSong
import com.example.data.model.Song
import com.example.data.model.Tag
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
        tagIds: List<String> = emptyList()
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

    suspend fun toggleFavorite(song: Song): Result<Unit>

    suspend fun deleteSong(songId: String): Result<Unit>

    suspend fun importSampleSong(): Result<String>

    suspend fun addTag(name: String, colorIndex: Long): Result<String>

    suspend fun updateTag(tagId: String, name: String, colorIndex: Long): Result<Unit>

    suspend fun reorderTags(orderedTagIds: List<String>): Result<Unit>

    suspend fun deleteTag(tagId: String): Result<Unit>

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
        tagIds: List<String>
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
        tagIds = tagIds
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

    override suspend fun applyBackupImport(
        payload: BackupPayload,
        mode: ImportMode,
        currentSongs: List<Song>,
        currentTags: List<Tag>
    ): Result<BackupImportSummary> = runCatching {
        if (mode == ImportMode.REPLACE) {
            localStore.replaceAll(payload.songs, payload.tags).getOrThrow()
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
            var songsAdded = 0
            var songsSkipped = 0

            payload.songs.forEach { incoming ->
                val key = BackupManager.songDedupKey(incoming)
                if (key in existingSongKeys) {
                    songsSkipped++
                } else {
                    val mappedTags = incoming.effectiveTagIds()
                        .mapNotNull { tagIdRemap[it] ?: if (it == Tag.FAVORITES_ID) Tag.FAVORITES_ID else null }
                        .distinct()
                    localStore.addSong(
                        title = incoming.title,
                        artist = incoming.artist,
                        originalKey = incoming.originalKey,
                        timeSignature = incoming.timeSignature,
                        tempoBpm = incoming.tempoBpm,
                        content = incoming.content,
                        preferredSemitones = incoming.preferredSemitones,
                        spellingPreference = incoming.resolvedSpelling(),
                        favorite = incoming.favorite || mappedTags.contains(Tag.FAVORITES_ID),
                        tagIds = mappedTags
                    ).getOrThrow()
                    existingSongKeys.add(key)
                    songsAdded++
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
        tagIds: List<String>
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
            val batch = db.batch()
            val tagsRef = db.collection("users").document(uid).collection("tags")
            orderedTagIds.forEachIndexed { idx, id ->
                if (id != Tag.FAVORITES_ID && id.isNotBlank()) {
                    batch.update(
                        tagsRef.document(id),
                        mapOf(
                            "sortOrder" to idx.toLong().coerceIn(0L, 10000L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }
            batch.commit().await()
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
            val batch = db.batch()
            batch.delete(userRef.collection("tags").document(tagId))
            songsSnap.documents.forEach { doc ->
                val song = doc.toObject(Song::class.java) ?: return@forEach
                if (song.tagIds.contains(tagId)) {
                    val cleaned = song.tagIds.filterNot { it == tagId }
                    batch.update(
                        doc.reference,
                        mapOf(
                            "tagIds" to cleaned,
                            "favorite" to (song.favorite || cleaned.contains(Tag.FAVORITES_ID)),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }
            batch.commit().await()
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

        if (mode == ImportMode.REPLACE) {
            // Delete existing songs and custom tags first
            val existingSongs = userRef.collection("songs").get().await()
            val existingTags = userRef.collection("tags").get().await()
            existingSongs.documents.forEach { it.reference.delete().await() }
            existingTags.documents.forEach { it.reference.delete().await() }
        }

        val effectiveCurrentTags = if (mode == ImportMode.REPLACE) emptyList() else currentTags
        val effectiveCurrentSongs = if (mode == ImportMode.REPLACE) emptyList() else currentSongs

        val tagIdRemap = mutableMapOf<String, String>()
        tagIdRemap[Tag.FAVORITES_ID] = Tag.FAVORITES_ID
        val existingTagsByName = effectiveCurrentTags.associateBy { it.name.trim().lowercase() }
        var tagsAdded = 0

        payload.tags.forEachIndexed { idx, incoming ->
            val match = existingTagsByName[incoming.name.trim().lowercase()]
            if (match != null) {
                tagIdRemap[incoming.id] = match.id
            } else {
                val createdId = addTag(incoming.name, incoming.colorIndex).getOrThrow()
                tagIdRemap[incoming.id] = createdId
                tagsAdded++
            }
        }

        val existingKeys = effectiveCurrentSongs.map { BackupManager.songDedupKey(it) }.toMutableSet()
        var songsAdded = 0
        var songsSkipped = 0

        payload.songs.forEach { incoming ->
            val key = BackupManager.songDedupKey(incoming)
            if (mode == ImportMode.MERGE && key in existingKeys) {
                songsSkipped++
            } else {
                val mappedTags = incoming.effectiveTagIds()
                    .mapNotNull { tagIdRemap[it] ?: if (it == Tag.FAVORITES_ID) Tag.FAVORITES_ID else null }
                    .distinct()
                addSong(
                    title = incoming.title,
                    artist = incoming.artist,
                    originalKey = incoming.originalKey,
                    timeSignature = incoming.timeSignature,
                    tempoBpm = incoming.tempoBpm,
                    content = incoming.content,
                    preferredSemitones = incoming.preferredSemitones,
                    spellingPreference = incoming.resolvedSpelling(),
                    favorite = incoming.favorite || mappedTags.contains(Tag.FAVORITES_ID),
                    tagIds = mappedTags
                ).getOrThrow()
                existingKeys.add(key)
                songsAdded++
            }
        }

        Result.success(BackupImportSummary(songsAdded, songsSkipped, tagsAdded))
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
