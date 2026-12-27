package com.example.data.backup

import com.example.data.model.Song
import com.example.data.model.Tag
import com.example.domain.chord.AccidentalSpelling
import com.google.firebase.Timestamp
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

data class BackupPayload(
    val version: Int,
    val exportedAt: String,
    val songs: List<Song>,
    val tags: List<Tag>
)

data class BackupImportPreview(
    val payload: BackupPayload,
    val newSongsCount: Int,
    val duplicateSongsCount: Int,
    val newTagsCount: Int,
    val duplicateTagsCount: Int
)

enum class ImportMode {
    MERGE,
    REPLACE
}

sealed interface BackupParseResult {
    data class Success(val payload: BackupPayload) : BackupParseResult
    data class Error(val messageEs: String) : BackupParseResult
}

object BackupManager {

    const val CURRENT_VERSION = 1

    fun suggestedFilename(now: Date = Date()): String {
        val df = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return "backup-${df.format(now)}.json"
    }

    fun exportToJson(songs: List<Song>, tags: List<Tag>, now: Date = Date()): String {
        val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val customTags = tags.filterNot { it.systemTag || it.id == Tag.FAVORITES_ID }
            .sortedBy { it.sortOrder }

        val tagsArray = JSONArray()
        customTags.forEach { tag ->
            tagsArray.put(
                JSONObject().apply {
                    put("id", tag.id)
                    put("name", tag.name)
                    put("colorIndex", tag.colorIndex)
                    put("sortOrder", tag.sortOrder)
                }
            )
        }

        val songsArray = JSONArray()
        songs.forEach { song ->
            songsArray.put(
                JSONObject().apply {
                    put("id", song.id)
                    put("title", song.title)
                    put("artist", song.artist)
                    put("originalKey", song.originalKey)
                    put("timeSignature", song.timeSignature)
                    put("tempoBpm", song.tempoBpm)
                    put("content", song.content)
                    put("preferredSemitones", song.preferredSemitones)
                    put("spellingPreference", song.spellingPreference)
                    put("favorite", song.favorite || song.hasTag(Tag.FAVORITES_ID))
                    put("tagIds", JSONArray(song.effectiveTagIds().toList()))
                }
            )
        }

        return JSONObject().apply {
            put("version", CURRENT_VERSION)
            put("app", "Acordes Alabanza")
            put("exportedAt", isoFormat.format(now))
            put("tags", tagsArray)
            put("songs", songsArray)
        }.toString(2)
    }

    fun parseAndValidate(rawJson: String): BackupParseResult {
        if (rawJson.isBlank()) {
            return BackupParseResult.Error("El archivo está vacío.")
        }

        val root = try {
            JSONObject(rawJson)
        } catch (_: JSONException) {
            return BackupParseResult.Error("El archivo no es un JSON válido.")
        }

        if (!root.has("version")) {
            return BackupParseResult.Error("Falta el campo \"version\" en la copia de seguridad.")
        }

        val version = root.optInt("version", -1)
        if (version != CURRENT_VERSION) {
            return BackupParseResult.Error(
                "Versión incompatible (encontrada: $version, soportada: $CURRENT_VERSION)."
            )
        }

        val songsArray = root.optJSONArray("songs")
            ?: return BackupParseResult.Error("El archivo no contiene una lista válida de canciones (\"songs\").")

        val tagsArray = root.optJSONArray("tags") ?: JSONArray()

        val parsedTags = mutableListOf<Tag>()
        val seenTagNames = mutableSetOf<String>()
        for (i in 0 until tagsArray.length()) {
            val obj = tagsArray.optJSONObject(i)
                ?: return BackupParseResult.Error("Hay una etiqueta con formato inválido en la posición ${i + 1}.")
            val name = obj.optString("name").trim()
            if (name.isEmpty() || name.length > Tag.MAX_NAME_LENGTH) {
                return BackupParseResult.Error(
                    "La etiqueta #${i + 1} tiene un nombre inválido (debe tener 1 a ${Tag.MAX_NAME_LENGTH} caracteres)."
                )
            }
            if (name.equals(Tag.FAVORITES_NAME, ignoreCase = true)) continue
            if (!seenTagNames.add(name.lowercase())) continue
            val rawId = obj.optString("id").trim().ifEmpty {
                "tag_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            }
            parsedTags.add(
                Tag(
                    id = rawId,
                    name = name,
                    colorIndex = obj.optLong("colorIndex", 0L).coerceIn(0L, 5L),
                    sortOrder = obj.optLong("sortOrder", i.toLong()),
                    systemTag = false
                )
            )
        }

        val parsedSongs = mutableListOf<Song>()
        val now = Timestamp(Date())
        for (i in 0 until songsArray.length()) {
            val obj = songsArray.optJSONObject(i)
                ?: return BackupParseResult.Error("Hay una canción con formato inválido en la posición ${i + 1}.")
            val title = obj.optString("title").trim()
            val content = obj.optString("content").trim()
            if (title.isEmpty() || title.length > 150) {
                return BackupParseResult.Error("La canción #${i + 1} tiene un título inválido.")
            }
            if (content.isEmpty() || content.length > 25000) {
                return BackupParseResult.Error("La canción \"$title\" tiene acordes vacíos o demasiado extensos.")
            }
            val rawSpelling = obj.optString("spellingPreference", AccidentalSpelling.AUTO.name)
            val spelling = AccidentalSpelling.entries.firstOrNull { it.name == rawSpelling }
                ?: AccidentalSpelling.AUTO

            val tagIds = mutableListOf<String>()
            val tagIdArr = obj.optJSONArray("tagIds")
            if (tagIdArr != null) {
                for (j in 0 until tagIdArr.length()) {
                    val tid = tagIdArr.optString(j).trim()
                    if (tid.isNotEmpty()) tagIds.add(tid)
                }
            }
            val isFavorite = obj.optBoolean("favorite", false) || tagIds.contains(Tag.FAVORITES_ID)
            if (isFavorite && !tagIds.contains(Tag.FAVORITES_ID)) {
                tagIds.add(Tag.FAVORITES_ID)
            }

            val rawId = obj.optString("id").trim().ifEmpty {
                "imp_${UUID.randomUUID().toString().replace("-", "").take(14)}"
            }

            parsedSongs.add(
                Song(
                    id = rawId,
                    title = title,
                    artist = obj.optString("artist").trim().take(120),
                    originalKey = obj.optString("originalKey", "C").trim().ifEmpty { "C" }.take(10),
                    timeSignature = obj.optString("timeSignature", "4/4").trim().ifEmpty { "4/4" }.take(12),
                    tempoBpm = obj.optLong("tempoBpm", 0L).coerceIn(0L, 300L),
                    content = content,
                    preferredSemitones = obj.optLong("preferredSemitones", 0L).coerceIn(-11L, 11L),
                    spellingPreference = spelling.name,
                    favorite = isFavorite,
                    tagIds = tagIds.distinct().take(Tag.MAX_TAGS_PER_SONG),
                    createdAt = now,
                    updatedAt = now
                )
            )
        }

        return BackupParseResult.Success(
            BackupPayload(
                version = version,
                exportedAt = root.optString("exportedAt", ""),
                songs = parsedSongs,
                tags = parsedTags
            )
        )
    }

    fun buildPreview(
        payload: BackupPayload,
        existingSongs: List<Song>,
        existingTags: List<Tag>
    ): BackupImportPreview {
        val existingSongKeys = existingSongs.map { songDedupKey(it) }.toSet()
        val existingTagNames = existingTags
            .filterNot { it.systemTag || it.id == Tag.FAVORITES_ID }
            .map { it.name.trim().lowercase() }
            .toSet()

        val dupSongs = payload.songs.count { songDedupKey(it) in existingSongKeys }
        val newSongs = payload.songs.size - dupSongs

        val dupTags = payload.tags.count { it.name.trim().lowercase() in existingTagNames }
        val newTags = payload.tags.size - dupTags

        return BackupImportPreview(
            payload = payload,
            newSongsCount = newSongs,
            duplicateSongsCount = dupSongs,
            newTagsCount = newTags,
            duplicateTagsCount = dupTags
        )
    }

    fun songDedupKey(song: Song): String =
        "${song.title.trim().lowercase()}|${song.artist.trim().lowercase()}"
}
