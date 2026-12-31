package com.example.domain.chord

enum class AccidentalSpelling(val labelEs: String) {
    AUTO("Auto"),
    SHARP("Sostenidos (#)"),
    FLAT("Bemoles (b)")
}

data class ParsedChord(
    val rootSemitone: Int,
    val rootWasMinor: Boolean,
    val quality: String,
    val beatAnnotation: String?,
    val bassSemitone: Int?,
    val trailingText: String
)

sealed interface ChartLine {
    data object Blank : ChartLine
    data class DocumentTitle(val title: String) : ChartLine
    data class SectionHeader(val title: String) : ChartLine
    data class LyricCue(val text: String) : ChartLine
    data class Reference(val label: String) : ChartLine
    data class MeasureRow(
        val bars: List<List<ChartToken>>,
        val hasLeadingBar: Boolean = false,
        val hasTrailingBar: Boolean = false,
        val startsWithRepeat: Boolean = false,
        val endsWithRepeat: Boolean = false,
        val repeatMultiplier: String? = null
    ) : ChartLine
    data class PlainText(val text: String) : ChartLine
}

sealed interface ChartToken {
    data class Chord(
        val original: String,
        val display: String,
        val beatAnnotation: String? = null
    ) : ChartToken

    data class Text(val value: String) : ChartToken
}

object ChordTransposer {

    private val SHARP_NOTES = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    private val FLAT_NOTES = listOf("C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B")

    // Keys that naturally use flats in standard worship charts
    private val FLAT_MAJOR_SEMITONES = setOf(1, 3, 5, 8, 10) // Db, Eb, F, Ab, Bb
    private val FLAT_MINOR_SEMITONES = setOf(0, 2, 3, 5, 7, 10) // Cm, Dm, Ebm, Fm, Gm, Bbm

    private val BASE_SEMITONES = mapOf(
        'C' to 0,
        'D' to 2,
        'E' to 4,
        'F' to 5,
        'G' to 7,
        'A' to 9,
        'B' to 11
    )

    // Matches:
    // Group 1: Root letter [A-G]
    // Group 2: Root accidental ([#♯b♭]{0,2})
    // Group 3: Quality & extensions (strictly musical suffixes, e.g. m, maj7, sus4, dis, dim, aum, aug, add9, 6/9, 7b9, #11, °, ø, +, -, digits)
    // Group 4/5/6: Optional /BassNote + optional accidental + optional trailing (2t)
    // Group 7: Optional trailing punctuation
    private val QUALITY_ATOM =
        "(?:maj|min|menor|dis|dism|dim|aum|aug|sus|add|omit|no|alt|M|m|°|ø|\\+|-|#|♯|b|♭|[0-9]+(?:/[0-9]+)?|\\([^)]+\\))"

    private val CHORD_REGEX = Regex(
        """^([A-G])([#♯b♭]{0,2})($QUALITY_ATOM*)(?:/([A-G])([#♯b♭]{0,2})(\([^)]+\))?)?([.,;:!?]*)$"""
    )

    private val KEY_REGEX = Regex("""^([A-G])([#♯b♭]{0,2})(m|min|menor)?$""")

    private val REPEAT_MULTIPLIER_REGEX = Regex("""^([×xX]\d+)$""")

    private val MARKDOWN_HEADING_REGEX = Regex("""^#{1,3}\s+(.+?)\s*$""")

    private val WIKI_LINK_LINE_REGEX = Regex("""^\[\[([^\]]+)\]\]$""")

    fun normalizeSpaces(text: String): String = text.replace('\u00A0', ' ')

    fun normalizeMod12(semitones: Int): Int = ((semitones % 12) + 12) % 12

    fun parseNoteToSemitone(note: String, accidentals: String = ""): Int? {
        val base = BASE_SEMITONES[note.firstOrNull()] ?: return null
        var offset = 0
        for (ch in accidentals) {
            when (ch) {
                '#', '♯' -> offset += 1
                'b', '♭' -> offset -= 1
            }
        }
        return normalizeMod12(base + offset)
    }

    /**
     * Computes the shortest signed semitone distance (-6..6) from [originalKey] to [targetKey],
     * or null if either key name cannot be parsed.
     */
    fun semitoneDistance(originalKey: String, targetKey: String): Int? {
        val rootRegex = Regex("""^([A-G][#♯b♭]{0,2})""")
        val origMatch = rootRegex.find(originalKey.trim())?.groupValues?.get(1) ?: return null
        val targetMatch = rootRegex.find(targetKey.trim())?.groupValues?.get(1) ?: return null
        val origSemi = parseNoteToSemitone(origMatch.take(1), origMatch.drop(1)) ?: return null
        val targetSemi = parseNoteToSemitone(targetMatch.take(1), targetMatch.drop(1)) ?: return null
        var diff = normalizeMod12(targetSemi - origSemi)
        if (diff > 6) diff -= 12
        return diff
    }

    fun transposeKeyName(
        originalKey: String,
        semitones: Int,
        spelling: AccidentalSpelling
    ): String {
        val trimmed = originalKey.trim()
        val match = KEY_REGEX.matchEntire(trimmed) ?: return trimmed
        val root = match.groupValues[1]
        val acc = match.groupValues[2]
        val minorSuffix = match.groupValues[3]
        val baseSemitone = parseNoteToSemitone(root, acc) ?: return trimmed

        if (semitones == 0 && spelling == AccidentalSpelling.AUTO) {
            return trimmed
        }

        val targetSemitone = normalizeMod12(baseSemitone + semitones)
        val isMinor = minorSuffix.isNotEmpty()
        val useFlats = when (spelling) {
            AccidentalSpelling.FLAT -> true
            AccidentalSpelling.SHARP -> false
            AccidentalSpelling.AUTO -> {
                if (isMinor) targetSemitone in FLAT_MINOR_SEMITONES
                else targetSemitone in FLAT_MAJOR_SEMITONES
            }
        }
        val spelledRoot = spellSemitone(targetSemitone, useFlats)
        return spelledRoot + minorSuffix
    }

    fun shouldUseFlatsForTargetKey(
        originalKey: String,
        semitones: Int,
        spelling: AccidentalSpelling
    ): Boolean {
        return when (spelling) {
            AccidentalSpelling.FLAT -> true
            AccidentalSpelling.SHARP -> false
            AccidentalSpelling.AUTO -> {
                val match = KEY_REGEX.matchEntire(originalKey.trim())
                if (match != null) {
                    val base = parseNoteToSemitone(match.groupValues[1], match.groupValues[2]) ?: 0
                    val target = normalizeMod12(base + semitones)
                    val isMinor = match.groupValues[3].isNotEmpty()
                    if (isMinor) target in FLAT_MINOR_SEMITONES else target in FLAT_MAJOR_SEMITONES
                } else {
                    false
                }
            }
        }
    }

    fun spellSemitone(semitone: Int, useFlats: Boolean): String {
        val idx = normalizeMod12(semitone)
        return if (useFlats) FLAT_NOTES[idx] else SHARP_NOTES[idx]
    }

    fun parseChord(token: String): ParsedChord? {
        val cleaned = normalizeSpaces(token).trim()
        if (cleaned.isBlank()) return null
        val match = CHORD_REGEX.matchEntire(cleaned) ?: return null
        val rootLetter = match.groupValues[1]
        val rootAcc = match.groupValues[2]
        val rawQuality = match.groupValues[3]
        val bassLetter = match.groupValues[4]
        val bassAcc = match.groupValues[5]
        val bassParen = match.groupValues[6]
        val trailingPunct = match.groupValues[7]

        val rootSemitone = parseNoteToSemitone(rootLetter, rootAcc) ?: return null
        val bassSemitone = if (bassLetter.isNotEmpty()) {
            parseNoteToSemitone(bassLetter, bassAcc)
        } else {
            null
        }

        // Extract trailing beat timing like (3t), (2t), (4t) from either bassParen or rawQuality
        val beatRegex = Regex("""(\(\d+t\))$""")
        var quality = rawQuality
        var beatAnnotation: String? = null
        var trailingAfterBass = ""

        if (bassParen.isNotEmpty()) {
            val beatMatch = beatRegex.find(bassParen)
            if (beatMatch != null) {
                beatAnnotation = beatMatch.groupValues[1]
                trailingAfterBass = bassParen.removeSuffix(beatAnnotation)
            } else {
                trailingAfterBass = bassParen
            }
        } else {
            val beatMatch = beatRegex.find(quality)
            if (beatMatch != null) {
                beatAnnotation = beatMatch.groupValues[1]
                quality = quality.removeSuffix(beatAnnotation)
            }
        }

        val isMinor = quality.startsWith("m") && !quality.startsWith("maj")

        return ParsedChord(
            rootSemitone = rootSemitone,
            rootWasMinor = isMinor,
            quality = quality,
            beatAnnotation = beatAnnotation,
            bassSemitone = bassSemitone,
            trailingText = trailingAfterBass + trailingPunct
        )
    }

    fun transposeChordToken(
        token: String,
        semitones: Int,
        originalKey: String,
        spelling: AccidentalSpelling
    ): Pair<String, String?>? {
        val parsed = parseChord(token) ?: return null

        if (semitones == 0 && spelling == AccidentalSpelling.AUTO) {
            return token to parsed.beatAnnotation
        }

        val useFlats = shouldUseFlatsForTargetKey(originalKey, semitones, spelling)
        val newRoot = spellSemitone(parsed.rootSemitone + semitones, useFlats)
        val newBass = parsed.bassSemitone?.let { "/" + spellSemitone(it + semitones, useFlats) } ?: ""
        val beat = parsed.beatAnnotation ?: ""
        val full = buildString {
            append(newRoot)
            append(parsed.quality)
            append(newBass)
            append(parsed.trailingText)
            append(beat)
        }
        return full to parsed.beatAnnotation
    }

    /**
     * Transposes the full raw chart text while strictly preserving:
     * - Markdown `# Título` headings (without transposing words like "A" in "# A dónde iré...")
     * - `**Section headers**`, `*Section headers*`, and `*(Lyric cues)*` untouched
     * - Wiki-link references like `[[María]]` untouched
     * - Repeat bars (`||:`, `:||`, `×4`) and measure bar dividers `|` with spacing structure
     * - Non-breaking spaces (`\u00A0`) handled transparently as whitespace
     * - Beat annotations like `(3t)`, `(2t)`, `(4t)`
     * - All chord qualities (`dis`, `dim`, `sus4`, `m7`, `maj7`, `add9`, `aum`, `6/9`, etc.)
     * - Bass notes after `/` (`A/C#` -> `Bb/D`)
     */
    fun transposeChartText(
        content: String,
        semitones: Int,
        originalKey: String,
        spelling: AccidentalSpelling
    ): String {
        if (semitones == 0 && spelling == AccidentalSpelling.AUTO) return content

        val useFlats = shouldUseFlatsForTargetKey(originalKey, semitones, spelling)

        return content.lines().joinToString("\n") { line ->
            val trimmed = normalizeSpaces(line).trim()
            if (MARKDOWN_HEADING_REGEX.matches(trimmed)) {
                line
            } else {
                transposeLinePreservingFormatting(line, semitones, useFlats)
            }
        }
    }

    private fun transposeLinePreservingFormatting(
        line: String,
        semitones: Int,
        useFlats: Boolean
    ): String {
        val result = StringBuilder()
        var i = 0
        val n = line.length

        while (i < n) {
            val ch = line[i]
            when {
                // Skip **...** bold Markdown section headers verbatim
                ch == '*' && i + 1 < n && line[i + 1] == '*' -> {
                    val closeIdx = line.indexOf("**", i + 2)
                    if (closeIdx != -1) {
                        result.append(line, i, closeIdx + 2)
                        i = closeIdx + 2
                    } else {
                        result.append(line.substring(i))
                        break
                    }
                }
                // Skip *...* section headers / *(lyric cues)* verbatim
                ch == '*' -> {
                    val closeIdx = line.indexOf('*', i + 1)
                    if (closeIdx != -1) {
                        result.append(line, i, closeIdx + 1)
                        i = closeIdx + 1
                    } else {
                        result.append(line.substring(i))
                        break
                    }
                }
                // Skip [[...]] Obsidian / plain-text wiki-links verbatim
                ch == '[' && i + 1 < n && line[i + 1] == '[' -> {
                    val closeIdx = line.indexOf("]]", i + 2)
                    if (closeIdx != -1) {
                        result.append(line, i, closeIdx + 2)
                        i = closeIdx + 2
                    } else {
                        result.append(line.substring(i))
                        break
                    }
                }
                // Preserve repeat barlines ||: and :|| verbatim
                line.startsWith("||:", i) -> {
                    result.append("||:")
                    i += 3
                }
                line.startsWith(":||", i) -> {
                    result.append(":||")
                    i += 3
                }
                ch == '|' || ch == '\u00A0' || ch.isWhitespace() -> {
                    result.append(ch)
                    i++
                }
                else -> {
                    // Read token up to whitespace, '\u00A0', '|', '*', '[[', or ':||'
                    var end = i
                    while (
                        end < n &&
                        line[end] != '\u00A0' &&
                        !line[end].isWhitespace() &&
                        line[end] != '|' &&
                        line[end] != '*' &&
                        !(line[end] == '[' && end + 1 < n && line[end + 1] == '[') &&
                        !line.startsWith(":||", end) &&
                        !line.startsWith("||:", end)
                    ) {
                        end++
                    }
                    val token = line.substring(i, end)
                    val parsed = parseChord(token)
                    if (parsed != null) {
                        val newRoot = spellSemitone(parsed.rootSemitone + semitones, useFlats)
                        val newBass = parsed.bassSemitone?.let {
                            "/" + spellSemitone(it + semitones, useFlats)
                        } ?: ""
                        result.append(newRoot)
                        result.append(parsed.quality)
                        result.append(newBass)
                        result.append(parsed.trailingText)
                        if (parsed.beatAnnotation != null) {
                            result.append(parsed.beatAnnotation)
                        }
                    } else {
                        result.append(token)
                    }
                    i = end
                }
            }
        }
        return result.toString()
    }

    /**
     * Parses raw chart text (both legacy `*Intro*` and plain-text Markdown `**Intro**`, `# Title`,
     * `||:` / `:|| ×4`, and `[[Ref]]`) into structured [ChartLine] items for Stage / Atril rendering.
     */
    fun parseChartLines(
        content: String,
        semitones: Int,
        originalKey: String,
        spelling: AccidentalSpelling
    ): List<ChartLine> {
        return content.lines().map { rawLine ->
            val trimmed = normalizeSpaces(rawLine).trim()
            if (trimmed.isEmpty()) {
                return@map ChartLine.Blank
            }

            // Detect Markdown # Heading title
            val headingMatch = MARKDOWN_HEADING_REGEX.matchEntire(trimmed)
            if (headingMatch != null) {
                return@map ChartLine.DocumentTitle(headingMatch.groupValues[1].trim())
            }

            // Detect full-line [[Reference]] wiki-link
            val wikiMatch = WIKI_LINK_LINE_REGEX.matchEntire(trimmed)
            if (wikiMatch != null) {
                return@map ChartLine.Reference(wikiMatch.groupValues[1].trim())
            }

            // Detect full-line **Section** bold Markdown headers
            if (trimmed.startsWith("**") && trimmed.endsWith("**") && trimmed.length > 4 &&
                trimmed.indexOf("**", 2) == trimmed.length - 2
            ) {
                val inner = trimmed.substring(2, trimmed.length - 2).trim()
                return@map if (inner.startsWith("(") && inner.endsWith(")")) {
                    ChartLine.LyricCue(inner.removePrefix("(").removeSuffix(")").trim())
                } else {
                    ChartLine.SectionHeader(inner)
                }
            }

            // Detect full-line *...* headers or *(...)* lyric cues
            if (trimmed.startsWith("*") && trimmed.endsWith("*") && trimmed.length >= 2 &&
                trimmed.indexOf('*', 1) == trimmed.length - 1
            ) {
                val inner = trimmed.substring(1, trimmed.length - 1).trim()
                return@map if (inner.startsWith("(") && inner.endsWith(")")) {
                    ChartLine.LyricCue(inner.removePrefix("(").removeSuffix(")").trim())
                } else {
                    ChartLine.SectionHeader(inner)
                }
            }

            // Detect repeat barlines & trailing multiplier (e.g. "||: ... :|| ×4")
            var working = trimmed
            val startsWithRepeat = working.startsWith("||:")
            if (startsWithRepeat) {
                working = working.removePrefix("||:").trimStart()
            }

            var endsWithRepeat = false
            var repeatMultiplier: String? = null
            val trailingRepeatMatch = Regex("""^(.*):\|\|\s*([×xX]\d+)?\s*$""").matchEntire(working)
            if (trailingRepeatMatch != null) {
                endsWithRepeat = true
                repeatMultiplier = trailingRepeatMatch.groupValues[2].ifBlank { null }
                working = trailingRepeatMatch.groupValues[1].trimEnd()
            }

            val containsPipe = working.contains('|')
            val hasLeadingBar = !startsWithRepeat && working.startsWith("|")
            val hasTrailingBar = !endsWithRepeat && working.endsWith("|")

            val barStrings = if (containsPipe) {
                working.split('|')
                    .let { parts ->
                        val start = if (parts.firstOrNull()?.isBlank() == true) 1 else 0
                        val end = if (parts.size > start && parts.last().isBlank()) parts.size - 1 else parts.size
                        parts.subList(start, end)
                    }
            } else {
                listOf(working)
            }

            var chordCount = 0
            val parsedBars = barStrings.map { barText ->
                val rawTokens = barText.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }
                rawTokens.map { tok ->
                    val transposed = transposeChordToken(tok, semitones, originalKey, spelling)
                    if (transposed != null) {
                        chordCount++
                        val (fullDisplay, beat) = transposed
                        val displayWithoutBeat = if (beat != null) {
                            fullDisplay.removeSuffix(beat)
                        } else {
                            fullDisplay
                        }
                        ChartToken.Chord(
                            original = tok,
                            display = displayWithoutBeat,
                            beatAnnotation = beat
                        )
                    } else {
                        ChartToken.Text(tok)
                    }
                }
            }

            if (startsWithRepeat || endsWithRepeat || containsPipe || chordCount > 0) {
                ChartLine.MeasureRow(
                    bars = parsedBars,
                    hasLeadingBar = hasLeadingBar,
                    hasTrailingBar = hasTrailingBar || (!endsWithRepeat && containsPipe),
                    startsWithRepeat = startsWithRepeat,
                    endsWithRepeat = endsWithRepeat,
                    repeatMultiplier = repeatMultiplier
                )
            } else {
                ChartLine.PlainText(trimmed)
            }
        }
    }

    /**
     * Infers the most likely song key from the first recognized chord in the body text.
     */
    fun inferKeyFromFirstChord(body: String): String? {
        for (rawLine in body.lines()) {
            val trimmed = normalizeSpaces(rawLine).trim()
            if (trimmed.isEmpty() ||
                MARKDOWN_HEADING_REGEX.matches(trimmed) ||
                WIKI_LINK_LINE_REGEX.matches(trimmed) ||
                (trimmed.startsWith("**") && trimmed.endsWith("**")) ||
                (trimmed.startsWith("*") && trimmed.endsWith("*"))
            ) {
                continue
            }
            val cleaned = trimmed
                .replace("||:", " ")
                .replace(":||", " ")
                .replace("|", " ")
            for (token in cleaned.split(Regex("""\s+"""))) {
                if (token.isBlank() || REPEAT_MULTIPLIER_REGEX.matches(token)) continue
                val parsed = parseChord(token)
                if (parsed != null) {
                    val useFlats = parsed.rootSemitone in FLAT_MAJOR_SEMITONES || token.contains('b')
                    val root = spellSemitone(parsed.rootSemitone, useFlats)
                    return if (parsed.rootWasMinor) "${root}m" else root
                }
            }
        }
        return null
    }

    /**
     * Computes Capo fret suggestions (e.g., if sounding key is Bb, Capo 3 -> play G, Capo 1 -> play A).
     */
    fun suggestCapoShapes(targetKey: String): List<Pair<Int, String>> {
        val match = KEY_REGEX.matchEntire(targetKey.trim()) ?: return emptyList()
        val targetSemitone = parseNoteToSemitone(match.groupValues[1], match.groupValues[2]) ?: return emptyList()
        val isMinor = match.groupValues[3].isNotEmpty()
        val guitarFriendlyShapes = if (isMinor) {
            listOf(9 to "Am", 4 to "Em", 2 to "Dm", 11 to "Bm", 6 to "F#m")
        } else {
            listOf(0 to "C", 7 to "G", 2 to "D", 9 to "A", 4 to "E")
        }

        return guitarFriendlyShapes.mapNotNull { (shapeSemitone, shapeName) ->
            val capo = normalizeMod12(targetSemitone - shapeSemitone)
            if (capo in 1..7) capo to shapeName else null
        }.sortedBy { it.first }
    }

    data class ExtractedMetadata(
        val title: String,
        val artist: String,
        val originalKey: String,
        val timeSignature: String,
        val bodyWithoutHeader: String
    )

    /**
     * Auto-detects title, artist, original key, and time signature from either:
     * - Legacy header: `*Mas El Dios de toda Gracia (Marcos Witt). A 4/4*`
     * - Markdown header with key: `# A dónde iré Jehová. F 4/4`
     * - Markdown header without key: `# A Dios sea la Gloria. 4/4` (infers key from first chord)
     */
    fun extractMetadataFromPaste(rawText: String): ExtractedMetadata? {
        val lines = rawText.lines()
        val firstNonBlankIdx = lines.indexOfFirst { normalizeSpaces(it).isNotBlank() }
        if (firstNonBlankIdx == -1) return null
        val firstLine = normalizeSpaces(lines[firstNonBlankIdx]).trim()

        val innerHeader = when {
            firstLine.startsWith("#") -> {
                MARKDOWN_HEADING_REGEX.matchEntire(firstLine)?.groupValues?.get(1)?.trim() ?: return null
            }
            firstLine.startsWith("*") && firstLine.endsWith("*") && firstLine.length > 2 -> {
                firstLine.removeSurrounding("*").trim()
            }
            else -> return null
        }

        val remainingBody = lines.drop(firstNonBlankIdx + 1).joinToString("\n").trimStart()
        val artistRegex = Regex("""^(.*)\(([^)]+)\)$""")

        // Pattern 1: Title [(Artist)][.] Key TimeSig
        val metaWithKeyRegex = Regex("""^(.*?)(?:\.\s*|\s+)([A-G][#♯b♭]?m?)\s+(\d+/\d+)$""")
        val withKeyMatch = metaWithKeyRegex.matchEntire(innerHeader)
        if (withKeyMatch != null) {
            val titleArtistPart = withKeyMatch.groupValues[1].trim()
            val artistMatch = artistRegex.matchEntire(titleArtistPart)
            return ExtractedMetadata(
                title = artistMatch?.groupValues?.get(1)?.trim() ?: titleArtistPart,
                artist = artistMatch?.groupValues?.get(2)?.trim() ?: "",
                originalKey = withKeyMatch.groupValues[2].replace('♯', '#').replace('♭', 'b'),
                timeSignature = withKeyMatch.groupValues[3],
                bodyWithoutHeader = remainingBody.ifBlank { rawText }
            )
        }

        // Pattern 2: Title [(Artist)][.] TimeSig (no key -> infer from first chord)
        val metaTimeOnlyRegex = Regex("""^(.*?)(?:\.\s*|\s+)(\d+/\d+)$""")
        val timeOnlyMatch = metaTimeOnlyRegex.matchEntire(innerHeader)
        if (timeOnlyMatch != null) {
            val titleArtistPart = timeOnlyMatch.groupValues[1].trim()
            val artistMatch = artistRegex.matchEntire(titleArtistPart)
            val inferredKey = inferKeyFromFirstChord(remainingBody) ?: "C"
            return ExtractedMetadata(
                title = artistMatch?.groupValues?.get(1)?.trim() ?: titleArtistPart,
                artist = artistMatch?.groupValues?.get(2)?.trim() ?: "",
                originalKey = inferredKey,
                timeSignature = timeOnlyMatch.groupValues[2],
                bodyWithoutHeader = remainingBody.ifBlank { rawText }
            )
        }

        // Pattern 3: Plain Markdown "# Title" header with no time sig or key
        if (firstLine.startsWith("#")) {
            val artistMatch = artistRegex.matchEntire(innerHeader)
            val inferredKey = inferKeyFromFirstChord(remainingBody) ?: "C"
            return ExtractedMetadata(
                title = artistMatch?.groupValues?.get(1)?.trim() ?: innerHeader,
                artist = artistMatch?.groupValues?.get(2)?.trim() ?: "",
                originalKey = inferredKey,
                timeSignature = "4/4",
                bodyWithoutHeader = remainingBody.ifBlank { rawText }
            )
        }

        return null
    }

    /**
     * Generates a clean plain-text Markdown document matching the user's format:
     * `# Title[ (Artist)]. Key TimeSig\nbody`
     */
    fun exportAsMarkdown(
        title: String,
        artist: String,
        originalKey: String,
        timeSignature: String,
        content: String,
        semitones: Int,
        spelling: AccidentalSpelling
    ): String {
        val newKey = transposeKeyName(originalKey, semitones, spelling)
        val transposedBody = transposeChartText(
            content = content,
            semitones = semitones,
            originalKey = originalKey,
            spelling = spelling
        ).trim()
        val artistPart = if (artist.isNotBlank()) " ($artist)" else ""
        return "# ${title.trim()}$artistPart. $newKey ${timeSignature.trim()}\n$transposedBody\n"
    }

    val ALL_KEYS = listOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")
}
