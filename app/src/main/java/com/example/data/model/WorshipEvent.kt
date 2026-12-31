package com.example.data.model

import androidx.annotation.Keep
import com.example.domain.chord.AccidentalSpelling
import com.example.domain.chord.ChordTransposer
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

/**
 * A song slot inside a [WorshipEvent] with its own independent key/transposition.
 * Modifying this never updates the underlying [Song] in the songbook, and vice versa.
 */
@Keep
@IgnoreExtraProperties
data class EventSongItem(
    val id: String = "",
    val songId: String = "",
    val targetKey: String = "C",
    val semitones: Long = 0L,
    val spellingPreference: String = AccidentalSpelling.AUTO.name,
    val singerName: String = "",
    val sortOrder: Long = 0L
) {
    fun resolvedSpelling(): AccidentalSpelling =
        enumValues<AccidentalSpelling>().firstOrNull { it.name == spellingPreference }
            ?: AccidentalSpelling.AUTO

    /**
     * Computes the exact semitone shift from [originalKey] to this event slot's independent [targetKey].
     * Falls back to stored [semitones] only if key parsing fails.
     */
    fun computeSemitonesFrom(originalKey: String): Int {
        val computed = ChordTransposer.semitoneDistance(originalKey, targetKey)
        return computed ?: semitones.toInt().coerceIn(-11, 11)
    }

    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "id" to id,
        "songId" to songId,
        "targetKey" to targetKey.trim().ifEmpty { "C" }.take(10),
        "semitones" to semitones.coerceIn(-11L, 11L),
        "spellingPreference" to resolvedSpelling().name,
        "singerName" to singerName.trim().take(Song.MAX_SINGER_NAME_LENGTH),
        "sortOrder" to sortOrder.coerceIn(0L, 1000L)
    )
}

@Keep
@IgnoreExtraProperties
data class WorshipEvent(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val dateText: String = "",
    val notes: String = "",
    val items: List<EventSongItem> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun sortedItems(): List<EventSongItem> = items.sortedBy { it.sortOrder }

    companion object {
        const val MAX_NAME_LENGTH = 80
        const val MAX_DATE_LENGTH = 40
        const val MAX_NOTES_LENGTH = 400
        const val MAX_ITEMS = 50
    }
}
