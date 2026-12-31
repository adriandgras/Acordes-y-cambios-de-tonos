package com.example.data.lan

import com.example.data.model.Song
import com.example.data.model.Tag
import com.example.domain.chord.AccidentalSpelling
import com.example.domain.chord.ChordTransposer
import org.json.JSONArray
import org.json.JSONObject

const val DEFAULT_LAN_PORT = 8765
const val DISCOVERY_UDP_PORT = 8766
const val DISCOVERY_MAGIC = "ACORDES_LAN_V1"
const val LAN_PROTOCOL_VERSION = 1

data class LanSongSummary(
    val id: String,
    val title: String,
    val artist: String,
    val originalKey: String,
    val timeSignature: String,
    val tempoBpm: Long = 0L,
    val preferredSemitones: Long = 0L,
    val spellingPreference: String = AccidentalSpelling.AUTO.name,
    val folders: List<String> = emptyList()
)

data class LanActiveSong(
    val id: String,
    val title: String,
    val artist: String,
    val originalKey: String,
    val timeSignature: String,
    val tempoBpm: Long = 0L,
    val currentKey: String,
    val semitones: Int,
    val spelling: String,
    val rawContent: String,
    val transposedContent: String,
    val updatedAtMillis: Long
)

data class LanRoomSnapshot(
    val roomName: String,
    val moderatorName: String,
    val protocolVersion: Int = LAN_PROTOCOL_VERSION,
    val activeSong: LanActiveSong? = null,
    val songs: List<LanSongSummary> = emptyList(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class LanDiscoveredRoom(
    val host: String,
    val port: Int,
    val roomName: String,
    val moderatorName: String,
    val pinRequired: Boolean,
    val songCount: Int,
    val activeSongTitle: String?,
    val lastSeenMillis: Long = System.currentTimeMillis()
)

data class LanSongFull(
    val id: String,
    val title: String,
    val artist: String,
    val originalKey: String,
    val timeSignature: String,
    val tempoBpm: Long,
    val content: String,
    val preferredSemitones: Long,
    val spellingPreference: String,
    val folders: List<String>
)

object LocalLanProtocol {

    fun buildActiveSong(
        song: Song,
        semitones: Int,
        spelling: AccidentalSpelling,
        updatedAtMillis: Long = System.currentTimeMillis()
    ): LanActiveSong {
        val currentKey = ChordTransposer.transposeKeyName(song.originalKey, semitones, spelling)
        val transposed = ChordTransposer.transposeChartText(
            content = song.content,
            semitones = semitones,
            originalKey = song.originalKey,
            spelling = spelling
        )
        return LanActiveSong(
            id = song.id,
            title = song.title,
            artist = song.artist,
            originalKey = song.originalKey,
            timeSignature = song.timeSignature,
            tempoBpm = song.tempoBpm,
            currentKey = currentKey,
            semitones = semitones,
            spelling = spelling.name,
            rawContent = song.content,
            transposedContent = transposed,
            updatedAtMillis = updatedAtMillis
        )
    }

    fun toSummary(song: Song, tagsById: Map<String, Tag>): LanSongSummary {
        val folderNames = song.effectiveTagIds().mapNotNull { tagsById[it]?.name }
        return LanSongSummary(
            id = song.id,
            title = song.title,
            artist = song.artist,
            originalKey = song.originalKey,
            timeSignature = song.timeSignature,
            tempoBpm = song.tempoBpm,
            preferredSemitones = song.preferredSemitones,
            spellingPreference = song.spellingPreference,
            folders = folderNames
        )
    }

    fun toFullSong(song: Song, tagsById: Map<String, Tag>): LanSongFull = LanSongFull(
        id = song.id,
        title = song.title,
        artist = song.artist,
        originalKey = song.originalKey,
        timeSignature = song.timeSignature,
        tempoBpm = song.tempoBpm,
        content = song.content,
        preferredSemitones = song.preferredSemitones,
        spellingPreference = song.spellingPreference,
        folders = song.effectiveTagIds().mapNotNull { tagsById[it]?.name }
    )

    fun encodeRoomSnapshot(snapshot: LanRoomSnapshot): String {
        val root = JSONObject().apply {
            put("roomName", snapshot.roomName)
            put("moderatorName", snapshot.moderatorName)
            put("protocolVersion", snapshot.protocolVersion)
            put("updatedAtMillis", snapshot.updatedAtMillis)
            put("activeSong", snapshot.activeSong?.let(::encodeActiveSongJson) ?: JSONObject.NULL)
            val songsArray = JSONArray()
            snapshot.songs.forEach { s ->
                songsArray.put(
                    JSONObject().apply {
                        put("id", s.id)
                        put("title", s.title)
                        put("artist", s.artist)
                        put("originalKey", s.originalKey)
                        put("timeSignature", s.timeSignature)
                        put("tempoBpm", s.tempoBpm)
                        put("preferredSemitones", s.preferredSemitones)
                        put("spellingPreference", s.spellingPreference)
                        put("folders", JSONArray(s.folders))
                    }
                )
            }
            put("songs", songsArray)
        }
        return root.toString()
    }

    fun decodeRoomSnapshot(json: String): LanRoomSnapshot {
        val root = JSONObject(json)
        val activeObj = root.optJSONObject("activeSong")
        val songsArr = root.optJSONArray("songs") ?: JSONArray()
        val songs = buildList {
            for (i in 0 until songsArr.length()) {
                val obj = songsArr.optJSONObject(i) ?: continue
                val foldersArr = obj.optJSONArray("folders") ?: JSONArray()
                val folders = buildList {
                    for (j in 0 until foldersArr.length()) {
                        val name = foldersArr.optString(j)
                        if (name.isNotBlank()) add(name)
                    }
                }
                add(
                    LanSongSummary(
                        id = obj.optString("id"),
                        title = obj.optString("title"),
                        artist = obj.optString("artist"),
                        originalKey = obj.optString("originalKey", "C"),
                        timeSignature = obj.optString("timeSignature", "4/4"),
                        tempoBpm = obj.optLong("tempoBpm", 0L),
                        preferredSemitones = obj.optLong("preferredSemitones", 0L),
                        spellingPreference = obj.optString("spellingPreference", AccidentalSpelling.AUTO.name),
                        folders = folders
                    )
                )
            }
        }
        return LanRoomSnapshot(
            roomName = root.optString("roomName", "Sala de Alabanza"),
            moderatorName = root.optString("moderatorName", "Moderador"),
            protocolVersion = root.optInt("protocolVersion", LAN_PROTOCOL_VERSION),
            activeSong = activeObj?.let(::decodeActiveSongJson),
            songs = songs,
            updatedAtMillis = root.optLong("updatedAtMillis", 0L)
        )
    }

    fun encodeFullSong(song: LanSongFull): String = JSONObject().apply {
        put("id", song.id)
        put("title", song.title)
        put("artist", song.artist)
        put("originalKey", song.originalKey)
        put("timeSignature", song.timeSignature)
        put("tempoBpm", song.tempoBpm)
        put("content", song.content)
        put("preferredSemitones", song.preferredSemitones)
        put("spellingPreference", song.spellingPreference)
        put("folders", JSONArray(song.folders))
    }.toString()

    fun decodeFullSong(json: String): LanSongFull {
        val obj = JSONObject(json)
        val foldersArr = obj.optJSONArray("folders") ?: JSONArray()
        val folders = buildList {
            for (i in 0 until foldersArr.length()) {
                val name = foldersArr.optString(i)
                if (name.isNotBlank()) add(name)
            }
        }
        return LanSongFull(
            id = obj.optString("id"),
            title = obj.optString("title"),
            artist = obj.optString("artist"),
            originalKey = obj.optString("originalKey", "C"),
            timeSignature = obj.optString("timeSignature", "4/4"),
            tempoBpm = obj.optLong("tempoBpm", 0L),
            content = obj.optString("content"),
            preferredSemitones = obj.optLong("preferredSemitones", 0L),
            spellingPreference = obj.optString("spellingPreference", AccidentalSpelling.AUTO.name),
            folders = folders
        )
    }

    private fun encodeActiveSongJson(song: LanActiveSong): JSONObject = JSONObject().apply {
        put("id", song.id)
        put("title", song.title)
        put("artist", song.artist)
        put("originalKey", song.originalKey)
        put("timeSignature", song.timeSignature)
        put("tempoBpm", song.tempoBpm)
        put("currentKey", song.currentKey)
        put("semitones", song.semitones)
        put("spelling", song.spelling)
        put("rawContent", song.rawContent)
        put("transposedContent", song.transposedContent)
        put("updatedAtMillis", song.updatedAtMillis)
    }

    private fun decodeActiveSongJson(obj: JSONObject): LanActiveSong = LanActiveSong(
        id = obj.optString("id"),
        title = obj.optString("title"),
        artist = obj.optString("artist"),
        originalKey = obj.optString("originalKey", "C"),
        timeSignature = obj.optString("timeSignature", "4/4"),
        tempoBpm = obj.optLong("tempoBpm", 0L),
        currentKey = obj.optString("currentKey", obj.optString("originalKey", "C")),
        semitones = obj.optInt("semitones", 0),
        spelling = obj.optString("spelling", AccidentalSpelling.AUTO.name),
        rawContent = obj.optString("rawContent"),
        transposedContent = obj.optString("transposedContent"),
        updatedAtMillis = obj.optLong("updatedAtMillis", 0L)
    )

    fun encodeDiscoveryBeacon(
        port: Int,
        roomName: String,
        moderatorName: String,
        pinRequired: Boolean,
        songCount: Int,
        activeSongTitle: String?
    ): String = JSONObject().apply {
        put("magic", DISCOVERY_MAGIC)
        put("port", port)
        put("roomName", roomName)
        put("moderatorName", moderatorName)
        put("pinRequired", pinRequired)
        put("songCount", songCount)
        put("activeSongTitle", activeSongTitle ?: JSONObject.NULL)
    }.toString()

    fun decodeDiscoveryBeacon(senderHost: String, payload: String): LanDiscoveredRoom? {
        return runCatching {
            val obj = JSONObject(payload)
            if (obj.optString("magic") != DISCOVERY_MAGIC) return null
            val port = obj.optInt("port", DEFAULT_LAN_PORT)
            if (port !in 1..65535) return null
            LanDiscoveredRoom(
                host = senderHost,
                port = port,
                roomName = obj.optString("roomName", "Sala de Alabanza"),
                moderatorName = obj.optString("moderatorName", "Moderador"),
                pinRequired = obj.optBoolean("pinRequired", false),
                songCount = obj.optInt("songCount", 0),
                activeSongTitle = obj.optString("activeSongTitle").takeIf { it.isNotBlank() && it != "null" },
                lastSeenMillis = System.currentTimeMillis()
            )
        }.getOrNull()
    }
}
