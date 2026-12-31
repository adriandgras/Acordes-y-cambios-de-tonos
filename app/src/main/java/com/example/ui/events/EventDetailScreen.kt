package com.example.ui.events

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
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
import com.example.data.model.EventSongItem
import com.example.data.model.Song
import com.example.domain.chord.ChordTransposer
import com.example.ui.components.ExpressiveSectionSurface
import com.example.ui.components.ExpressiveTopContentSpacer
import com.example.ui.components.ExpressiveTopHeader
import com.example.ui.components.HeaderActionPill
import com.example.ui.components.expressiveHairlineBorder
import com.example.ui.components.floatingBottomInset
import com.example.ui.components.verticalFadeMask

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventDetailScreen(
    viewModel: EventsViewModel,
    eventId: String,
    onBack: () -> Unit,
    onOpenEventSong: (eventId: String, itemId: String, songId: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val events by viewModel.events.collectAsStateWithLifecycle()
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    val event = remember(events, eventId) { events.firstOrNull { it.id == eventId } }
    val songsById = remember(songs) { songs.associateBy { it.id } }
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val isScrolled by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 12
        }
    }

    var showAddSongDialog by remember { mutableStateOf(false) }
    var showEditEventDialog by remember { mutableStateOf(false) }
    var showDeleteEventDialog by remember { mutableStateOf(false) }
    var editingKeyPair by remember { mutableStateOf<Pair<EventSongItem, Song>?>(null) }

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
        if (event == null) {
            Text(
                text = "Evento no encontrado.",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
            )
        } else {
            val orderedItems = remember(event.items) { event.sortedItems() }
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

                item(key = "isolation_banner") {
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
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Tonos independientes: cambiar aquí o dentro del visor del evento no modifica el cancionero.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                if (event.notes.isNotBlank()) {
                    item(key = "event_notes") {
                        Text(
                            text = event.notes,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }

                if (orderedItems.isEmpty()) {
                    item(key = "empty_items") {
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
                                    .padding(horizontal = 24.dp, vertical = 40.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(52.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "Sin canciones todavía",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Toca \"Agregar canción\" para armar el orden y elegir el tono específico de cada canción en este evento.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                } else {
                    itemsIndexed(orderedItems, key = { _, item -> item.id }) { index, item ->
                        val song = songsById[item.songId]
                        EventSongItemCard(
                            index = index,
                            totalCount = orderedItems.size,
                            item = item,
                            song = song,
                            onOpenSong = {
                                if (song != null) {
                                    onOpenEventSong(event.id, item.id, song.id)
                                }
                            },
                            onChangeKey = {
                                if (song != null) {
                                    editingKeyPair = item to song
                                }
                            },
                            onMoveUp = { viewModel.moveItem(event, item.id, -1) },
                            onMoveDown = { viewModel.moveItem(event, item.id, 1) },
                            onRemove = { viewModel.removeItemFromEvent(event, item.id) }
                        )
                    }
                }
            }
        }

        ExpressiveTopHeader(
            title = event?.name ?: "Evento",
            subtitle = event?.dateText?.takeIf { it.isNotBlank() },
            isScrolled = isScrolled,
            onBack = onBack,
            backTestTag = "event_detail_back_button",
            backContentDescription = "Volver",
            modifier = Modifier.align(Alignment.TopCenter),
            actions = {
                if (event != null) {
                    HeaderActionPill(isScrolled = isScrolled) {
                        IconButton(
                            onClick = { showEditEventDialog = true },
                            modifier = Modifier.testTag("event_detail_edit_button")
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Editar evento")
                        }
                        IconButton(
                            onClick = { showDeleteEventDialog = true },
                            modifier = Modifier.testTag("event_detail_delete_button")
                        ) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = "Eliminar evento",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        )

        if (event != null) {
            ExtendedFloatingActionButton(
                onClick = { showAddSongDialog = true },
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                elevation = FloatingActionButtonDefaults.elevation(
                    defaultElevation = 2.dp,
                    pressedElevation = 3.dp
                ),
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("Agregar canción") },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(end = 18.dp, bottom = 18.dp)
                    .testTag("event_add_song_button")
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .floatingBottomInset(extraBottom = 86.dp)
                .padding(horizontal = 16.dp)
        )
    }

    if (showAddSongDialog && event != null) {
        AddSongToEventDialog(
            songs = songs,
            onDismiss = { showAddSongDialog = false },
            onAdd = { song, targetKey, singerName ->
                showAddSongDialog = false
                viewModel.addSongToEvent(event, song, targetKey, singerName)
            }
        )
    }

    editingKeyPair?.let { (item, song) ->
        if (event != null) {
            EventItemKeyDialog(
                song = song,
                initialTargetKey = item.targetKey,
                initialSingerName = item.singerName,
                onDismiss = { editingKeyPair = null },
                onSave = { targetKey, singerName ->
                    editingKeyPair = null
                    viewModel.updateItemKey(event, item, song.originalKey, targetKey, singerName)
                }
            )
        }
    }

    if (showEditEventDialog && event != null) {
        EventFormDialog(
            title = "Editar evento",
            confirmLabel = "Guardar",
            initialName = event.name,
            initialDate = event.dateText,
            initialNotes = event.notes,
            onDismiss = { showEditEventDialog = false },
            onSave = { name, dateText, notes ->
                showEditEventDialog = false
                viewModel.updateEvent(event.id, name, dateText, notes)
            }
        )
    }

    if (showDeleteEventDialog && event != null) {
        AlertDialog(
            onDismissRequest = { showDeleteEventDialog = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("¿Eliminar evento?") },
            text = {
                Text("Se eliminará \"${event.name}\". Tus canciones del cancionero seguirán intactas.")
            },
            dismissButton = {
                TextButton(onClick = { showDeleteEventDialog = false }) { Text("Cancelar") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteEventDialog = false
                        viewModel.deleteEvent(event.id, onDeleted = onBack)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EventSongItemCard(
    index: Int,
    totalCount: Int,
    item: EventSongItem,
    song: Song?,
    onOpenSong: () -> Unit,
    onChangeKey: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit
) {
    val shape = RoundedCornerShape(24.dp)
    ExpressiveSectionSurface(
        shape = shape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        border = expressiveHairlineBorder(0.4f),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(enabled = song != null, onClick = onOpenSong)
            .testTag("event_item_card_${item.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song?.title ?: "Canción eliminada del cancionero",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (song != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
                    )
                    if (song != null) {
                        val meta = buildString {
                            if (song.artist.isNotBlank()) append(song.artist).append(" · ")
                            append("Orig: ").append(song.originalKey)
                        }
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                AssistChip(
                    onClick = onChangeKey,
                    enabled = song != null,
                    shape = CircleShape,
                    label = {
                        Text(
                            text = "Tono: ${item.targetKey}",
                            fontWeight = FontWeight.Bold
                        )
                    },
                    modifier = Modifier.testTag("event_item_key_${item.id}")
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (item.singerName.isNotBlank()) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = item.singerName,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.width(1.dp))
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onMoveUp,
                        enabled = index > 0,
                        modifier = Modifier.testTag("event_item_up_${item.id}")
                    ) {
                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "Subir")
                    }
                    IconButton(
                        onClick = onMoveDown,
                        enabled = index < totalCount - 1,
                        modifier = Modifier.testTag("event_item_down_${item.id}")
                    ) {
                        Icon(Icons.Rounded.ArrowDownward, contentDescription = "Bajar")
                    }
                    IconButton(
                        onClick = onRemove,
                        modifier = Modifier.testTag("event_item_remove_${item.id}")
                    ) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = "Quitar del evento",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddSongToEventDialog(
    songs: List<Song>,
    onDismiss: () -> Unit,
    onAdd: (song: Song, targetKey: String, singerName: String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selectedSong by remember { mutableStateOf<Song?>(null) }
    var selectedKey by remember { mutableStateOf("C") }
    var singerName by remember { mutableStateOf("") }

    val filtered = remember(songs, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) songs
        else songs.filter {
            it.title.lowercase().contains(q) || it.artist.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.imePadding(),
        title = {
            Text(if (selectedSong == null) "Elegir canción" else "Tono para el evento")
        },
        text = {
            val song = selectedSong
            if (song == null) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Buscar por título o artista") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("event_picker_search")
                    )
                    if (filtered.isEmpty()) {
                        Text(
                            text = "No hay canciones disponibles.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp)
                                .verticalFadeMask(topFadeHeight = 16.dp, bottomFadeHeight = 16.dp)
                        ) {
                            itemsIndexed(filtered, key = { _, s -> s.id }) { idx, s ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedSong = s
                                            selectedKey = s.originalKey
                                            singerName = ""
                                        }
                                        .padding(vertical = 10.dp, horizontal = 4.dp)
                                        .testTag("event_picker_song_${s.id}")
                                ) {
                                    Text(
                                        text = s.title,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = buildString {
                                            if (s.artist.isNotBlank()) append(s.artist).append(" · ")
                                            append("Original: ").append(s.originalKey)
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (idx < filtered.lastIndex) HorizontalDivider()
                            }
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = song.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Original: ${song.originalKey}. Este tono solo aplica dentro del evento.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val singerPresets = remember(song) { song.sortedSingerKeys() }
                    if (singerPresets.isNotEmpty()) {
                        Text(
                            text = "Atajos por cantante",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            singerPresets.forEach { (singer, key) ->
                                FilterChip(
                                    selected = singerName == singer && selectedKey == key,
                                    onClick = {
                                        singerName = singer
                                        selectedKey = key
                                    },
                                    shape = CircleShape,
                                    label = { Text("$singer · $key") }
                                )
                            }
                        }
                    }
                    Text(
                        text = "Seleccionar tono",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ChordTransposer.ALL_KEYS.forEach { keyName ->
                            FilterChip(
                                selected = selectedKey.equals(keyName, ignoreCase = true),
                                onClick = { selectedKey = keyName },
                                shape = CircleShape,
                                label = { Text(keyName) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = singerName,
                        onValueChange = { if (it.length <= Song.MAX_SINGER_NAME_LENGTH) singerName = it },
                        label = { Text("Cantante (opcional)") },
                        placeholder = { Text("Ej. María") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        dismissButton = {
            if (selectedSong != null) {
                TextButton(onClick = { selectedSong = null }) { Text("Cambiar canción") }
            } else {
                TextButton(onClick = onDismiss) { Text("Cancelar") }
            }
        },
        confirmButton = {
            val song = selectedSong
            if (song != null) {
                Button(
                    onClick = { onAdd(song, selectedKey, singerName) },
                    modifier = Modifier.testTag("event_picker_confirm_button")
                ) {
                    Text("Agregar en $selectedKey")
                }
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EventItemKeyDialog(
    song: Song,
    initialTargetKey: String,
    initialSingerName: String,
    onDismiss: () -> Unit,
    onSave: (targetKey: String, singerName: String) -> Unit
) {
    var selectedKey by remember(initialTargetKey) { mutableStateOf(initialTargetKey) }
    var singerName by remember(initialSingerName) { mutableStateOf(initialSingerName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.imePadding(),
        title = { Text("Tono en el evento") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${song.title} (Orig: ${song.originalKey})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Solo afecta a este evento. No cambia el tono guardado en el cancionero.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val singerPresets = remember(song) { song.sortedSingerKeys() }
                if (singerPresets.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        singerPresets.forEach { (singer, key) ->
                            FilterChip(
                                selected = singerName == singer && selectedKey == key,
                                onClick = {
                                    singerName = singer
                                    selectedKey = key
                                },
                                shape = CircleShape,
                                label = { Text("$singer · $key") }
                            )
                        }
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ChordTransposer.ALL_KEYS.forEach { keyName ->
                        FilterChip(
                            selected = selectedKey.equals(keyName, ignoreCase = true),
                            onClick = { selectedKey = keyName },
                            shape = CircleShape,
                            label = { Text(keyName) }
                        )
                    }
                }
                OutlinedTextField(
                    value = singerName,
                    onValueChange = { if (it.length <= Song.MAX_SINGER_NAME_LENGTH) singerName = it },
                    label = { Text("Cantante (opcional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
        confirmButton = {
            Button(
                onClick = { onSave(selectedKey, singerName) },
                modifier = Modifier.testTag("event_item_key_save_button")
            ) {
                Text("Guardar $selectedKey")
            }
        }
    )
}
