package com.example.data.model

import androidx.test.core.app.ApplicationProvider
import com.example.data.backup.BackupManager
import com.example.data.backup.BackupParseResult
import com.example.data.local.LocalRepertoireStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SingerKeysTest {

    @Test
    fun songHelpers_sortAndMatchSingerQueries() {
        val song = Song(
            id = "s1",
            title = "A dónde iré Jehová",
            originalKey = "F",
            content = "F | C |",
            singerKeys = mapOf("Carlos" to "D", "María" to "G", "Ana" to "Eb")
        )

        val sorted = song.sortedSingerKeys()
        assertEquals(listOf("Ana" to "Eb", "Carlos" to "D", "María" to "G"), sorted)

        assertTrue(song.matchesSingerQuery("maría"))
        assertTrue(song.matchesSingerQuery("eb"))
        assertFalse(song.matchesSingerQuery("pedro"))
    }

    @Test
    fun localStore_persistsAndUpdatesSingerKeysWithoutDuplicatingSong() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = LocalRepertoireStore(context)
        store.clearAll()

        val id = store.addSong(
            title = "A Dios sea la Gloria",
            artist = "",
            originalKey = "D",
            timeSignature = "4/4",
            tempoBpm = 0L,
            content = "D | G | A |",
            singerKeys = mapOf("María" to "G")
        ).getOrThrow()

        store.setSongSingerKeys(id, mapOf("María" to "G", "Carlos" to "E")).getOrThrow()

        // Re-open store to verify disk persistence
        val reloaded = LocalRepertoireStore(context)
        val songs = reloaded.observeSongs().first()
        assertEquals(1, songs.size)
        assertEquals(mapOf("María" to "G", "Carlos" to "E"), songs[0].singerKeys)
        reloaded.clearAll()
    }

    @Test
    fun backupManager_roundTripsSingerKeysAndHandlesLegacyBackups() {
        val song = Song(
            id = "s1",
            title = "A dónde iré Jehová",
            originalKey = "F",
            content = "F | Bb | C |",
            singerKeys = mapOf("María" to "G", "Carlos" to "D")
        )
        val json = BackupManager.exportToJson(listOf(song), emptyList())
        val parsed = BackupManager.parseAndValidate(json)
        assertTrue(parsed is BackupParseResult.Success)
        val restored = (parsed as BackupParseResult.Success).payload.songs.single()
        assertEquals(mapOf("María" to "G", "Carlos" to "D"), restored.singerKeys)

        val legacyJson = """
            {
              "version": 1,
              "exportedAt": "2026-01-01T00:00:00Z",
              "tags": [],
              "songs": [
                {
                  "id": "old1",
                  "title": "Canción antigua",
                  "content": "C | G | Am | F |"
                }
              ]
            }
        """.trimIndent()
        val legacyParsed = BackupManager.parseAndValidate(legacyJson)
        assertTrue(legacyParsed is BackupParseResult.Success)
        val legacySong = (legacyParsed as BackupParseResult.Success).payload.songs.single()
        assertTrue(legacySong.singerKeys.isEmpty())
    }
}
