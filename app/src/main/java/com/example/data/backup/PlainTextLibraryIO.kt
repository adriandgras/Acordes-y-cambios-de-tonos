package com.example.data.backup

import com.example.data.model.Song
import com.example.data.model.Tag
import com.example.domain.chord.ChordTransposer
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ParsedPlainTextSong(
    val title: String,
    val artist: String,
    val originalKey: String,
    val timeSignature: String,
    val content: String,
    val folderTagName: String? = null
)

/**
 * First-class plain-text (`.md` / `.txt`) and folder-structured `.zip` import/export utilities.
 * Matches Obsidian / plain-text worship chart conventions (`# Title. Key 4/4`, `**Section**`,
 * `||:` / `:|| ×4`, `[[Ref]]`, and `\u00A0` normalization).
 */
object PlainTextLibraryIO {

    fun suggestedMarkdownFilename(prefix: String = "repertorio", now: Date = Date()): String {
        val df = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val safe = sanitizeSegment(prefix).ifBlank { "repertorio" }
        return "$safe-${df.format(now)}.md"
    }

    fun suggestedZipFilename(now: Date = Date()): String {
        val df = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return "repertorio-md-${df.format(now)}.zip"
    }

    fun sanitizeSegment(raw: String): String =
        raw.trim()
            .replace(Regex("""[^\p{L}\p{N}\s_-]+"""), "")
            .replace(Regex("""\s+"""), "_")
            .trim('_', '-')
            .take(60)

    /**
     * Parses one or multiple songs from a single `.md` / `.txt` file.
     * Supports songs separated by a standalone `---` line or multiple `# Heading` blocks.
     */
    fun parsePlainTextSongs(
        rawText: String,
        fallbackTitle: String = "Canción importada",
        folderTagName: String? = null
    ): List<ParsedPlainTextSong> {
        val normalized = ChordTransposer.normalizeSpaces(rawText).replace("\r\n", "\n").trim()
        if (normalized.isEmpty()) return emptyList()

        // Split first by standalone Markdown horizontal rules (`---`)
        val hrBlocks = normalized.split(Regex("""\n[ \t]*-{3,}[ \t]*\n"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        // If a single block contains multiple `# Heading` lines, split on each `# ` heading too
        val songBlocks = hrBlocks.flatMap { block ->
            splitByMarkdownHeadings(block)
        }

        val cleanFallback = fallbackTitle
            .substringBeforeLast('.')
            .replace('_', ' ')
            .trim()
            .ifBlank { "Canción importada" }

        return songBlocks.mapNotNull { block ->
            val extracted = ChordTransposer.extractMetadataFromPaste(block)
            if (extracted != null) {
                val body = extracted.bodyWithoutHeader.trim()
                if (body.isEmpty()) return@mapNotNull null
                ParsedPlainTextSong(
                    title = extracted.title.take(150),
                    artist = extracted.artist.take(120),
                    originalKey = extracted.originalKey.take(10),
                    timeSignature = extracted.timeSignature.take(12),
                    content = body.take(25000),
                    folderTagName = folderTagName
                )
            } else {
                val inferredKey = ChordTransposer.inferKeyFromFirstChord(block) ?: "C"
                ParsedPlainTextSong(
                    title = cleanFallback.take(150),
                    artist = "",
                    originalKey = inferredKey,
                    timeSignature = "4/4",
                    content = block.take(25000),
                    folderTagName = folderTagName
                )
            }
        }
    }

    private fun splitByMarkdownHeadings(block: String): List<String> {
        val lines = block.lines()
        val headingIndices = lines.mapIndexedNotNull { idx, line ->
            if (Regex("""^#\s+\S+""").containsMatchIn(line.trim())) idx else null
        }
        if (headingIndices.size <= 1) return listOf(block)

        val result = mutableListOf<String>()
        for (i in headingIndices.indices) {
            val start = headingIndices[i]
            val end = if (i + 1 < headingIndices.size) headingIndices[i + 1] else lines.size
            val chunk = lines.subList(start, end).joinToString("\n").trim()
            if (chunk.isNotEmpty()) result.add(chunk)
        }
        return result
    }

    /**
     * Exports a single song or a folder of songs into one clean plain-text `.md` file
     * using each song's preferred transposition and exact plain-text Markdown notation.
     */
    fun exportSongsToMarkdownBundle(songs: List<Song>): String {
        return songs.joinToString("\n\n---\n\n") { song ->
            ChordTransposer.exportAsMarkdown(
                title = song.title,
                artist = song.artist,
                originalKey = song.originalKey,
                timeSignature = song.timeSignature,
                content = song.content,
                semitones = song.preferredSemitones.toInt(),
                spelling = song.resolvedSpelling()
            ).trimEnd()
        } + if (songs.isNotEmpty()) "\n" else ""
    }

    /**
     * Exports the entire repertoire as a `.zip` containing individual `.md` plain-text files
     * organized into folders matching the user's tags (ideal for Obsidian / Drive / local backups).
     */
    fun exportLibraryToZipBytes(songs: List<Song>, tags: List<Tag>): ByteArray {
        val tagsById = buildMap {
            put(Tag.FAVORITES_ID, Tag.favoritesVirtualTag())
            tags.forEach { put(it.id, it) }
        }
        val usedPaths = mutableSetOf<String>()
        val baos = ByteArrayOutputStream()

        ZipOutputStream(baos).use { zip ->
            songs.forEach { song ->
                val md = ChordTransposer.exportAsMarkdown(
                    title = song.title,
                    artist = song.artist,
                    originalKey = song.originalKey,
                    timeSignature = song.timeSignature,
                    content = song.content,
                    semitones = song.preferredSemitones.toInt(),
                    spelling = song.resolvedSpelling()
                )
                val targetKey = ChordTransposer.transposeKeyName(
                    song.originalKey,
                    song.preferredSemitones.toInt(),
                    song.resolvedSpelling()
                )
                val baseFileName = "${sanitizeSegment(song.title).ifBlank { "cancion" }}_$targetKey"
                val assignedFolders = song.effectiveTagIds()
                    .mapNotNull { tagsById[it]?.name }
                    .ifEmpty { listOf("Sin carpeta") }

                assignedFolders.forEach { folderName ->
                    val folderSeg = sanitizeSegment(folderName).ifBlank { "Sin_carpeta" }
                    var candidate = "$folderSeg/$baseFileName.md"
                    var suffix = 2
                    while (!usedPaths.add(candidate.lowercase())) {
                        candidate = "$folderSeg/${baseFileName}_$suffix.md"
                        suffix++
                    }
                    zip.putNextEntry(ZipEntry(candidate))
                    zip.write(md.toByteArray(Charsets.UTF_8))
                    zip.closeEntry()
                }
            }
        }
        return baos.toByteArray()
    }

    /**
     * Imports `.md` / `.txt` files from a `.zip` archive, preserving subfolder names as folder tags.
     */
    fun parseSongsFromZipBytes(zipBytes: ByteArray): List<ParsedPlainTextSong> {
        val results = mutableListOf<ParsedPlainTextSong>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val name = entry.name
                    if (name.endsWith(".md", ignoreCase = true) || name.endsWith(".txt", ignoreCase = true)) {
                        val content = zis.bufferedReader(Charsets.UTF_8).readText()
                        val parts = name.split('/').filter { it.isNotBlank() }
                        val fileName = parts.lastOrNull() ?: "cancion.md"
                        val rawFolder = if (parts.size >= 2) parts[parts.size - 2].replace('_', ' ').trim() else null
                        val folderTagName = rawFolder?.takeIf {
                            it.isNotBlank() &&
                                !it.equals("Sin carpeta", ignoreCase = true) &&
                                !it.equals("Sin_carpeta", ignoreCase = true)
                        }
                        results.addAll(
                            parsePlainTextSongs(
                                rawText = content,
                                fallbackTitle = fileName,
                                folderTagName = folderTagName
                            )
                        )
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return results
    }
}
