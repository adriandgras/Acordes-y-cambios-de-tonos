package com.example.domain.chord

import com.example.data.model.SampleWorshipSong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChordTransposerTest {

    @Test
    fun `transposes worship bar notation preserving beats, slash bass, and Spanish diminished`() {
        val input = """
            *Verso 2 (quiero levantar…)*
            A | C#m| F# F#7 | Bm7 |
            F# F#7 | Bm7 | D E | A(3t) G#m |
            Dm | A  E/G#  F#m7(2t) |
            *Solo Guitarra (sube de tono)*
            A/C# | D#dis | Bm7 A/C# | Cm7 Fsus4 |
        """.trimIndent()

        // Transpose +2 semitones from A -> B
        val expectedSharp = """
            *Verso 2 (quiero levantar…)*
            B | D#m| G# G#7 | C#m7 |
            G# G#7 | C#m7 | E F# | B(3t) A#m |
            Em | B  F#/A#  G#m7(2t) |
            *Solo Guitarra (sube de tono)*
            B/D# | Fdis | C#m7 B/D# | Dm7 Gsus4 |
        """.trimIndent()

        val transposed = ChordTransposer.transposeChartText(
            content = input,
            semitones = 2,
            originalKey = "A",
            spelling = AccidentalSpelling.AUTO
        )

        assertEquals(expectedSharp, transposed)
    }

    @Test
    fun `transposes A to Bb using flats in AUTO mode`() {
        val input = "A | F#m | D | A/C# F#m | A(3t) G#m | D#dis |"
        val transposed = ChordTransposer.transposeChartText(
            content = input,
            semitones = 1,
            originalKey = "A",
            spelling = AccidentalSpelling.AUTO
        )
        assertEquals("Bb | Gm | Eb | Bb/D Gm | Bb(3t) Am | Edis |", transposed)
    }

    @Test
    fun `preserves header cues and does not corrupt Spanish words`() {
        val input = """
            *Mas El Dios de toda Gracia (a Él sea la Gloria…)*
            *Intro (Amén)*
            A | Gsus4 | D | Esus4 E |
            *(Padre solo a ti ofrezco)*
            Amén Dios Final Gloria Es En El
        """.trimIndent()

        val transposed = ChordTransposer.transposeChartText(
            content = input,
            semitones = 2,
            originalKey = "A",
            spelling = AccidentalSpelling.AUTO
        )

        assertTrue(transposed.contains("*Mas El Dios de toda Gracia (a Él sea la Gloria…)*"))
        assertTrue(transposed.contains("*Intro (Amén)*"))
        assertTrue(transposed.contains("B | Asus4 | E | F#sus4 F# |"))
        assertTrue(transposed.contains("*(Padre solo a ti ofrezco)*"))
        assertTrue(transposed.contains("Amén Dios Final Gloria Es En El"))
    }

    @Test
    fun `supports complex alterations including 6-9, m7b5, 7b9, aug, aum, maj7#11`() {
        val input = "C6/9 | Dm7(b5) | G7(b9) | Fmaj7#11 | Eaum | Am7/G(2t) |"
        val transposed = ChordTransposer.transposeChartText(
            content = input,
            semitones = 2,
            originalKey = "C",
            spelling = AccidentalSpelling.SHARP
        )
        assertEquals("D6/9 | Em7(b5) | A7(b9) | Gmaj7#11 | F#aum | Bm7/A(2t) |", transposed)
    }

    @Test
    fun `extracts metadata from pasted header line`() {
        val raw = """
            *Mas El Dios de toda Gracia / Quiero levantar mis manos (Marcos Witt). A 4/4*
            *Intro*
            A | Gsus4 | D | Esus4 E |
        """.trimIndent()

        val extracted = ChordTransposer.extractMetadataFromPaste(raw)
        assertNotNull(extracted)
        assertEquals("Mas El Dios de toda Gracia / Quiero levantar mis manos", extracted!!.title)
        assertEquals("Marcos Witt", extracted.artist)
        assertEquals("A", extracted.originalKey)
        assertEquals("4/4", extracted.timeSignature)
        assertTrue(extracted.bodyWithoutHeader.startsWith("*Intro*"))
    }

    @Test
    fun `returns null for invalid chord words`() {
        assertNull(ChordTransposer.parseChord("Dios"))
        assertNull(ChordTransposer.parseChord("Final"))
        assertNull(ChordTransposer.parseChord("Amén"))
        assertNull(ChordTransposer.parseChord("Es"))
    }

    @Test
    fun `parses full sample worship song cleanly`() {
        val lines = ChordTransposer.parseChartLines(
            content = SampleWorshipSong.CONTENT,
            semitones = 1,
            originalKey = SampleWorshipSong.ORIGINAL_KEY,
            spelling = AccidentalSpelling.AUTO
        )
        assertTrue(lines.any { it is ChartLine.SectionHeader })
        assertTrue(lines.any { it is ChartLine.LyricCue })
        assertTrue(lines.any { it is ChartLine.MeasureRow })
    }

    @Test
    fun `suggests capo shapes for Bb`() {
        val capos = ChordTransposer.suggestCapoShapes("Bb")
        // Bb with Capo 3 -> play G; Capo 1 -> play A
        assertTrue(capos.contains(1 to "A"))
        assertTrue(capos.contains(3 to "G"))
    }
}
