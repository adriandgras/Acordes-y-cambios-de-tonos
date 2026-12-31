package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.Song
import com.example.ui.theme.JetBrainsMonoFontFamily

private val CHROMATIC_KEY_OPTIONS = listOf(
    "C", "C#", "Db", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B"
)

/**
 * Dialog to manage per-singer key tags on a single song (e.g. María -> G, Carlos -> D)
 * without duplicating the song chart.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SingerKeysDialog(
    songTitle: String,
    currentKey: String,
    initialSingerKeys: Map<String, String>,
    knownSingerNames: List<String>,
    onSave: (Map<String, String>) -> Unit,
    onDismiss: () -> Unit
) {
    var draftMap by remember(initialSingerKeys) { mutableStateOf(initialSingerKeys.toMutableMap()) }
    var singerNameInput by remember { mutableStateOf("") }
    var selectedKeyInput by remember(currentKey) { mutableStateOf(currentKey) }

    val sortedEntries = remember(draftMap) {
        draftMap.entries
            .map { it.key to it.value }
            .sortedBy { it.first.lowercase() }
    }

    val suggestions = remember(knownSingerNames, draftMap) {
        val existingLower = draftMap.keys.map { it.trim().lowercase() }.toSet()
        knownSingerNames
            .filter { it.isNotBlank() && it.trim().lowercase() !in existingLower }
            .distinctBy { it.trim().lowercase() }
            .sortedBy { it.lowercase() }
            .take(8)
    }

    val keySuffix = remember(currentKey) {
        if (currentKey.endsWith("m") && !currentKey.endsWith("maj")) "m" else ""
    }

    fun upsertSinger() {
        val cleanName = singerNameInput.trim().take(Song.MAX_SINGER_NAME_LENGTH)
        val cleanKey = selectedKeyInput.trim().take(10)
        if (cleanName.isEmpty() || cleanKey.isEmpty()) return

        val next = draftMap.toMutableMap()
        // Replace case-insensitive duplicate key so "maría" updates "María"
        val existingKey = next.keys.firstOrNull { it.equals(cleanName, ignoreCase = true) }
        if (existingKey != null && existingKey != cleanName) {
            next.remove(existingKey)
        }
        next[cleanName] = cleanKey
        draftMap = next.entries.take(Song.MAX_SINGER_KEYS).associate { it.key to it.value }.toMutableMap()
        singerNameInput = ""
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.imePadding(),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Tonos por cantante")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalFadeMask(topFadeHeight = 16.dp, bottomFadeHeight = 16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = songTitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Existing singer assignments
                if (sortedEntries.isEmpty()) {
                    Text(
                        text = "Aún no hay cantantes etiquetados en esta canción.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        sortedEntries.forEach { (singer, key) ->
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = expressiveHairlineBorder(0.32f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = singer,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = key,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            val next = draftMap.toMutableMap()
                                            next.remove(singer)
                                            draftMap = next
                                        },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = "Quitar $singer",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()

                Text(
                    text = "Agregar o actualizar cantante",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )

                OutlinedTextField(
                    value = singerNameInput,
                    onValueChange = { singerNameInput = it.take(Song.MAX_SINGER_NAME_LENGTH) },
                    label = { Text("Nombre del cantante") },
                    placeholder = { Text("Ej. María, Carlos…") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("singer_name_input")
                )

                if (suggestions.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        suggestions.forEach { name ->
                            AssistChip(
                                onClick = { singerNameInput = name },
                                label = { Text(name) }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Tono: $selectedKeyInput",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(
                        onClick = { selectedKeyInput = currentKey },
                        modifier = Modifier.testTag("singer_use_current_key_button")
                    ) {
                        Text("Usar actual ($currentKey)")
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CHROMATIC_KEY_OPTIONS.forEach { baseKey ->
                        val option = "$baseKey$keySuffix"
                        FilterChip(
                            selected = selectedKeyInput.equals(option, ignoreCase = true),
                            onClick = { selectedKeyInput = option },
                            label = {
                                Text(
                                    text = option,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        )
                    }
                }

                OutlinedButton(
                    onClick = ::upsertSinger,
                    enabled = singerNameInput.isNotBlank() && selectedKeyInput.isNotBlank() &&
                        (draftMap.size < Song.MAX_SINGER_KEYS || draftMap.keys.any { it.equals(singerNameInput.trim(), ignoreCase = true) }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_singer_key_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Añadir a la lista")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
        confirmButton = {
            Button(
                onClick = {
                    // Also save pending input if user typed a singer and tapped Guardar directly
                    if (singerNameInput.isNotBlank()) upsertSinger()
                    onSave(draftMap.toMap())
                },
                modifier = Modifier.testTag("save_singer_keys_button")
            ) {
                Text("Guardar")
            }
        }
    )
}

@Composable
fun SingerKeyPill(
    singer: String,
    keyName: String,
    isActive: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (isActive) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.secondaryContainer
        },
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Mic,
                contentDescription = null,
                tint = if (isActive) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                },
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = singer,
                style = MaterialTheme.typography.labelSmall,
                color = if (isActive) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                }
            )
            Text(
                text = keyName,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                color = if (isActive) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.primary
                }
            )
        }
    }
}
