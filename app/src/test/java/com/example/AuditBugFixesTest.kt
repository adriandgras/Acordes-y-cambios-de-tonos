package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.data.backup.BackupPayload
import com.example.data.backup.ImportMode
import com.example.data.local.LocalRepertoireStore
import com.example.data.model.EventSongItem
import com.example.data.model.Song
import com.example.data.model.Tag
import com.example.data.model.WorshipEvent
import com.example.data.repository.BackupImportSummary
import com.example.data.repository.FirestoreBatchUtils
import com.example.data.repository.OfflineMigrationCoordinator
import com.example.data.repository.OfflineMigrationResult
import com.example.data.repository.RepertoireRepository
import com.example.domain.chord.AccidentalSpelling
import com.example.ui.detail.SongDetailViewModel
import com.example.ui.editor.SongEditorViewModel
import com.example.ui.quick.QuickTransposeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuditBugFixesTest {

    // ---- 2.2: Quick Transpose -> Editor authoritative key ----

    @Test
    fun quickTransposeHandoffPreservesEffectiveKeyOverStaleLegacyHeader() {
        val raw = "*Mi Canción (Autor). A 4/4*\nA | F#m | D | E |"
        val quick = QuickTransposeState.fromPastedText(raw).withSemitoneStep(2) // A -> B
        val (transposed, effectiveKey) = quick.toEditorDraft()

        assertEquals("B", effectiveKey)
        assertTrue(transposed.contains("B | G#m | E | F# |"))

        val repo = FakeRepertoireRepository()
        val editorVm = SongEditorViewModel(
            repository = repo,
            editingSongId = null,
            initialContent = transposed,
            initialKey = effectiveKey,
            initialKeyIsAuthoritative = true
        )

        assertEquals("B", editorVm.uiState.value.originalKey)
        assertEquals("Mi Canción", editorVm.uiState.value.title)
        assertEquals("Autor", editorVm.uiState.value.artist)
        assertEquals("4/4", editorVm.uiState.value.timeSignature)
        assertTrue(editorVm.uiState.value.content.contains("B | G#m | E | F# |"))
    }

    @Test
    fun quickTransposeHandoffPreservesEffectiveKeyOverStaleMarkdownHeader() {
        val raw = "# A dónde iré Jehová. F 4/4\n**Coro**\n||: F | C | Dm | Bb :||"
        val quick = QuickTransposeState.fromPastedText(raw).withSemitoneStep(2) // F -> G
        val (transposed, effectiveKey) = quick.toEditorDraft()

        assertEquals("G", effectiveKey)
        val editorVm = SongEditorViewModel(
            repository = FakeRepertoireRepository(),
            initialContent = transposed,
            initialKey = effectiveKey,
            initialKeyIsAuthoritative = true
        )
        assertEquals("G", editorVm.uiState.value.originalKey)
        assertTrue(editorVm.uiState.value.content.contains("||: G | D | Em | C :||"))
    }

    @Test
    fun quickTransposeHandlesMultipleKeyChangesMinorAndNoHeader() {
        // C -> Bb
        val cToBb = QuickTransposeState.fromPastedText("*Test. C 4/4*\nC | F | G |")
            .withTargetKey("Bb")
        assertEquals("Bb", cToBb.currentKey)
        assertTrue(cToBb.transposedText.contains("Bb | Eb | F |"))

        // F#m -> G#m
        val minor = QuickTransposeState.fromPastedText("*Menor. F#m 4/4*\nF#m | D | E |")
            .withSemitoneStep(2)
        assertEquals("G#m", minor.currentKey)

        // 0 semitones
        val zero = QuickTransposeState.fromPastedText("*Igual. D 4/4*\nD | G | A |")
        assertEquals("D", zero.currentKey)

        // Missing header infers key from first chord
        val noHeader = QuickTransposeState.fromPastedText("E | A | B |")
        assertEquals("E", noHeader.sourceKey)

        // Unrecognized header falls back safely to first chord
        val weirdHeader = QuickTransposeState.fromPastedText("Canto especial sin formato\nG | C | D |")
        assertEquals("G", weirdHeader.sourceKey)

        // Repeated changes before save
        val repeated = QuickTransposeState.fromPastedText("*Song. A 4/4*\nA | D |")
            .withSemitoneStep(2)
            .withSemitoneStep(1)
            .withSemitoneStep(-1)
        assertEquals("B", repeated.currentKey)
    }

    // ---- 2.7: Quick Transpose Clear resets everything ----

    @Test
    fun quickTransposeClearAndPasteResetAllDerivedState() {
        val afterFirst = QuickTransposeState.fromPastedText("*Song. D 4/4*\nD | G | A |")
            .withSemitoneStep(3)
            .withSpelling(AccidentalSpelling.FLAT)
        assertEquals("F", afterFirst.currentKey)

        val cleared = QuickTransposeState.reset()
        assertEquals("", cleared.rawInput)
        assertEquals(QuickTransposeState.DEFAULT_KEY, cleared.sourceKey)
        assertEquals(0, cleared.semitones)
        assertEquals(AccidentalSpelling.AUTO, cleared.spelling)

        // Pasting a new song without header must NOT inherit D, +3, or FLAT
        val nextPasted = QuickTransposeState.fromPastedText("G | C | D |")
        assertEquals("G", nextPasted.sourceKey)
        assertEquals(0, nextPasted.semitones)
        assertEquals(AccidentalSpelling.AUTO, nextPasted.spelling)

        // Repeated clears stay clean
        assertEquals(cleared, QuickTransposeState.reset())
    }

    // ---- 2.4: Firestore batch chunking (> 500 ops) ----

    @Test
    fun batchUtilsChunksOver500OperationsAndStopsOnFailure() = runTest {
        val ops = (1..1200).toList()
        val committedSizes = mutableListOf<Int>()

        val batches = FirestoreBatchUtils.executeInBatches(
            operations = ops,
            batchLimit = FirestoreBatchUtils.SAFE_BATCH_LIMIT,
            createBatch = { mutableListOf<Int>() },
            applyOp = { batch, item -> batch.add(item) },
            commitBatch = { batch -> committedSizes.add(batch.size) }
        )

        assertEquals(3, batches)
        assertEquals(listOf(450, 450, 300), committedSizes)
        assertTrue(committedSizes.all { it <= 500 })

        // Verify failure on chunk #2 aborts before chunk #3
        val executedChunks = mutableListOf<Int>()
        var threw = false
        try {
            FirestoreBatchUtils.executeInBatches(
                operations = ops,
                createBatch = { mutableListOf<Int>() },
                applyOp = { batch, item -> batch.add(item) },
                commitBatch = { batch ->
                    executedChunks.add(batch.size)
                    if (executedChunks.size == 2) throw RuntimeException("network_drop")
                }
            )
        } catch (e: RuntimeException) {
            threw = e.message == "network_drop"
        }
        assertTrue(threw)
        assertEquals(2, executedChunks.size)
    }

    // ---- 2.5: SongDetailViewModel flush & error visibility ----

    @Test
    fun songDetailFlushesPendingTranspositionImmediatelyOnExit() = runTest {
        val repo = FakeRepertoireRepository()
        val flushDispatcher = UnconfinedTestDispatcher(testScheduler)
        val vm = SongDetailViewModel(
            repository = repo,
            songId = "s1",
            debounceMillis = 10_000L, // Very long debounce
            flushScope = CoroutineScope(SupervisorJob() + flushDispatcher)
        )
        vm.syncInitialTransposition(
            Song(id = "s1", title = "Test", originalKey = "C", content = "C | F |", preferredSemitones = 0L)
        )

        vm.stepSemitones(1)
        vm.stepSemitones(1) // final = +2
        assertEquals(0, repo.transpositionWrites.size)

        vm.flushPendingTransposition()
        advanceUntilIdle()

        assertEquals(1, repo.transpositionWrites.size)
        assertEquals(2L, repo.transpositionWrites.single().first)

        // Calling flush again without further changes must NOT write redundantly
        vm.flushPendingTransposition()
        assertEquals(1, repo.transpositionWrites.size)
    }

    @Test
    fun songDetailExposesSaveFailureAndRetriesSuccessfully() = runTest {
        val repo = FakeRepertoireRepository().apply { failNextTransposition = true }
        val vm = SongDetailViewModel(
            repository = repo,
            songId = "s1",
            debounceMillis = 0L,
            flushScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        )
        vm.syncInitialTransposition(
            Song(id = "s1", title = "Test", originalKey = "C", content = "C | F |", preferredSemitones = 0L)
        )

        vm.stepSemitones(3)
        advanceUntilIdle()
        assertNotNull(vm.transpositionSaveError.value)

        // Retry succeeds
        repo.failNextTransposition = false
        vm.retrySaveTransposition()
        advanceUntilIdle()
        assertNull(vm.transpositionSaveError.value)
        assertEquals(3L, repo.transpositionWrites.last().first)
    }

    // ---- 2.6: Offline-to-cloud migration error handling ----

    @Test
    fun migrationPreservesLocalDataWhenCloudReadFailsOrImportFails() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val localStore = LocalRepertoireStore(context)
        localStore.clearAll()
        localStore.addSong(
            title = "Local Song",
            artist = "Team",
            originalKey = "G",
            timeSignature = "4/4",
            tempoBpm = 0L,
            content = "G | C | D |"
        ).getOrThrow()

        // 1. Cloud read failure (e.g. offline/permissions)
        val failingReadRepo = FakeRepertoireRepository(observeSongsError = RuntimeException("permission_denied"))
        val readResult = OfflineMigrationCoordinator.migrate(localStore, failingReadRepo)
        assertTrue(readResult is OfflineMigrationResult.Error)
        assertTrue(localStore.hasLocalData())

        // 2. Cloud import failure
        val failingImportRepo = FakeRepertoireRepository(failImport = true)
        val importResult = OfflineMigrationCoordinator.migrate(localStore, failingImportRepo)
        assertTrue(importResult is OfflineMigrationResult.Error)
        assertTrue(localStore.hasLocalData())

        // 3. Success clears local store only after confirmed import
        val okRepo = FakeRepertoireRepository()
        val okResult = OfflineMigrationCoordinator.migrate(localStore, okRepo)
        assertTrue(okResult is OfflineMigrationResult.Success)
        assertEquals(1, (okResult as OfflineMigrationResult.Success).summary.songsAdded)
        assertTrue(!localStore.hasLocalData())

        // 4. Subsequent migration reports NothingToMigrate
        val emptyResult = OfflineMigrationCoordinator.migrate(localStore, okRepo)
        assertTrue(emptyResult is OfflineMigrationResult.NothingToMigrate)
    }

    private class FakeRepertoireRepository(
        private val observeSongsError: Throwable? = null,
        private val failImport: Boolean = false
    ) : RepertoireRepository {
        override val isOffline: Boolean = false
        var failNextTransposition: Boolean = false
        val transpositionWrites = mutableListOf<Pair<Long, AccidentalSpelling>>()
        private val songs = MutableStateFlow<List<Song>>(emptyList())
        private val tags = MutableStateFlow<List<Tag>>(emptyList())

        override fun observeSongs(): Flow<List<Song>> = if (observeSongsError != null) {
            flow { throw observeSongsError }
        } else {
            songs
        }

        override fun observeSong(songId: String): Flow<Song?> = MutableStateFlow(null)
        override fun observeTags(): Flow<List<Tag>> = tags
        override fun observeEvents(): Flow<List<WorshipEvent>> = MutableStateFlow(emptyList())
        override fun observeEvent(eventId: String): Flow<WorshipEvent?> = MutableStateFlow(null)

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
        ): Result<String> = Result.success("fake_id")

        override suspend fun updateSong(
            songId: String,
            title: String,
            artist: String,
            originalKey: String,
            timeSignature: String,
            tempoBpm: Long,
            content: String,
            tagIds: List<String>?
        ): Result<Unit> = Result.success(Unit)

        override suspend fun updateTransposition(
            songId: String,
            preferredSemitones: Long,
            spellingPreference: AccidentalSpelling
        ): Result<Unit> {
            return if (failNextTransposition) {
                Result.failure(RuntimeException("Error de red al guardar tono"))
            } else {
                transpositionWrites.add(preferredSemitones to spellingPreference)
                Result.success(Unit)
            }
        }

        override suspend fun setSongTags(songId: String, tagIds: Set<String>): Result<Unit> = Result.success(Unit)
        override suspend fun setSongSingerKeys(songId: String, singerKeys: Map<String, String>): Result<Unit> = Result.success(Unit)
        override suspend fun toggleFavorite(song: Song): Result<Unit> = Result.success(Unit)
        override suspend fun deleteSong(songId: String): Result<Unit> = Result.success(Unit)
        override suspend fun importSampleSong(): Result<String> = Result.success("sample_id")
        override suspend fun addTag(name: String, colorIndex: Long): Result<String> = Result.success("tag_id")
        override suspend fun updateTag(tagId: String, name: String, colorIndex: Long): Result<Unit> = Result.success(Unit)
        override suspend fun reorderTags(orderedTagIds: List<String>): Result<Unit> = Result.success(Unit)
        override suspend fun deleteTag(tagId: String): Result<Unit> = Result.success(Unit)
        override suspend fun addEvent(
            name: String,
            dateText: String,
            notes: String,
            items: List<EventSongItem>
        ): Result<String> = Result.success("evt_id")
        override suspend fun updateEvent(
            eventId: String,
            name: String,
            dateText: String,
            notes: String
        ): Result<Unit> = Result.success(Unit)
        override suspend fun setEventItems(eventId: String, items: List<EventSongItem>): Result<Unit> =
            Result.success(Unit)
        override suspend fun updateEventItemKey(
            eventId: String,
            itemId: String,
            targetKey: String,
            semitones: Long,
            spellingPreference: AccidentalSpelling,
            singerName: String?
        ): Result<Unit> = Result.success(Unit)
        override suspend fun deleteEvent(eventId: String): Result<Unit> = Result.success(Unit)

        override suspend fun applyBackupImport(
            payload: BackupPayload,
            mode: ImportMode,
            currentSongs: List<Song>,
            currentTags: List<Tag>
        ): Result<BackupImportSummary> {
            return if (failImport) {
                Result.failure(RuntimeException("Fallo simulado al migrar"))
            } else {
                Result.success(BackupImportSummary(payload.songs.size, 0, payload.tags.size))
            }
        }
    }
}
