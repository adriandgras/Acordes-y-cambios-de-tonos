package com.example.data.backup

import com.example.data.model.Song
import com.example.data.model.Tag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlainTextLibraryIOTest {

    private val aDiosSeaLaGloriaMd = """
        # A Dios sea la Gloria. 4/4
        **Coro**  
        ||: D D/F# | G(3t) D/F# |
         
        Em E/G# | A(3t) Em/G |
         
        F#   F#/A# | Bm  E/G# |
         
        A  Asus4 A(2t)| D :||
    """.trimIndent()

    private val aDondeIreJehovaMd = """
        # A dónde iré Jehová. F 4/4
        **Intro**  
        F | C/E A | Dm C Bb F/A |
         
        Gm Gm/Bb |
         
        **Verso**  
        ||: F | Bb | C Bb | Am A | Dm | G |
         
        Bb F/A Gm(2t) | C(2t) Bb/D C/E :||
         
        **Coro**  
        ||: F | C A/C# | Dm C Bb(2t) | C(2t) :|| ×4
         
        **Vuelve al INTRO y sigue**
         
        **Coda**  
        F | C/E | Dm | Bb | F |

        [[María]]
    """.trimIndent()

    @Test
    fun parseSingleSongs_matchesAttachedMarkdownExamples() {
        val first = PlainTextLibraryIO.parsePlainTextSongs(
            rawText = aDiosSeaLaGloriaMd,
            fallbackTitle = "A Dios sea la Gloria. 4-4.md"
        )
        assertEquals(1, first.size)
        assertEquals("A Dios sea la Gloria", first[0].title)
        assertEquals("D", first[0].originalKey)
        assertEquals("4/4", first[0].timeSignature)
        assertTrue(first[0].content.contains("||: D D/F# | G(3t) D/F# |"))
        assertTrue(first[0].content.contains("A  Asus4 A(2t)| D :||") || first[0].content.contains("Asus4 A(2t)| D :||"))
        assertTrue(!first[0].content.contains('\u00A0'))

        val second = PlainTextLibraryIO.parsePlainTextSongs(
            rawText = aDondeIreJehovaMd,
            fallbackTitle = "A dónde iré Jehová. F 4-4.md"
        )
        assertEquals(1, second.size)
        assertEquals("A dónde iré Jehová", second[0].title)
        assertEquals("F", second[0].originalKey)
        assertEquals("4/4", second[0].timeSignature)
        assertTrue(second[0].content.contains("||: F | C A/C# | Dm C Bb(2t) | C(2t) :|| ×4"))
        assertTrue(second[0].content.contains("[[María]]"))
        assertTrue(!second[0].content.contains('\u00A0'))
    }

    @Test
    fun parseMultiSongBundle_splitsByHorizontalRuleAndByHeadings() {
        val combinedHr = "$aDiosSeaLaGloriaMd\n\n---\n\n$aDondeIreJehovaMd"
        val parsedHr = PlainTextLibraryIO.parsePlainTextSongs(combinedHr, folderTagName = "Domingo")
        assertEquals(2, parsedHr.size)
        assertEquals("A Dios sea la Gloria", parsedHr[0].title)
        assertEquals("Domingo", parsedHr[0].folderTagName)
        assertEquals("A dónde iré Jehová", parsedHr[1].title)
        assertEquals("Domingo", parsedHr[1].folderTagName)

        val combinedHeadings = "$aDiosSeaLaGloriaMd\n\n$aDondeIreJehovaMd"
        val parsedHeadings = PlainTextLibraryIO.parsePlainTextSongs(combinedHeadings)
        assertEquals(2, parsedHeadings.size)
        assertEquals("A Dios sea la Gloria", parsedHeadings[0].title)
        assertEquals("A dónde iré Jehová", parsedHeadings[1].title)
    }

    @Test
    fun exportSongsToMarkdownBundle_roundTripsCleanly() {
        val songs = listOf(
            Song(
                id = "s1",
                title = "A Dios sea la Gloria",
                originalKey = "D",
                timeSignature = "4/4",
                content = "**Coro**\n||: D D/F# | G(3t) D/F# |",
                preferredSemitones = 2L // D -> E
            ),
            Song(
                id = "s2",
                title = "A dónde iré Jehová",
                originalKey = "F",
                timeSignature = "4/4",
                content = "**Coro**\n||: F | C A/C# | Dm C Bb(2t) | C(2t) :|| ×4",
                preferredSemitones = 0L
            )
        )

        val bundle = PlainTextLibraryIO.exportSongsToMarkdownBundle(songs)
        assertTrue(bundle.contains("\n\n---\n\n"))
        assertTrue(bundle.contains("# A Dios sea la Gloria. E 4/4"))
        assertTrue(bundle.contains("# A dónde iré Jehová. F 4/4"))

        val reParsed = PlainTextLibraryIO.parsePlainTextSongs(bundle)
        assertEquals(2, reParsed.size)
        assertEquals("E", reParsed[0].originalKey)
        assertEquals("F", reParsed[1].originalKey)
        assertTrue(reParsed[0].content.contains("||: E E/G# | A(3t) E/G# |"))
        assertTrue(reParsed[1].content.contains("×4"))
    }

    @Test
    fun exportAndImportLibraryZip_preservesFoldersAndUnfiledSongs() {
        val sundayTag = Tag(id = "tag_domingo", name = "Domingo", colorIndex = 1L, systemTag = false)
        val songs = listOf(
            Song(
                id = "s1",
                title = "A Dios sea la Gloria",
                originalKey = "D",
                timeSignature = "4/4",
                content = "**Coro**\n||: D D/F# | G(3t) D/F# |",
                favorite = true,
                tagIds = listOf("tag_domingo")
            ),
            Song(
                id = "s2",
                title = "A dónde iré Jehová",
                originalKey = "F",
                timeSignature = "4/4",
                content = "**Intro**\nF | C/E A | Dm C Bb F/A |",
                favorite = false,
                tagIds = emptyList()
            )
        )

        val zipBytes = PlainTextLibraryIO.exportLibraryToZipBytes(songs, listOf(sundayTag))
        assertTrue(zipBytes.isNotEmpty())

        val imported = PlainTextLibraryIO.parseSongsFromZipBytes(zipBytes)
        // Song 1 appears in both Favoritos and Domingo; Song 2 appears in Sin carpeta -> folderTagName = null
        assertEquals(3, imported.size)

        val gloryEntries = imported.filter { it.title == "A Dios sea la Gloria" }
        assertEquals(2, gloryEntries.size)
        val folderNames = gloryEntries.mapNotNull { it.folderTagName }.toSet()
        assertTrue(folderNames.contains("Favoritos"))
        assertTrue(folderNames.contains("Domingo"))

        val jehovaEntry = imported.firstOrNull { it.title == "A dónde iré Jehová" }
        assertNotNull(jehovaEntry)
        assertNull(jehovaEntry!!.folderTagName)
        assertEquals("F", jehovaEntry.originalKey)
    }

    @Test
    fun parsePlainTextSongs_emptyInputReturnsEmptyList() {
        assertTrue(PlainTextLibraryIO.parsePlainTextSongs("   \n\t  ").isEmpty())
    }
}
