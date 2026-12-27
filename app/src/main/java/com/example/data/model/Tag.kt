package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class Tag(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val colorIndex: Long = 0L,
    val sortOrder: Long = 0L,
    val systemTag: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    companion object {
        const val FAVORITES_ID = "fav_system_tag"
        const val FAVORITES_NAME = "Favoritos"
        const val MAX_NAME_LENGTH = 40
        const val MAX_TAGS_PER_SONG = 20

        fun favoritesVirtualTag(userId: String = ""): Tag = Tag(
            id = FAVORITES_ID,
            userId = userId,
            name = FAVORITES_NAME,
            colorIndex = 2L, // Terracotta accent
            sortOrder = -1L,
            systemTag = true
        )
    }
}
