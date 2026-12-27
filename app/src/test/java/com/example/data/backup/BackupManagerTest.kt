package com.example.data.backup

import com.example.data.model.Song
import com.example.data.model.Tag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupManagerTest {

    @Test
    fun suggestedFilenameUsesIsoDateFormat() {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.DECEMBER, 25, 12, 0, 0)
        }
        val name = BackupManager.suggestedFilename(cal.time)
        assertTrue(name.matches(Regex("""backup-\d{4}-\d{2}-\d{2}\.json""")))
    }

    @Test
    fun exportAndImportRoundTripPreservesSongsTagsAndLegacyFavorite() {
        val tag = Tag(id = "t1", name = "Domingo", colorIndex = 1L, sortOrder = 0L)
        val song = Song(
            id = "s1",
            title = "Sublime Gracia",
            artist = "Tradicional",
            originalKey = "G",
            timeSignature = "3/4",
            tempoBpm = 68L,
            content = "*Verso 1*\nG | C | G | D |",
            preferredSemitones = 2L,
            favorite = true,
            tagIds = listOf("t1")
        )

        val json = BackupManager.exportToJson(listOf(song), listOf(tag))
        val parsed = BackupManager.parseAndValidate(json)
        assertTrue("Expected valid backup parse, got: $parsed", parsed is BackupParseResult.Success)
        val payload = (parsed as BackupParseResult.Success).payload
        assertEquals(BackupManager.CURRENT_VERSION, payload.version)
        assertEquals(1, payload.tags.size)
        assertEquals("Domingo", payload.tags.first().name)
        assertEquals(1, payload.songs.size)
        val imported = payload.songs.first()
        assertEquals("Sublime Gracia", imported.title)
        assertTrue(imported.favorite)
        assertTrue(imported.hasTag(Tag.FAVORITES_ID))
        assertTrue(imported.hasTag("t1"))
    }

    @Test
    fun rejectsInvalidJsonAndIncompatibleVersion() {
        val badJson = BackupManager.parseAndValidate("{not valid json")
        assertTrue(badJson is BackupParseResult.Error)

        val missingVersion = BackupManager.parseAndValidate("""{"songs":[]}""")
        assertTrue(missingVersion is BackupParseResult.Error)

        val wrongVersion = BackupManager.parseAndValidate("""{"version":99,"songs":[]}""")
        assertTrue(wrongVersion is BackupParseResult.Error)
        assertTrue((wrongVersion as BackupParseResult.Error).messageEs.contains("99"))

        val emptyFile = BackupManager.parseAndValidate("   ")
        assertTrue(emptyFile is BackupParseResult.Error)
    }

    @Test
    fun buildPreviewDetectsNewAndDuplicateSongsAndTags() {
        val existingTags = listOf(
            Tag.favoritesVirtualTag(),
            Tag(id = "e1", name = "Domingo", colorIndex = 0L)
        )
        val existingSongs = listOf(
            Song(id = "es1", title = "Cuán Grande Es Él", artist = "Hino", content = "C | F |")
        )
        val incomingPayload = BackupPayload(
            version = 1,
            exportedAt = "2026-12-25T00:00:00Z",
            tags = listOf(
                Tag(id = "i1", name = "domingo", colorIndex = 1L),
                Tag(id = "i2", name = "Adoración", colorIndex = 3L)
            ),
            songs = listOf(
                Song(id = "is1", title = "cuán grande es él ", artist = "HINO", content = "C | F |"),
                Song(id = "is2", title = "Nueva Canción", artist = "Grupo", content = "D | G |")
            )
        )

        val preview = BackupManager.buildPreview(incomingPayload, existingSongs, existingTags)
        assertEquals(1, preview.newSongsCount)
        assertEquals(1, preview.duplicateSongsCount)
        assertEquals(1, preview.newTagsCount)
        assertEquals(1, preview.duplicateTagsCount)
    }

    @Test
    fun legacyFavoriteSongMapsToFavoritesSystemTag() {
        val legacySong = Song(
            id = "legacy1",
            title = "Legacy",
            content = "A | D |",
            favorite = true,
            tagIds = emptyList()
        )
        assertTrue(legacySong.effectiveTagIds().contains(Tag.FAVORITES_ID))
        assertTrue(legacySong.hasTag(Tag.FAVORITES_ID))
    }
}
