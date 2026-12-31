package com.example.ui.events

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.WorshipEvent
import com.example.ui.components.ExpressiveSectionSurface
import com.example.ui.components.ExpressiveTopContentSpacer
import com.example.ui.components.ExpressiveTopHeader
import com.example.ui.components.expressiveHairlineBorder
import com.example.ui.components.floatingBottomInset
import com.example.ui.components.verticalFadeMask

@Composable
fun EventsScreen(
    viewModel: EventsViewModel,
    onBack: () -> Unit,
    onOpenEvent: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val events by viewModel.events.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val isScrolled by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 12
        }
    }

    var showCreateDialog by remember { mutableStateOf(false) }
    var editingEvent by remember { mutableStateOf<WorshipEvent?>(null) }
    var deletingEvent by remember { mutableStateOf<WorshipEvent?>(null) }

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .align(Alignment.TopCenter)
                .verticalFadeMask(topFadeHeight = 84.dp, bottomFadeHeight = 28.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                bottom = 116.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "top_spacer") {
                ExpressiveTopContentSpacer(extraHeight = 76.dp)
            }

            item(key = "isolation_info") {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(22.dp),
                    border = expressiveHairlineBorder(0.28f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Event,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Cada evento guarda sus propios tonos sin modificar tu cancionero.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            if (events.isEmpty()) {
                item(key = "empty_events") {
                    ExpressiveSectionSurface(
                        shape = RoundedCornerShape(28.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = expressiveHairlineBorder(0.38f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 44.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CalendarMonth,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(56.dp)
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "Aún no tienes eventos",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Crea un culto, vigilia o ensayo para elegir canciones con tonos específicos solo para esa fecha.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                items(events, key = { it.id }) { event ->
                    EventCard(
                        event = event,
                        onClick = { onOpenEvent(event.id) },
                        onEdit = { editingEvent = event },
                        onDelete = { deletingEvent = event }
                    )
                }
            }
        }

        ExpressiveTopHeader(
            title = "Eventos",
            subtitle = if (events.isEmpty()) "Tonos independientes" else "${events.size} ${if (events.size == 1) "evento" else "eventos"}",
            isScrolled = isScrolled,
            onBack = onBack,
            backTestTag = "events_back_button",
            backContentDescription = "Volver",
            modifier = Modifier.align(Alignment.TopCenter)
        )

        ExtendedFloatingActionButton(
            onClick = { showCreateDialog = true },
            shape = CircleShape,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            elevation = FloatingActionButtonDefaults.elevation(
                defaultElevation = 2.dp,
                pressedElevation = 3.dp
            ),
            icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
            text = { Text("Nuevo evento") },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(end = 18.dp, bottom = 18.dp)
                .testTag("events_new_button")
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .floatingBottomInset(extraBottom = 86.dp)
                .padding(horizontal = 16.dp)
        )
    }

    if (showCreateDialog) {
        EventFormDialog(
            title = "Nuevo evento",
            confirmLabel = "Crear",
            initialName = "",
            initialDate = "",
            initialNotes = "",
            onDismiss = { showCreateDialog = false },
            onSave = { name, dateText, notes ->
                showCreateDialog = false
                viewModel.createEvent(name, dateText, notes) { newId ->
                    onOpenEvent(newId)
                }
            }
        )
    }

    editingEvent?.let { target ->
        EventFormDialog(
            title = "Editar evento",
            confirmLabel = "Guardar",
            initialName = target.name,
            initialDate = target.dateText,
            initialNotes = target.notes,
            onDismiss = { editingEvent = null },
            onSave = { name, dateText, notes ->
                editingEvent = null
                viewModel.updateEvent(target.id, name, dateText, notes)
            }
        )
    }

    deletingEvent?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingEvent = null },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("¿Eliminar evento?") },
            text = {
                Text("Se eliminará \"${target.name}\". Las canciones del cancionero no se borrarán ni cambiarán de tono.")
            },
            dismissButton = {
                TextButton(onClick = { deletingEvent = null }) { Text("Cancelar") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        deletingEvent = null
                        viewModel.deleteEvent(target.id)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_delete_event_button")
                ) {
                    Text("Eliminar")
                }
            }
        )
    }
}

@Composable
private fun EventCard(
    event: WorshipEvent,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val shape = RoundedCornerShape(24.dp)
    ExpressiveSectionSurface(
        shape = shape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        border = expressiveHairlineBorder(0.4f),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onClick)
            .testTag("event_card_${event.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Event,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = event.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (event.dateText.isNotBlank()) {
                    Text(
                        text = event.dateText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "${event.items.size} ${if (event.items.size == 1) "canción" else "canciones"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(
                onClick = onEdit,
                modifier = Modifier.testTag("event_edit_${event.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = "Editar evento"
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("event_delete_${event.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = "Eliminar evento",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
fun EventFormDialog(
    title: String,
    confirmLabel: String,
    initialName: String,
    initialDate: String,
    initialNotes: String,
    onDismiss: () -> Unit,
    onSave: (name: String, dateText: String, notes: String) -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var dateText by remember(initialDate) { mutableStateOf(initialDate) }
    var notes by remember(initialNotes) { mutableStateOf(initialNotes) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.imePadding(),
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= WorshipEvent.MAX_NAME_LENGTH) name = it },
                    label = { Text("Nombre del evento *") },
                    placeholder = { Text("Ej. Culto domingo mañana") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("event_name_input")
                )
                OutlinedTextField(
                    value = dateText,
                    onValueChange = { if (it.length <= WorshipEvent.MAX_DATE_LENGTH) dateText = it },
                    label = { Text("Fecha (opcional)") },
                    placeholder = { Text("Ej. Domingo 5 ene") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("event_date_input")
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { if (it.length <= WorshipEvent.MAX_NOTES_LENGTH) notes = it },
                    label = { Text("Notas (opcional)") },
                    placeholder = { Text("Observaciones del servicio o ensayo") },
                    maxLines = 3,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("event_notes_input")
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, dateText, notes) },
                enabled = name.trim().isNotEmpty(),
                modifier = Modifier.testTag("event_form_save_button")
            ) {
                Text(confirmLabel)
            }
        }
    )
}
