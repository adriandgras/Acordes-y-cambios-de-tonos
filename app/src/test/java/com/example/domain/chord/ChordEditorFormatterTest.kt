package com.example.domain.chord

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Test

class ChordEditorFormatterTest {

    private fun snippet(label: String): ChordEditorFormatter.ToolbarSnippet =
        ChordEditorFormatter.DEFAULT_SNIPPETS.first { it.label == label }

    @Test
    fun insertsMeasureBarAtMidTextCursorWithSmartSpacing() {
        val current = TextFieldValue(
            text = "A F#m D",
            selection = TextRange(5) // right after "F#m"
        )
        val result = ChordEditorFormatter.applySnippet(current, snippet("|"))
        assertEquals("A F#m | D", result.text)
        assertEquals(TextRange(7), result.selection)
    }

    @Test
    fun insertsMeasureBarAtEndOfLineWithoutDuplicateLeadingSpace() {
        val current = TextFieldValue(
            text = "A F#m ",
            selection = TextRange(6)
        )
        val result = ChordEditorFormatter.applySnippet(current, snippet("|"))
        assertEquals("A F#m | ", result.text)
        assertEquals(TextRange(8), result.selection)
    }

    @Test
    fun insertsModifiersAttachedWithoutRogueSpaces() {
        val sharp = ChordEditorFormatter.applySnippet(
            TextFieldValue("F", TextRange(1)),
            snippet("#")
        )
        assertEquals("F#", sharp.text)

        val flat = ChordEditorFormatter.applySnippet(
            TextFieldValue("B", TextRange(1)),
            snippet("b")
        )
        assertEquals("Bb", flat.text)

        val slash = ChordEditorFormatter.applySnippet(
            TextFieldValue("A", TextRange(1)),
            snippet("/")
        )
        assertEquals("A/", slash.text)

        val beat = ChordEditorFormatter.applySnippet(
            TextFieldValue("A", TextRange(1)),
            snippet("(3t)")
        )
        assertEquals("A(3t)", beat.text)
        assertEquals(TextRange(5), beat.selection)
    }

    @Test
    fun wrapsSelectionAsSectionHeader() {
        val current = TextFieldValue(
            text = "Coro final\nD | A |",
            selection = TextRange(0, 10)
        )
        val result = ChordEditorFormatter.applySnippet(current, snippet("*Sección*"))
        assertEquals("*Coro final*\nD | A |", result.text)
    }

    @Test
    fun insertsEmptyLyricCueWithCursorInsideParentheses() {
        val current = TextFieldValue(text = "A | D |", selection = TextRange(0))
        val result = ChordEditorFormatter.applySnippet(current, snippet("*(…)*"))
        assertEquals("*()*A | D |", result.text)
        assertEquals(TextRange(2), result.selection)
    }

    @Test
    fun wrapsSelectedTextInLyricCue() {
        val current = TextFieldValue(text = "toda la gloria", selection = TextRange(0, 14))
        val result = ChordEditorFormatter.applySnippet(current, snippet("*(…)*"))
        assertEquals("*(toda la gloria)*", result.text)
        assertEquals(TextRange(result.text.length), result.selection)
    }

    @Test
    fun tidyMeasureBarsNormalizesSpacingAndPreservesHeaders() {
        val raw = """
            *Verso 1 (mas el Dios…)*
            A|F#m  |D|   Esus4  E|
            *(y me postro…)*
            |Bm  |Esus4 E|
        """.trimIndent()
        val result = ChordEditorFormatter.tidyMeasureBars(TextFieldValue(raw, TextRange(0)))
        val expected = """
            *Verso 1 (mas el Dios…)*
            A | F#m | D | Esus4 E |
            *(y me postro…)*
            | Bm | Esus4 E |
        """.trimIndent()
        assertEquals(expected, result.text)
    }
}
