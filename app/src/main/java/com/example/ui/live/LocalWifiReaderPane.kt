package com.example.ui.live

import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.lan.LocalSessionUiState
import com.example.domain.chord.AccidentalSpelling
import com.example.ui.components.ChordChartView
import com.example.ui.components.ExpressiveSectionSurface
import com.example.ui.components.ExpressiveTopContentSpacer
import com.example.ui.components.FloatingControlCapsule
import com.example.ui.components.expressiveHairlineBorder
import com.example.ui.components.verticalFadeMask
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun LocalWifiReaderPane(
    state: LocalSessionUiState,
    onOpenSong: (String) -> Unit,
    onFollowLive: () -> Unit,
    onSaveSongToLibrary: (title: String, artist: String, originalKey: String, timeSig: String, tempoBpm: Long, content: String) -> Unit,
    onDisconnect: () -> Unit,
    onScrollChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var fontScale by remember { mutableFloatStateOf(1f) }
    var showSongList by remember { mutableStateOf(false) }

    val chartScrollState = rememberScrollState()
    val listState = rememberLazyListState()
    val isScrolled by remember(showSongList) {
        derivedStateOf {
            if (showSongList) {
                listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 12
            } else {
                chartScrollState.value > 12
            }
        }
    }

    LaunchedEffect(isScrolled) {
        onScrollChanged(isScrolled)
    }

    DisposableEffect(context) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val snapshot = state.readerSnapshot
    val manualSong = state.readerManualSong
    val liveSong = snapshot?.activeSong

    val activeTitle = manualSong?.title ?: liveSong?.title
    val activeArtist = manualSong?.artist ?: liveSong?.artist.orEmpty()
    val activeTimeSig = manualSong?.timeSignature ?: liveSong?.timeSignature ?: "4/4"
    val activeTempo = manualSong?.tempoBpm ?: liveSong?.tempoBpm ?: 0L
    val activeKey = manualSong?.originalKey ?: liveSong?.currentKey
    val originalKey = manualSong?.originalKey ?: liveSong?.originalKey ?: "C"
    val displayContent = manualSong?.content ?: liveSong?.transposedContent
    val saveRawContent = manualSong?.content ?: liveSong?.rawContent

    Box(modifier = modifier.fillMaxSize()) {
        if (showSongList) {
            val songs = snapshot?.songs.orEmpty()
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalFadeMask(topFadeHeight = 84.dp, bottomFadeHeight = 36.dp),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = 168.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "top_spacer") {
                    ExpressiveTopContentSpacer(extraHeight = 76.dp)
                }
                item(key = "status_pill") {
                    ReaderConnectionHeaderCard(
                        state = state,
                        showSongList = true,
                        onToggleList = { showSongList = false },
                        onDisconnect = onDisconnect
                    )
                }
                if (songs.isEmpty()) {
                    item(key = "empty_list") {
                        ExpressiveSectionSurface(
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "El moderador aún no comparte canciones.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(songs, key = { it.id }) { item ->
                        ExpressiveSectionSurface(
                            shape = RoundedCornerShape(22.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = expressiveHairlineBorder(0.36f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onOpenSong(item.id)
                                    showSongList = false
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sub = buildString {
                                        if (item.artist.isNotBlank()) append(item.artist).append(" • ")
                                        append(item.timeSignature)
                                    }
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = item.originalKey,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalFadeMask(topFadeHeight = 84.dp, bottomFadeHeight = 36.dp)
                    .verticalScroll(chartScrollState)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ExpressiveTopContentSpacer(extraHeight = 76.dp)

                ReaderConnectionHeaderCard(
                    state = state,
                    showSongList = false,
                    onToggleList = { showSongList = true },
                    onDisconnect = onDisconnect
                )

                if (manualSong != null) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        border = expressiveHairlineBorder(0.28f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Leyendo una canción elegida por ti",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = onFollowLive,
                                shape = CircleShape,
                                modifier = Modifier.testTag("reader_follow_live_button")
                            ) {
                                Icon(
                                    Icons.Rounded.Sensors,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Volver en vivo")
                            }
                        }
                    }
                }

                if (activeTitle == null || displayContent == null) {
                    ExpressiveSectionSurface(
                        shape = RoundedCornerShape(28.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = expressiveHairlineBorder(0.38f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Sensors,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = if (state.readerConnected) {
                                    "Esperando canción del moderador…"
                                } else {
                                    "Buscando la sala Wi-Fi…"
                                },
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Cuando el moderador abra una canción aparecerá aquí automáticamente. También puedes explorar su lista.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            OutlinedButton(
                                onClick = { showSongList = true },
                                shape = CircleShape
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.List, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Ver lista (${snapshot?.songs?.size ?: 0})")
                            }
                        }
                    }
                } else {
                    ExpressiveSectionSurface(
                        shape = RoundedCornerShape(24.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = expressiveHairlineBorder(0.4f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = activeTitle,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    val meta = buildString {
                                        if (activeArtist.isNotBlank()) append(activeArtist).append(" • ")
                                        append(activeTimeSig)
                                        if (activeTempo > 0) append(" • $activeTempo BPM")
                                    }
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary
                                ) {
                                    Text(
                                        text = activeKey ?: originalKey,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                    )
                                }
                            }

                            HorizontalDivider()

                            val resolvedSpelling = if (manualSong != null) {
                                enumValues<AccidentalSpelling>().firstOrNull { it.name == manualSong.spellingPreference }
                                    ?: AccidentalSpelling.AUTO
                            } else {
                                enumValues<AccidentalSpelling>().firstOrNull { it.name == liveSong?.spelling }
                                    ?: AccidentalSpelling.AUTO
                            }
                            val resolvedSemitones = if (manualSong != null) 0 else (liveSong?.semitones ?: 0)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                ChordChartView(
                                    content = saveRawContent ?: displayContent,
                                    semitones = resolvedSemitones,
                                    originalKey = originalKey,
                                    spelling = resolvedSpelling,
                                    fontScale = fontScale
                                )
                            }
                        }
                    }
                }

                Spacer(
                    modifier = Modifier
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .height(176.dp)
                )
            }

            // Detached floating capsule control bar above bottom navigation
            if (activeTitle != null && displayContent != null) {
                FloatingControlCapsule(
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
                    border = expressiveHairlineBorder(0.52f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 16.dp, vertical = 88.dp)
                        .widthIn(max = 420.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { fontScale = (fontScale - 0.1f).coerceAtLeast(0.75f) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("reader_zoom_out")
                        ) {
                            Icon(Icons.Rounded.ZoomOut, contentDescription = "Reducir tamaño")
                        }
                        Text(
                            text = "${(fontScale * 100).toInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        )
                        IconButton(
                            onClick = { fontScale = (fontScale + 0.1f).coerceAtLeast(0.75f).coerceAtMost(1.8f) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("reader_zoom_in")
                        ) {
                            Icon(Icons.Rounded.ZoomIn, contentDescription = "Aumentar tamaño")
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        FilledTonalButton(
                            onClick = {
                                onSaveSongToLibrary(
                                    activeTitle,
                                    activeArtist,
                                    originalKey,
                                    activeTimeSig,
                                    activeTempo,
                                    saveRawContent ?: displayContent
                                )
                            },
                            shape = CircleShape,
                            modifier = Modifier.testTag("reader_save_song_button")
                        ) {
                            Icon(
                                Icons.Rounded.BookmarkAdd,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Guardar")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderConnectionHeaderCard(
    state: LocalSessionUiState,
    showSongList: Boolean,
    onToggleList: () -> Unit,
    onDisconnect: () -> Unit
) {
    val snapshot = state.readerSnapshot
    val manualSong = state.readerManualSong

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = if (state.readerConnected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.errorContainer
        },
        border = expressiveHairlineBorder(0.28f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = if (state.readerConnected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.error
                },
                modifier = Modifier.size(10.dp)
            ) {}
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = snapshot?.roomName ?: "${state.readerHost}:${state.readerPort}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = when {
                        !state.readerConnected -> state.readerStatusMessage ?: "Reconectando…"
                        manualSong != null -> "Vista manual • Moderador: ${snapshot?.moderatorName ?: ""}"
                        else -> "En vivo • Moderador: ${snapshot?.moderatorName ?: ""}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onToggleList,
                modifier = Modifier.testTag("reader_toggle_list_button")
            ) {
                Icon(
                    imageVector = if (showSongList) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.List,
                    contentDescription = "Lista de canciones"
                )
            }
            TextButton(
                onClick = onDisconnect,
                modifier = Modifier.testTag("reader_disconnect_button")
            ) {
                Text("Salir")
            }
        }
    }
}
