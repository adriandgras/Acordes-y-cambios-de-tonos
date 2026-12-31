package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.Tag
import com.example.ui.theme.tagColorsForIndex

/**
 * Reusable Material You 3 interactive card with explicit hover, focus, pressed, and ripple states.
 */
@Composable
fun M3InteractiveCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()

    val containerColor by animateColorAsState(
        targetValue = when {
            isPressed -> MaterialTheme.colorScheme.surfaceContainerHigh
            isHovered || isFocused -> MaterialTheme.colorScheme.surfaceContainer
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        label = "cardContainerColor"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isFocused -> MaterialTheme.colorScheme.primary
            isHovered -> MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
            else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)
        },
        label = "cardBorderColor"
    )
    val tonalElevation by animateDpAsState(
        targetValue = if (isHovered || isFocused) 1.dp else 0.dp,
        label = "cardElevation"
    )

    Surface(
        shape = shape,
        color = containerColor,
        tonalElevation = tonalElevation,
        shadowElevation = 0.dp,
        border = BorderStroke(if (isFocused) 1.5.dp else 1.dp, borderColor),
        modifier = modifier
            .clip(shape)
            .hoverable(interactionSource)
            .focusable(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                onClick = onClick
            )
    ) {
        content()
    }
}

@Composable
fun OfflineModeBanner(
    modifier: Modifier = Modifier,
    text: String = "Modo offline · Datos guardados localmente"
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = CircleShape,
        border = expressiveHairlineBorder(0.28f),
        modifier = modifier
            .fillMaxWidth()
            .testTag("offline_mode_banner")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

@Composable
fun TagPill(
    tag: Tag,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = tagColorsForIndex(tag.colorIndex)
    Surface(
        color = bg,
        shape = RoundedCornerShape(50),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (tag.systemTag || tag.id == Tag.FAVORITES_ID) {
                Icon(
                    imageVector = Icons.Rounded.Favorite,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(12.dp)
                )
            }
            Text(
                text = tag.name,
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun SignOutConfirmationDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("¿Cerrar sesión?") },
        text = {
            Text(
                "Volverás a la pantalla de inicio de sesión. Tus canciones en la nube permanecerán seguras en tu cuenta."
            )
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_sign_out_button")
            ) {
                Text("Cancelar")
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.testTag("confirm_sign_out_button")
            ) {
                Text("Cerrar sesión")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AssignTagsDialog(
    songTitle: String,
    allTags: List<Tag>,
    initialSelectedIds: Set<String>,
    onDismiss: () -> Unit,
    onSave: (Set<String>) -> Unit
) {
    var selected by remember(initialSelectedIds) { mutableStateOf(initialSelectedIds) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.imePadding(),
        title = { Text("Etiquetas de canción") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = songTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp)
                        .verticalFadeMask(topFadeHeight = 16.dp, bottomFadeHeight = 16.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    val displayedTags = listOf(Tag.favoritesVirtualTag()) + allTags.filterNot {
                        it.id == Tag.FAVORITES_ID || it.systemTag
                    }
                    displayedTags.forEach { tag ->
                        val isSelected = selected.contains(tag.id)
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                selected = if (isSelected) selected - tag.id else selected + tag.id
                            },
                            leadingIcon = {
                                if (tag.id == Tag.FAVORITES_ID) {
                                    Icon(
                                        Icons.Rounded.Favorite,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else if (isSelected) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            },
                            label = { Text(tag.name) }
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
        confirmButton = {
            Button(
                onClick = { onSave(selected) },
                modifier = Modifier.testTag("save_song_tags_button")
            ) {
                Text("Guardar")
            }
        }
    )
}

@Composable
fun TagManagerDialog(
    tags: List<Tag>,
    onCreateTag: (name: String, colorIndex: Long) -> Unit,
    onUpdateTag: (tagId: String, name: String, colorIndex: Long) -> Unit,
    onDeleteTag: (tagId: String) -> Unit,
    onReorderTags: (orderedIds: List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var editingTag by remember { mutableStateOf<Tag?>(null) }
    var showForm by remember { mutableStateOf(false) }
    var tagPendingDelete by remember { mutableStateOf<Tag?>(null) }

    val customTags = remember(tags) {
        tags.filterNot { it.systemTag || it.id == Tag.FAVORITES_ID }
            .sortedBy { it.sortOrder }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.imePadding(),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.Label, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Gestionar etiquetas")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Built-in special tag row
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TagPill(tag = Tag.favoritesVirtualTag())
                        Text(
                            text = "Especial",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider()

                if (customTags.isEmpty()) {
                    Text(
                        text = "Aún no tienes etiquetas personalizadas. Crea etiquetas como \"Domingo\", \"Adoración\" o \"Jóvenes\".",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalFadeMask(topFadeHeight = 16.dp, bottomFadeHeight = 16.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        customTags.forEachIndexed { index, tag ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                TagPill(tag = tag)
                            }
                            IconButton(
                                onClick = {
                                    if (index > 0) {
                                        val mutable = customTags.map { it.id }.toMutableList()
                                        val tmp = mutable[index - 1]
                                        mutable[index - 1] = mutable[index]
                                        mutable[index] = tmp
                                        onReorderTags(mutable)
                                    }
                                },
                                enabled = index > 0,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.ArrowUpward,
                                    contentDescription = "Subir etiqueta",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (index < customTags.lastIndex) {
                                        val mutable = customTags.map { it.id }.toMutableList()
                                        val tmp = mutable[index + 1]
                                        mutable[index + 1] = mutable[index]
                                        mutable[index] = tmp
                                        onReorderTags(mutable)
                                    }
                                },
                                enabled = index < customTags.lastIndex,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.ArrowDownward,
                                    contentDescription = "Bajar etiqueta",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    editingTag = tag
                                    showForm = true
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Edit,
                                    contentDescription = "Editar etiqueta",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { tagPendingDelete = tag },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Eliminar etiqueta",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = {
                        editingTag = null
                        showForm = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_tag_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Nueva etiqueta")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Listo") }
        }
    )

    if (showForm) {
        TagEditDialog(
            initialTag = editingTag,
            onDismiss = { showForm = false },
            onSave = { name, colorIdx ->
                val target = editingTag
                if (target == null) {
                    onCreateTag(name, colorIdx)
                } else {
                    onUpdateTag(target.id, name, colorIdx)
                }
                showForm = false
            }
        )
    }

    tagPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { tagPendingDelete = null },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("¿Eliminar etiqueta?") },
            text = {
                Text(
                    "Se eliminará \"${target.name}\" y se quitará de todas las canciones que la tengan asignada."
                )
            },
            dismissButton = {
                TextButton(onClick = { tagPendingDelete = null }) { Text("Cancelar") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteTag(target.id)
                        tagPendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Eliminar")
                }
            }
        )
    }
}

@Composable
private fun TagEditDialog(
    initialTag: Tag?,
    onDismiss: () -> Unit,
    onSave: (name: String, colorIndex: Long) -> Unit
) {
    var name by remember(initialTag) { mutableStateOf(initialTag?.name ?: "") }
    var colorIndex by remember(initialTag) { mutableLongStateOf(initialTag?.colorIndex ?: 0L) }
    val trimmed = name.trim()
    val valid = trimmed.length in 1..Tag.MAX_NAME_LENGTH &&
        !trimmed.equals(Tag.FAVORITES_NAME, ignoreCase = true)

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.imePadding(),
        title = { Text(if (initialTag == null) "Nueva etiqueta" else "Editar etiqueta") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(Tag.MAX_NAME_LENGTH) },
                    label = { Text("Nombre") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tag_name_input")
                )
                Text(
                    text = "Color",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    (0L..5L).forEach { idx ->
                        val (bg, fg) = tagColorsForIndex(idx)
                        val selected = colorIndex == idx
                        Surface(
                            shape = CircleShape,
                            color = bg,
                            border = if (selected) {
                                BorderStroke(2.5.dp, MaterialTheme.colorScheme.primary)
                            } else {
                                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(34.dp)
                                .clip(CircleShape)
                                .clickable { colorIndex = idx }
                        ) {
                            if (selected) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = "Color seleccionado",
                                        tint = fg,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
        confirmButton = {
            Button(
                onClick = { onSave(trimmed, colorIndex) },
                enabled = valid,
                modifier = Modifier.testTag("save_tag_button")
            ) {
                Text("Guardar")
            }
        }
    )
}
