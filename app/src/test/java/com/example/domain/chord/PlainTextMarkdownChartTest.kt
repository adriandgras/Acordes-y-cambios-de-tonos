package com.example.domain.chord

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlainTextMarkdownChartTest {

    // Exact content of attached file 1 (including NBSP \u00A0 characters)
    private val aDondeIre = """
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
        F | C/E${'\u00A0'}|${'\u00A0'}Dm${'\u00A0'}|${'\u00A0'}Bb${'\u00A0'}|${'\u00A0'}F${'\u00A0'}|

        [[María]]
    """.trimIndent()

    // Exact content of attached file 2 (no explicit key, NBSP \u00A0, tight bar after chord)
    private val aDiosSeaLaGloria = """
        # A Dios sea la Gloria. 4/4
        **Coro**  
        ||: D D/F# | G(3t) D/F# |
         
        Em E/G# | A(3t)${'\u00A0'}Em/G |
         
        F#${'\u00A0'}${'\u00A0'} F#/A# | Bm${'\u00A0'} E/G# |
         
        A${'\u00A0'} Asus4 A(2t)| D :||
    """.trimIndent()

    @Test
    fun extractsMarkdownMetadataWithExplicitKey() {
        val meta = ChordTransposer.extractMetadataFromPaste(aDondeIre)
        assertNotNull(meta)
        assertEquals("A dónde iré Jehová", meta!!.title)
        assertEquals("", meta.artist)
        assertEquals("F", meta.originalKey)
        assertEquals("4/4", meta.timeSignature)
        assertFalse(meta.bodyWithoutHeader.startsWith("#"))
        assertTrue(meta.bodyWithoutHeader.contains("[[María]]"))
    }

    @Test
    fun extractsMarkdownMetadataAndInfersKeyWhenMissing() {
        val meta = ChordTransposer.extractMetadataFromPaste(aDiosSeaLaGloria)
        assertNotNull(meta)
        assertEquals("A Dios sea la Gloria", meta!!.title)
        assertEquals("D", meta.originalKey)
        assertEquals("4/4", meta.timeSignature)
    }

    @Test
    fun transposesADondeIreWithoutCorruptingHeadingBoldOrWikiLinks() {
        val transposed = ChordTransposer.transposeChartText(
            content = aDondeIre,
            semitones = 2, // F -> G
            originalKey = "F",
            spelling = AccidentalSpelling.AUTO
        )
        assertTrue(transposed.contains("# A dónde iré Jehová. F 4/4"))
        assertTrue(transposed.contains("**Intro**"))
        assertTrue(transposed.contains("**Vuelve al INTRO y sigue**"))
        assertTrue(transposed.contains("[[María]]"))
        assertTrue(transposed.contains("||: G | D B/D# | Em D C(2t) | D(2t) :|| ×4"))
        assertTrue(transposed.contains("G | D/F#"))
    }

    @Test
    fun transposesADiosSeaLaGloriaWithNbspAndTightBar() {
        val transposed = ChordTransposer.transposeChartText(
            content = aDiosSeaLaGloria,
            semitones = 2, // D -> E
            originalKey = "D",
            spelling = AccidentalSpelling.AUTO
        )
        assertTrue(transposed.contains("# A Dios sea la Gloria. 4/4"))
        assertTrue(transposed.contains("||: E E/G# | A(3t) E/G# |"))
        assertTrue(transposed.contains("B\u00A0 Bsus4 B(2t)| E :||"))
    }

    @Test
    fun parsesChartLinesWithTitleRepeatBarsMultiplierAndReference() {
        val lines = ChordTransposer.parseChartLines(
            content = aDondeIre,
            semitones = 0,
            originalKey = "F",
            spelling = AccidentalSpelling.AUTO
        )
        assertTrue(lines.any { it is ChartLine.DocumentTitle && it.title == "A dónde iré Jehová. F 4/4" })
        assertTrue(lines.any { it is ChartLine.SectionHeader && it.title == "Vuelve al INTRO y sigue" })
        assertTrue(lines.any { it is ChartLine.Reference && it.label == "María" })
        val coroRow = lines.filterIsInstance<ChartLine.MeasureRow>()
            .firstOrNull { it.repeatMultiplier == "×4" }
        assertNotNull(coroRow)
        assertTrue(coroRow!!.startsWithRepeat)
        assertTrue(coroRow.endsWithRepeat)
    }

    @Test
    fun tidyMeasureBarsPreservesMarkdownSyntaxAndNormalizesNbsp() {
        val raw = """
            # A Dios sea la Gloria. 4/4
            **Coro**  
            ||:D D/F#|G(3t) D/F#|
            A${'\u00A0'} Asus4 A(2t)|D :|| ×4
            [[María]]
        """.trimIndent()
        val tidied = ChordEditorFormatter.tidyMeasureBars(TextFieldValue(raw, TextRange(0))).text
        val expected = """
            # A Dios sea la Gloria. 4/4
            **Coro**
            ||: D D/F# | G(3t) D/F# |
            A Asus4 A(2t) | D :|| ×4
            [[María]]
        """.trimIndent()
        assertEquals(expected, tidied)
    }

    @Test
    fun exportsCleanMarkdownMatchingUserFormat() {
        val meta = ChordTransposer.extractMetadataFromPaste(aDondeIre)!!
        val md = ChordTransposer.exportAsMarkdown(
            title = meta.title,
            artist = meta.artist,
            originalKey = meta.originalKey,
            timeSignature = meta.timeSignature,
            content = meta.bodyWithoutHeader,
            semitones = 2,
            spelling = AccidentalSpelling.AUTO
        )
        assertTrue(md.startsWith("# A dónde iré Jehová. G 4/4\n"))
        assertTrue(md.contains("[[María]]"))
        assertTrue(md.contains("||: G | D B/D# | Em D C(2t) | D(2t) :|| ×4"))
    }
}
