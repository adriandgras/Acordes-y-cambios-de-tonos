package com.example.ui.quick

import com.example.domain.chord.AccidentalSpelling
import com.example.domain.chord.ChordTransposer

/**
 * Pure immutable state for the Quick Transposer screen.
 * Explicitly separates [sourceKey] (original/detected key of the pasted text)
 * from [currentKey] (the transposed key matching the output chords).
 */
data class QuickTransposeState(
    val rawInput: String = "",
    val sourceKey: String = DEFAULT_KEY,
    val semitones: Int = 0,
    val spelling: AccidentalSpelling = AccidentalSpelling.AUTO
) {
    val currentKey: String
        get() = ChordTransposer.transposeKeyName(sourceKey, semitones, spelling)

    val transposedText: String
        get() = ChordTransposer.transposeChartText(
            content = rawInput,
            semitones = semitones,
            originalKey = sourceKey,
            spelling = spelling
        )

    companion object {
        const val DEFAULT_KEY = "A"

        fun reset(): QuickTransposeState = QuickTransposeState()

        fun fromPastedText(text: String): QuickTransposeState {
            val detected = ChordTransposer.extractMetadataFromPaste(text)?.originalKey
                ?: ChordTransposer.inferKeyFromFirstChord(text)
                ?: DEFAULT_KEY
            return QuickTransposeState(
                rawInput = text,
                sourceKey = detected,
                semitones = 0,
                spelling = AccidentalSpelling.AUTO
            )
        }

        fun fromSample(content: String, originalKey: String): QuickTransposeState =
            QuickTransposeState(
                rawInput = content,
                sourceKey = originalKey,
                semitones = 0,
                spelling = AccidentalSpelling.AUTO
            )
    }

    fun withEditedText(newText: String): QuickTransposeState {
        val detected = ChordTransposer.extractMetadataFromPaste(newText)?.originalKey
        return if (detected != null) {
            copy(rawInput = newText, sourceKey = detected)
        } else {
            copy(rawInput = newText)
        }
    }

    fun withSemitoneStep(delta: Int): QuickTransposeState {
        val next = (semitones + delta).let { raw ->
            when {
                raw > 11 -> raw - 12
                raw < -11 -> raw + 12
                else -> raw
            }
        }
        return copy(semitones = next)
    }

    fun withTargetKey(targetKey: String): QuickTransposeState {
        val origMatch = Regex("""^([A-G][#♯b♭]{0,2})""").find(sourceKey.trim())?.groupValues?.get(1)
        val origSemi = origMatch?.let { ChordTransposer.parseNoteToSemitone(it.take(1), it.drop(1)) } ?: 9
        val targetSemi = ChordTransposer.parseNoteToSemitone(targetKey.take(1), targetKey.drop(1)) ?: 9
        var diff = ChordTransposer.normalizeMod12(targetSemi - origSemi)
        if (diff > 6) diff -= 12
        return copy(semitones = diff)
    }

    fun withSpelling(newSpelling: AccidentalSpelling): QuickTransposeState =
        copy(spelling = newSpelling)

    fun withResetTransposition(): QuickTransposeState =
        copy(semitones = 0, spelling = AccidentalSpelling.AUTO)

    /**
     * Returns the exact transposed chart text AND its effective target key to hand off to the editor.
     */
    fun toEditorDraft(): Pair<String, String> = transposedText to currentKey
}
