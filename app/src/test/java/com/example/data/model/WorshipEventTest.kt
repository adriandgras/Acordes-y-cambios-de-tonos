package com.example.data.model

import androidx.test.core.app.ApplicationProvider
import com.example.data.backup.BackupManager
import com.example.data.backup.BackupParseResult
import com.example.data.backup.BackupPayload
import com.example.data.backup.ImportMode
import com.example.data.local.LocalRepertoireStore
import com.example.data.repository.BackupImportSummary
import com.example.data.repository.RepertoireRepository
import com.example.domain.chord.AccidentalSpelling
import com.example.domain.chord.ChordTransposer
import com.example.ui.detail.EventKeyOverride
import com.example.ui.detail.SongDetailViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WorshipEventTest {

    @Test
    fun eventItemSemitoneDistanceStaysAnchoredToTargetKey() {
        val item = EventSongItem(
            id = "itm_1",
            songId = "song_1",
            targetKey = "G",
            semitones = 5L,
            spellingPreference = AccidentalSpelling.AUTO.name
        )
        // Original D -> G is +5 semitones
        assertEquals(5, item.computeSemitonesFrom("D"))
        // Original E -> G is +3 semitones
        assertEquals(3, item.computeSemitonesFrom("E"))
        // Original C -> G is -5 semitones (shortest distance in -6..6)
        assertEquals(-5, ChordTransposer.semitoneDistance("C", "G"))
    }

    @Test
    fun localStoreIsolatesEventKeysFromSongbookInBothDirections() = runBlocking {
        val store = LocalRepertoireStore(ApplicationProvider.getApplicationContext())
        store.clearAll()

        val songId = store.addSong(
            title = "Cuán Grande Es Él",
            artist = "Himno",
            originalKey = "D",
            timeSignature = "4/4",
            tempoBpm = 72L,
            content = "| D | G | A | D |",
            preferredSemitones = 0L,
            spellingPreference = AccidentalSpelling.AUTO
        ).getOrThrow()

        val eventId = store.addEvent(
            name = "Culto Domingo",
            dateText = "Domingo 5 ene",
            notes = "Con coro",
            items = listOf(
                EventSongItem(
                    id = "itm_abc",
                    songId = songId,
                    targetKey = "G",
                    semitones = 5L,
                    spellingPreference = AccidentalSpelling.AUTO.name,
                    singerName = "Ana",
                    sortOrder = 0L
                )
            )
        ).getOrThrow()

        // 1. Change songbook transposition -> event slot MUST remain in G (+5)
        store.updateTransposition(songId, preferredSemitones = -2L, spellingPreference = AccidentalSpelling.FLAT).getOrThrow()
        val eventAfterSongChange = store.snapshotEvents().first { it.id == eventId }
        assertEquals("G", eventAfterSongChange.items.first().targetKey)
        assertEquals(5L, eventAfterSongChange.items.first().semitones)

        // 2. Change event item key -> songbook MUST remain at -2 / FLAT
        store.updateEventItemKey(
            eventId = eventId,
            itemId = "itm_abc",
            targetKey = "A",
            semitones = 7L,
            spellingPreference = AccidentalSpelling.SHARP,
            singerName = "Luis"
        ).getOrThrow()
        val songAfterEventChange = store.snapshotSongs().first { it.id == songId }
        assertEquals(-2L, songAfterEventChange.preferredSemitones)
        assertEquals(AccidentalSpelling.FLAT.name, songAfterEventChange.spellingPreference)

        val updatedEvent = store.snapshotEvents().first { it.id == eventId }
        assertEquals("A", updatedEvent.items.first().targetKey)
        assertEquals("Luis", updatedEvent.items.first().singerName)
    }

    @Test
    fun songDetailViewModelInEventModeNeverWritesSongbookTransposition() = runBlocking {
        val repo = RecordingEventRepository()
        val song = Song(
            id = "s1",
            title = "Bondad de Dios",
            originalKey = "A",
            content = "| A | D | E | A |",
            preferredSemitones = 2L, // B in songbook
            spellingPreference = AccidentalSpelling.SHARP.name
        )
        val vm = SongDetailViewModel(
            repository = repo,
            songId = song.id,
            eventOverride = EventKeyOverride(
                eventId = "evt_1",
                eventName = "Vigilia",
                itemId = "itm_1",
                initialTargetKey = "G",
                initialSemitones = -2L,
                initialSpelling = AccidentalSpelling.AUTO,
                initialSingerName = "María"
            ),
            debounceMillis = 0L,
            flushScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )

        vm.syncInitialTransposition(song)
        // Must start at G (-2 from A), ignoring songbook's +2 (B)
        assertEquals(-2, vm.semitones.value)

        vm.setTargetKey("A", "F", singerName = "Pedro")
        vm.flushPendingTransposition()

        // Wait briefly for flushScope if needed (Unconfined runs immediately)
        assertEquals(0, repo.songbookTranspositionCalls)
        assertEquals(1, repo.eventKeyWrites.size)
        val write = repo.eventKeyWrites.first()
        assertEquals("evt_1", write.eventId)
        assertEquals("itm_1", write.itemId)
        assertEquals("F", write.targetKey)
        assertEquals("Pedro", write.singerName)
    }

    @Test
    fun backupRoundTripsEventsAndAcceptsLegacyV1WithoutEvents() {
        val song = Song(
            id = "s1",
            title = "Test",
            originalKey = "C",
            content = "| C | F | G | C |"
        )
        val event = WorshipEvent(
            id = "evt_1",
            name = "Culto Especial",
            dateText = "Sábado",
            notes = "Ensayo 5pm",
            items = listOf(
                EventSongItem(
                    id = "itm_1",
                    songId = "s1",
                    targetKey = "Eb",
                    semitones = 3L,
                    spellingPreference = AccidentalSpelling.FLAT.name,
                    singerName = "Carla",
                    sortOrder = 0L
                )
            )
        )

        val jsonWithEvents = BackupManager.exportToJson(listOf(song), emptyList(), listOf(event))
        val parsedWithEvents = BackupManager.parseAndValidate(jsonWithEvents)
        assertTrue(parsedWithEvents is BackupParseResult.Success)
        val payload = (parsedWithEvents as BackupParseResult.Success).payload
        assertEquals(1, payload.events.size)
        assertEquals("Culto Especial", payload.events.first().name)
        assertEquals("Eb", payload.events.first().items.first().targetKey)
        assertEquals("Carla", payload.events.first().items.first().singerName)

        // Legacy v1 without events field still validates cleanly
        val legacyJson = BackupManager.exportToJson(listOf(song), emptyList())
        val parsedLegacy = BackupManager.parseAndValidate(legacyJson)
        assertTrue(parsedLegacy is BackupParseResult.Success)
        assertTrue((parsedLegacy as BackupParseResult.Success).payload.events.isEmpty())
    }

    private data class EventKeyWrite(
        val eventId: String,
        val itemId: String,
        val targetKey: String,
        val semitones: Long,
        val spelling: AccidentalSpelling,
        val singerName: String?
    )

    private class RecordingEventRepository : RepertoireRepository {
        override val isOffline: Boolean = true
        var songbookTranspositionCalls = 0
        val eventKeyWrites = mutableListOf<EventKeyWrite>()

        override fun observeSongs(): Flow<List<Song>> = MutableStateFlow(emptyList())
        override fun observeSong(songId: String): Flow<Song?> = MutableStateFlow(null)
        override fun observeTags(): Flow<List<Tag>> = MutableStateFlow(emptyList())
        override fun observeEvents(): Flow<List<WorshipEvent>> = MutableStateFlow(emptyList())
        override fun observeEvent(eventId: String): Flow<WorshipEvent?> = MutableStateFlow(null)

        override suspend fun addSong(
            title: String, artist: String, originalKey: String, timeSignature: String,
            tempoBpm: Long, content: String, preferredSemitones: Long,
            spellingPreference: AccidentalSpelling, favorite: Boolean,
            tagIds: List<String>, singerKeys: Map<String, String>
        ): Result<String> = Result.success("s")

        override suspend fun updateSong(
            songId: String, title: String, artist: String, originalKey: String,
            timeSignature: String, tempoBpm: Long, content: String, tagIds: List<String>?
        ): Result<Unit> = Result.success(Unit)

        override suspend fun updateTransposition(
            songId: String,
            preferredSemitones: Long,
            spellingPreference: AccidentalSpelling
        ): Result<Unit> {
            songbookTranspositionCalls++
            return Result.success(Unit)
        }

        override suspend fun setSongTags(songId: String, tagIds: Set<String>): Result<Unit> = Result.success(Unit)
        override suspend fun setSongSingerKeys(songId: String, singerKeys: Map<String, String>): Result<Unit> = Result.success(Unit)
        override suspend fun toggleFavorite(song: Song): Result<Unit> = Result.success(Unit)
        override suspend fun deleteSong(songId: String): Result<Unit> = Result.success(Unit)
        override suspend fun importSampleSong(): Result<String> = Result.success("sample")
        override suspend fun addTag(name: String, colorIndex: Long): Result<String> = Result.success("t")
        override suspend fun updateTag(tagId: String, name: String, colorIndex: Long): Result<Unit> = Result.success(Unit)
        override suspend fun reorderTags(orderedTagIds: List<String>): Result<Unit> = Result.success(Unit)
        override suspend fun deleteTag(tagId: String): Result<Unit> = Result.success(Unit)
        override suspend fun addEvent(name: String, dateText: String, notes: String, items: List<EventSongItem>): Result<String> = Result.success("e")
        override suspend fun updateEvent(eventId: String, name: String, dateText: String, notes: String): Result<Unit> = Result.success(Unit)
        override suspend fun setEventItems(eventId: String, items: List<EventSongItem>): Result<Unit> = Result.success(Unit)

        override suspend fun updateEventItemKey(
            eventId: String,
            itemId: String,
            targetKey: String,
            semitones: Long,
            spellingPreference: AccidentalSpelling,
            singerName: String?
        ): Result<Unit> {
            eventKeyWrites.add(
                EventKeyWrite(eventId, itemId, targetKey, semitones, spellingPreference, singerName)
            )
            return Result.success(Unit)
        }

        override suspend fun deleteEvent(eventId: String): Result<Unit> = Result.success(Unit)

        override suspend fun applyBackupImport(
            payload: BackupPayload,
            mode: ImportMode,
            currentSongs: List<Song>,
            currentTags: List<Tag>
        ): Result<BackupImportSummary> = Result.success(BackupImportSummary(0, 0, 0))
    }
}
