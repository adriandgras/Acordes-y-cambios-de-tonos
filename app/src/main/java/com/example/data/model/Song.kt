package com.example.data.model

import androidx.annotation.Keep
import com.example.domain.chord.AccidentalSpelling
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class Song(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val artist: String = "",
    val originalKey: String = "C",
    val timeSignature: String = "4/4",
    val tempoBpm: Long = 0L,
    val content: String = "",
    val preferredSemitones: Long = 0L,
    val spellingPreference: String = AccidentalSpelling.AUTO.name,
    val favorite: Boolean = false,
    val tagIds: List<String> = emptyList(),
    val singerKeys: Map<String, String> = emptyMap(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedSpelling(): AccidentalSpelling =
        enumValues<AccidentalSpelling>().firstOrNull { it.name == spellingPreference }
            ?: AccidentalSpelling.AUTO

    /**
     * Returns all tags assigned to this song, keeping legacy `favorite == true`
     * seamlessly compatible with the special [Tag.FAVORITES_ID] tag.
     */
    fun effectiveTagIds(): Set<String> {
        val result = tagIds.toMutableSet()
        if (favorite) result.add(Tag.FAVORITES_ID)
        return result
    }

    fun hasTag(tagId: String): Boolean {
        return if (tagId == Tag.FAVORITES_ID) {
            favorite || tagIds.contains(Tag.FAVORITES_ID)
        } else {
            tagIds.contains(tagId)
        }
    }

    fun sortedSingerKeys(): List<Pair<String, String>> =
        singerKeys.entries
            .filter { it.key.isNotBlank() && it.value.isNotBlank() }
            .map { it.key.trim() to it.value.trim() }
            .sortedBy { it.first.lowercase() }

    fun matchesSingerQuery(lowerQuery: String): Boolean =
        singerKeys.any { (singer, key) ->
            singer.lowercase().contains(lowerQuery) || key.lowercase().contains(lowerQuery)
        }

    companion object {
        const val MAX_SINGER_KEYS = 20
        const val MAX_SINGER_NAME_LENGTH = 30
    }
}

object SampleWorshipSong {
    const val TITLE = "Mas El Dios de toda Gracia / Quiero levantar mis manos"
    const val ARTIST = "Marcos Witt"
    const val ORIGINAL_KEY = "A"
    const val TIME_SIGNATURE = "4/4"
    const val TEMPO_BPM = 72L

    val CONTENT = """
        *Intro*
        A | Gsus4 | D | Esus4 E |

        *Verso 1 (mas el Dios…)*
        A | F#m | D | Esus4 E |

        F#m | A F#m | D | Esus4 E |

        *Coro 1 (a Él sea la Gloria…)*
        D | A F#m | D | A/C# F#m |

        D Bm7 | Esus4 E |

        *Intro (Amén)*
        A | Gsus4 | D | Esus4 E |

        *Verso 2 (quiero levantar…)*
        A | C#m| F# F#7 | Bm7 |

        F# F#7 | Bm7 | D E | A(3t) G#m |

        *(Padre solo a ti ofrezco)*
        F#m | Bm | C#m | F# F#7 |

        *(y me postro…)*
        Bm | Esus4 E | Bm7 | E |

        *Coro 2 (Hijo de Dios..)*
        A | C#m | Em F# | Bm7 |

        Dm | A  E/G#  F#m7(2t) |

        *(la Honra y Honor)*
        Bm7  A/C#  D  B7 | E |

        *(Hijo de Dios)*
        A | C#m | Em F# | Bm7 |

        Dm | A F#m7 | Bm7 A E(2t) |

        *Solo Guitarra (sube de tono)*
        A/C# | D#dis | Bm7 A/C# | Cm7 Fsus4 |

        *Coro 2 (Hijo de Dios..)*
        Bb | Dm | Fm7 Bb | D# | Cm7 | Bb Gm |

        *(la Honra y Honor)*
        Cm7  Bb/D  D#  C | G# F7 |

        *Hijo de Dios..*
        Bb | Dm | F7 Bb | D# | Cm |

        Bb Gm | Cm7 F7 | Gm7 F7 | Cm7 D#m |

        *(Toda la gloria)*
        Bb Gm | Cm F(4t) | Bb

        *Coro 1 (a Él sea la Gloria…)*
        D# | Bb | D# | Gm | D#7 | F |

        D# | Dm7 Gm | D# | Bb Gm |

        *(Por los Siglos)*
        D# Cm7 | Fsus4 F |

        *Final*
        Bb | G# | D# | Fsus4 F | Bb |
    """.trimIndent()
}
