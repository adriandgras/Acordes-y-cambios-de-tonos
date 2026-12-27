package com.example.domain.chord

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/**
 * Pure cursor- and selection-aware formatting utilities for the worship chord chart editor.
 * Supports both plain-text Markdown (`**Intro**`, `||:`, `:||`, `×4`, `[[Ref]]`) and
 * legacy (`*Intro*`, `*(cue)*`) chord sheet notation.
 */
object ChordEditorFormatter {

    enum class SnippetKind {
        BAR,
        REPEAT_BAR,
        REPEAT_COUNT,
        MODIFIER,
        SECTION_HEADER,
        BOLD_HEADER,
        LYRIC_CUE,
        WIKI_LINK,
        NEWLINE
    }

    data class ToolbarSnippet(
        val label: String,
        val text: String,
        val kind: SnippetKind
    )

    val DEFAULT_SNIPPETS: List<ToolbarSnippet> = listOf(
        ToolbarSnippet(label = "|", text = "|", kind = SnippetKind.BAR),
        ToolbarSnippet(label = "||:", text = "||:", kind = SnippetKind.REPEAT_BAR),
        ToolbarSnippet(label = ":||", text = ":||", kind = SnippetKind.REPEAT_BAR),
        ToolbarSnippet(label = "×2", text = "×2", kind = SnippetKind.REPEAT_COUNT),
        ToolbarSnippet(label = "×4", text = "×4", kind = SnippetKind.REPEAT_COUNT),
        ToolbarSnippet(label = "**Intro**", text = "Intro", kind = SnippetKind.BOLD_HEADER),
        ToolbarSnippet(label = "**Verso**", text = "Verso", kind = SnippetKind.BOLD_HEADER),
        ToolbarSnippet(label = "**Coro**", text = "Coro", kind = SnippetKind.BOLD_HEADER),
        ToolbarSnippet(label = "**Coda**", text = "Coda", kind = SnippetKind.BOLD_HEADER),
        ToolbarSnippet(label = "*Sección*", text = "Sección", kind = SnippetKind.SECTION_HEADER),
        ToolbarSnippet(label = "*(…)*", text = "", kind = SnippetKind.LYRIC_CUE),
        ToolbarSnippet(label = "[[…]]", text = "", kind = SnippetKind.WIKI_LINK),
        ToolbarSnippet(label = "(2t)", text = "(2t)", kind = SnippetKind.MODIFIER),
        ToolbarSnippet(label = "(3t)", text = "(3t)", kind = SnippetKind.MODIFIER),
        ToolbarSnippet(label = "(4t)", text = "(4t)", kind = SnippetKind.MODIFIER),
        ToolbarSnippet(label = "#", text = "#", kind = SnippetKind.MODIFIER),
        ToolbarSnippet(label = "b", text = "b", kind = SnippetKind.MODIFIER),
        ToolbarSnippet(label = "/", text = "/", kind = SnippetKind.MODIFIER),
        ToolbarSnippet(label = "↵", text = "\n", kind = SnippetKind.NEWLINE)
    )

    fun applySnippet(
        current: TextFieldValue,
        snippet: ToolbarSnippet,
        maxLength: Int = 25000
    ): TextFieldValue {
        val text = current.text
        val start = current.selection.min.coerceIn(0, text.length)
        val end = current.selection.max.coerceIn(start, text.length)
        val before = text.substring(0, start)
        val selected = text.substring(start, end)
        val after = text.substring(end)

        val (insertion, cursorOffsetFromStart) = when (snippet.kind) {
            SnippetKind.BAR, SnippetKind.REPEAT_BAR -> buildBarInsertion(before, after, snippet.text)
            SnippetKind.REPEAT_COUNT -> buildRepeatCountInsertion(before, snippet.text)
            SnippetKind.MODIFIER -> snippet.text to snippet.text.length
            SnippetKind.SECTION_HEADER -> buildHeaderInsertion(before, selected, after, snippet.text, marker = "*")
            SnippetKind.BOLD_HEADER -> buildHeaderInsertion(before, selected, after, snippet.text, marker = "**")
            SnippetKind.LYRIC_CUE -> buildLyricCueInsertion(selected)
            SnippetKind.WIKI_LINK -> buildWikiLinkInsertion(selected)
            SnippetKind.NEWLINE -> "\n" to 1
        }

        val candidate = before + insertion + after
        if (candidate.length > maxLength) {
            return current
        }

        val newCursor = (start + cursorOffsetFromStart).coerceIn(0, candidate.length)
        return TextFieldValue(
            text = candidate,
            selection = TextRange(newCursor)
        )
    }

    /**
     * Normalizes non-breaking spaces (`\u00A0`) and spacing around measure bars (`|`, `||:`, `:||`)
     * on chord lines without altering `# Title`, `**Section**`, `*Section*`, `*(lyric cues)*`,
     * or `[[Reference]]` lines.
     */
    fun tidyMeasureBars(current: TextFieldValue): TextFieldValue {
        val formatted = current.text.lines().joinToString("\n") { rawLine ->
            val normalizedLine = ChordTransposer.normalizeSpaces(rawLine)
            val trimmed = normalizedLine.trim()
            if (trimmed.isEmpty() ||
                trimmed.startsWith("#") ||
                (trimmed.startsWith("[[") && trimmed.endsWith("]]")) ||
                (trimmed.startsWith("**") && trimmed.endsWith("**")) ||
                (trimmed.startsWith("*") && trimmed.endsWith("*"))
            ) {
                trimmed
            } else if (!trimmed.contains('|')) {
                trimmed.replace(Regex("""\s+"""), " ")
            } else {
                var body = trimmed
                val startsWithRepeat = body.startsWith("||:")
                if (startsWithRepeat) body = body.removePrefix("||:").trimStart()

                var endsWithRepeat = false
                var multiplier: String? = null
                val endRepeatMatch = Regex("""^(.*):\|\|\s*([×xX]\d+)?\s*$""").matchEntire(body)
                if (endRepeatMatch != null) {
                    endsWithRepeat = true
                    multiplier = endRepeatMatch.groupValues[2].ifBlank { null }
                    body = endRepeatMatch.groupValues[1].trimEnd()
                }

                val hasLeading = !startsWithRepeat && body.startsWith("|")
                val hasTrailing = !endsWithRepeat && body.endsWith("|")
                val segments = body.split('|')
                    .map { it.trim().replace(Regex("""\s+"""), " ") }
                    .let { parts ->
                        val from = if (hasLeading && parts.firstOrNull()?.isEmpty() == true) 1 else 0
                        val to = if (hasTrailing && parts.size > from && parts.last().isEmpty()) parts.size - 1 else parts.size
                        parts.subList(from, to)
                    }

                buildString {
                    if (startsWithRepeat) append("||: ")
                    else if (hasLeading) append("| ")
                    append(segments.joinToString(" | "))
                    if (endsWithRepeat) {
                        append(" :||")
                        if (multiplier != null) append(" ").append(multiplier)
                    } else if (hasTrailing) {
                        append(" |")
                    }
                }
            }
        }
        val clampedCursor = current.selection.end.coerceIn(0, formatted.length)
        return TextFieldValue(text = formatted, selection = TextRange(clampedCursor))
    }

    private fun buildBarInsertion(before: String, after: String, barToken: String): Pair<String, Int> {
        val lastChar = before.lastOrNull()
        val firstAfter = after.firstOrNull()

        val prefix = when {
            lastChar == null || lastChar == '\n' -> ""
            lastChar == ' ' || lastChar == '\t' || lastChar == '\u00A0' -> ""
            else -> " "
        }
        val suffix = when {
            firstAfter == null || firstAfter == '\n' -> " "
            firstAfter == ' ' || firstAfter == '\t' || firstAfter == '\u00A0' -> ""
            else -> " "
        }
        val insertion = "$prefix$barToken$suffix"
        return insertion to insertion.length
    }

    private fun buildRepeatCountInsertion(before: String, countToken: String): Pair<String, Int> {
        val lastChar = before.lastOrNull()
        val prefix = if (lastChar == null || lastChar == ' ' || lastChar == '\n' || lastChar == '\u00A0') "" else " "
        val insertion = "$prefix$countToken"
        return insertion to insertion.length
    }

    private fun buildHeaderInsertion(
        before: String,
        selected: String,
        after: String,
        defaultLabel: String,
        marker: String
    ): Pair<String, Int> {
        val label = selected.trim().ifEmpty { defaultLabel }
        val leadingNewline = when {
            before.isEmpty() || before.endsWith("\n") -> ""
            else -> "\n"
        }
        val trailingNewline = when {
            after.startsWith("\n") -> ""
            else -> "\n"
        }
        val insertion = "$leadingNewline$marker$label$marker$trailingNewline"
        return insertion to insertion.length
    }

    private fun buildLyricCueInsertion(selected: String): Pair<String, Int> {
        return if (selected.isNotEmpty()) {
            val wrapped = "*($selected)*"
            wrapped to wrapped.length
        } else {
            "*()*" to 2 // Place cursor right inside parentheses
        }
    }

    private fun buildWikiLinkInsertion(selected: String): Pair<String, Int> {
        return if (selected.isNotEmpty()) {
            val wrapped = "[[$selected]]"
            wrapped to wrapped.length
        } else {
            "[[]]" to 2 // Place cursor right inside brackets
        }
    }
}
