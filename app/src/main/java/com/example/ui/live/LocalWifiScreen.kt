package com.example.ui.live

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.lan.LanDiscoveredRoom
import com.example.data.lan.LanInterfaceKind
import com.example.data.lan.LanQrGenerator
import com.example.data.lan.LocalSessionManager
import com.example.data.lan.LocalSessionRole
import com.example.data.lan.LocalSessionUiState
import com.example.data.model.Song
import com.example.data.model.Tag
import com.example.ui.components.ExpressiveSectionSurface
import com.example.ui.components.ExpressiveTopContentSpacer
import com.example.ui.components.ExpressiveTopHeader
import com.example.ui.components.HeaderActionPill
import com.example.ui.components.expressiveHairlineBorder
import com.example.ui.components.floatingBottomInset
import com.example.ui.components.verticalFadeMask
import kotlinx.coroutines.launch

@Composable
fun LocalWifiScreen(
    songs: List<Song>,
    tags: List<Tag>,
    userDisplayName: String?,
    onSaveRemoteSong: (title: String, artist: String, originalKey: String, timeSig: String, tempoBpm: Long, content: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val state by LocalSessionManager.state.collectAsStateWithLifecycle()
    val discoveredRooms by LocalSessionManager.discoveredRooms.collectAsStateWithLifecycle()

    var roomNameInput by remember { mutableStateOf(state.roomName) }
    var moderatorNameInput by remember(userDisplayName) {
        mutableStateOf(
            if (state.moderatorName != "Moderador") state.moderatorName
            else userDisplayName?.takeIf { it.isNotBlank() } ?: "Moderador"
        )
    }
    var requirePin by remember { mutableStateOf(false) }
    var customPinInput by remember { mutableStateOf("") }
    var joinAddressInput by remember { mutableStateOf(if (state.readerHost.isNotBlank()) "${state.readerHost}:${state.readerPort}" else "") }
    var joinPinInput by remember { mutableStateOf(state.readerPin.orEmpty()) }
    var roomPendingPin by remember { mutableStateOf<LanDiscoveredRoom?>(null) }
    var pendingPinText by remember { mutableStateOf("") }

    val idleScroll = rememberScrollState()
    val modScroll = rememberScrollState()
    var readerScrolled by remember { mutableStateOf(false) }
    val isScrolled by remember(state.role) {
        derivedStateOf {
            when (state.role) {
                LocalSessionRole.NONE -> idleScroll.value > 12
                LocalSessionRole.MODERATOR -> modScroll.value > 12
                LocalSessionRole.READER -> readerScrolled
            }
        }
    }

    val startModeratorAction: () -> Unit = {
        LocalSessionManager.startModerator(
            context = context,
            roomName = roomNameInput,
            moderatorName = moderatorNameInput,
            requirePin = requirePin,
            customPin = customPinInput,
            songs = songs,
            tags = tags
        )
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        startModeratorAction()
    }

    LaunchedEffect(Unit) {
        LocalSessionManager.refreshInterfaces()
        LocalSessionManager.startDiscovery()
    }

    DisposableEffect(Unit) {
        onDispose {
            LocalSessionManager.stopDiscovery()
        }
    }

    LaunchedEffect(state.errorMessage) {
        state.errorMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            LocalSessionManager.clearError()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        when (state.role) {
            LocalSessionRole.READER -> {
                LocalWifiReaderPane(
                    state = state,
                    onOpenSong = LocalSessionManager::openReaderSong,
                    onFollowLive = LocalSessionManager::followModeratorLive,
                    onSaveSongToLibrary = { title, artist, key, timeSig, bpm, content ->
                        onSaveRemoteSong(title, artist, key, timeSig, bpm, content)
                        scope.launch {
                            snackbarHostState.showSnackbar("\"$title\" guardada en tu biblioteca.")
                        }
                    },
                    onDisconnect = LocalSessionManager::stopReader,
                    onScrollChanged = { readerScrolled = it },
                    modifier = Modifier
                        .widthIn(max = 820.dp)
                        .align(Alignment.TopCenter)
                )
            }

            LocalSessionRole.MODERATOR -> {
                ModeratorActivePane(
                    state = state,
                    songs = songs,
                    scrollState = modScroll,
                    onSelectIp = LocalSessionManager::selectInterfaceIp,
                    onAutoBroadcastChanged = LocalSessionManager::setAutoBroadcastDetailSong,
                    onBroadcastSong = { song ->
                        LocalSessionManager.broadcastSong(
                            song = song,
                            semitones = song.preferredSemitones.toInt(),
                            spelling = song.resolvedSpelling()
                        )
                        scope.launch {
                            snackbarHostState.showSnackbar("Transmitiendo \"${song.title}\"")
                        }
                    },
                    onClearBroadcast = LocalSessionManager::clearBroadcastSong,
                    onCopyUrl = { url ->
                        clipboard.setText(AnnotatedString(url))
                        scope.launch { snackbarHostState.showSnackbar("Dirección copiada: $url") }
                    },
                    onShareUrl = { url ->
                        val text = "Únete a la sala Wi-Fi \"${state.roomName}\":\n$url" +
                            (state.pin?.let { "\nPIN: $it" } ?: "")
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            putExtra(Intent.EXTRA_TEXT, text)
                            type = "text/plain"
                        }
                        context.startActivity(Intent.createChooser(intent, "Compartir sala Wi-Fi"))
                    },
                    onStopModerator = { LocalSessionManager.stopModerator(context) },
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .align(Alignment.TopCenter)
                )
            }

            LocalSessionRole.NONE -> {
                IdleSetupPane(
                    state = state,
                    discoveredRooms = discoveredRooms,
                    songCount = songs.size,
                    scrollState = idleScroll,
                    roomNameInput = roomNameInput,
                    onRoomNameChange = { roomNameInput = it },
                    moderatorNameInput = moderatorNameInput,
                    onModeratorNameChange = { moderatorNameInput = it },
                    requirePin = requirePin,
                    onRequirePinChange = { requirePin = it },
                    customPinInput = customPinInput,
                    onCustomPinChange = { customPinInput = it.filter(Char::isDigit).take(8) },
                    joinAddressInput = joinAddressInput,
                    onJoinAddressChange = { joinAddressInput = it },
                    joinPinInput = joinPinInput,
                    onJoinPinChange = { joinPinInput = it.filter(Char::isDigit).take(8) },
                    onStartModerator = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) == PackageManager.PERMISSION_GRANTED
                            if (!granted) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                startModeratorAction()
                            }
                        } else {
                            startModeratorAction()
                        }
                    },
                    onConnectManual = {
                        LocalSessionManager.joinAsReader(context, joinAddressInput, joinPinInput)
                    },
                    onTapDiscoveredRoom = { room ->
                        if (room.pinRequired) {
                            roomPendingPin = room
                            pendingPinText = ""
                        } else {
                            LocalSessionManager.joinAsReader(context, room.host, room.port, null)
                        }
                    },
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .align(Alignment.TopCenter)
                )
            }
        }

        ExpressiveTopHeader(
            title = when (state.role) {
                LocalSessionRole.MODERATOR -> "Sala Wi-Fi · Moderador"
                LocalSessionRole.READER -> "Sala Wi-Fi · Lector"
                LocalSessionRole.NONE -> "Sala Wi-Fi local"
            },
            isScrolled = isScrolled,
            modifier = Modifier.align(Alignment.TopCenter),
            actions = {
                HeaderActionPill(isScrolled = isScrolled) {
                    IconButton(
                        onClick = { LocalSessionManager.refreshInterfaces() },
                        modifier = Modifier.testTag("lan_refresh_interfaces_button")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Actualizar direcciones Wi-Fi")
                    }
                }
            }
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .floatingBottomInset(extraBottom = 94.dp)
                .padding(horizontal = 16.dp)
        )
    }

    roomPendingPin?.let { room ->
        AlertDialog(
            onDismissRequest = { roomPendingPin = null },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.imePadding(),
            title = { Text("PIN requerido") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Ingresa el PIN de \"${room.roomName}\" (${room.host}).")
                    OutlinedTextField(
                        value = pendingPinText,
                        onValueChange = { pendingPinText = it.filter(Char::isDigit).take(8) },
                        label = { Text("PIN") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { roomPendingPin = null }) { Text("Cancelar") }
            },
            confirmButton = {
                Button(
                    enabled = pendingPinText.isNotBlank(),
                    onClick = {
                        LocalSessionManager.joinAsReader(context, room.host, room.port, pendingPinText)
                        roomPendingPin = null
                    }
                ) { Text("Entrar") }
            }
        )
    }
}

@Composable
private fun IdleSetupPane(
    state: LocalSessionUiState,
    discoveredRooms: List<LanDiscoveredRoom>,
    songCount: Int,
    scrollState: androidx.compose.foundation.ScrollState,
    roomNameInput: String,
    onRoomNameChange: (String) -> Unit,
    moderatorNameInput: String,
    onModeratorNameChange: (String) -> Unit,
    requirePin: Boolean,
    onRequirePinChange: (Boolean) -> Unit,
    customPinInput: String,
    onCustomPinChange: (String) -> Unit,
    joinAddressInput: String,
    onJoinAddressChange: (String) -> Unit,
    joinPinInput: String,
    onJoinPinChange: (String) -> Unit,
    onStartModerator: () -> Unit,
    onConnectManual: () -> Unit,
    onTapDiscoveredRoom: (LanDiscoveredRoom) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalFadeMask(topFadeHeight = 84.dp, bottomFadeHeight = 32.dp)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ExpressiveTopContentSpacer(extraHeight = 76.dp)

        // Network status pill card
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            border = expressiveHairlineBorder(0.28f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (state.interfaces.any { it.kind == LanInterfaceKind.HOTSPOT }) {
                            Icons.Rounded.WifiTethering
                        } else {
                            Icons.Rounded.Router
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (state.interfaces.isEmpty()) {
                            "Sin red Wi-Fi / Zona Wi-Fi detectada"
                        } else {
                            "Red local lista (${state.interfaces.joinToString(" · ") { "${it.kind.labelEs}: ${it.ipAddress}" }})"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                Text(
                    text = "Funciona tanto con la Zona Wi-Fi compartida por un móvil (incluso sin datos) como con un router Wi-Fi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }

        // Moderator card
        ExpressiveSectionSurface(
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            border = expressiveHairlineBorder(0.4f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Sensors, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Ser Moderador (transmitir)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "Comparte tus $songCount canciones en solo lectura y controla en vivo qué canción y tono ven los músicos.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = roomNameInput,
                    onValueChange = onRoomNameChange,
                    label = { Text("Nombre de la sala") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().testTag("lan_room_name_input")
                )
                OutlinedTextField(
                    value = moderatorNameInput,
                    onValueChange = onModeratorNameChange,
                    label = { Text("Tu nombre (moderador)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().testTag("lan_moderator_name_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Proteger con PIN", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = requirePin,
                        onCheckedChange = onRequirePinChange,
                        modifier = Modifier.testTag("lan_require_pin_switch")
                    )
                }
                if (requirePin) {
                    OutlinedTextField(
                        value = customPinInput,
                        onValueChange = onCustomPinChange,
                        label = { Text("PIN opcional (vacío = aleatorio)") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Button(
                    onClick = onStartModerator,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("lan_start_moderator_button")
                ) {
                    Icon(Icons.Rounded.WifiTethering, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Iniciar sala Wi-Fi")
                }
            }
        }

        // Reader card
        ExpressiveSectionSurface(
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            border = expressiveHairlineBorder(0.4f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Groups, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Unirse como Lector (solo lectura)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (discoveredRooms.isNotEmpty()) {
                    Text(
                        text = "Salas detectadas en el Wi-Fi",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    discoveredRooms.forEach { room ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = expressiveHairlineBorder(0.32f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { onTapDiscoveredRoom(room) }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(room.roomName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "${room.moderatorName} · ${room.host}:${room.port} · ${room.songCount} canciones" +
                                            if (room.pinRequired) " · PIN" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Unirse")
                            }
                        }
                    }
                    HorizontalDivider()
                }

                OutlinedTextField(
                    value = joinAddressInput,
                    onValueChange = onJoinAddressChange,
                    label = { Text("IP o enlace del moderador") },
                    placeholder = { Text("Ej. 192.168.43.1") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().testTag("lan_join_address_input")
                )
                OutlinedTextField(
                    value = joinPinInput,
                    onValueChange = onJoinPinChange,
                    label = { Text("PIN (si la sala lo pide)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("lan_join_pin_input")
                )
                OutlinedButton(
                    onClick = onConnectManual,
                    enabled = joinAddressInput.isNotBlank(),
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("lan_join_button")
                ) {
                    Text("Conectar a la sala")
                }
                Text(
                    text = "Tip: Si Android avisa «Esta red no tiene internet», pulsa «Mantener conexión» en los teléfonos lectores.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.navigationBars)
                .height(104.dp)
        )
    }
}

@Composable
private fun ModeratorActivePane(
    state: LocalSessionUiState,
    songs: List<Song>,
    scrollState: androidx.compose.foundation.ScrollState,
    onSelectIp: (String) -> Unit,
    onAutoBroadcastChanged: (Boolean) -> Unit,
    onBroadcastSong: (Song) -> Unit,
    onClearBroadcast: () -> Unit,
    onCopyUrl: (String) -> Unit,
    onShareUrl: (String) -> Unit,
    onStopModerator: () -> Unit,
    modifier: Modifier = Modifier
) {
    val joinUrl = state.activeJoinUrl
    val qrBitmap = remember(joinUrl) {
        joinUrl?.let { LanQrGenerator.generateQrBitmap(it, sizePx = 512) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalFadeMask(topFadeHeight = 84.dp, bottomFadeHeight = 32.dp)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ExpressiveTopContentSpacer(extraHeight = 76.dp)

        // Active status banner
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            border = expressiveHairlineBorder(0.28f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.WifiTethering, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.roomName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "${state.connectedClients} ${if (state.connectedClients == 1) "lector conectado" else "lectores conectados"}" +
                            (state.pin?.let { " · PIN: $it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Button(
                    onClick = onStopModerator,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("lan_stop_moderator_button")
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Detener")
                }
            }
        }

        // QR & Address card
        ExpressiveSectionSurface(
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            border = expressiveHairlineBorder(0.4f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.interfaces.size > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        state.interfaces.forEach { iface ->
                            FilterChip(
                                selected = state.selectedIp == iface.ipAddress,
                                onClick = { onSelectIp(iface.ipAddress) },
                                shape = CircleShape,
                                label = { Text("${iface.kind.labelEs}: ${iface.ipAddress}") }
                            )
                        }
                    }
                }

                if (qrBitmap != null && joinUrl != null) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = androidx.compose.ui.graphics.Color.White,
                        border = expressiveHairlineBorder(0.25f)
                    ) {
                        Image(
                            bitmap = qrBitmap,
                            contentDescription = "Código QR para unirse a la sala Wi-Fi",
                            modifier = Modifier.size(210.dp).padding(12.dp)
                        )
                    }
                    Text(
                        text = joinUrl,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    state.pin?.let { pin ->
                        Text(
                            text = "PIN de acceso: $pin",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onCopyUrl(joinUrl) }, shape = CircleShape) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copiar")
                        }
                        OutlinedButton(onClick = { onShareUrl(joinUrl) }, shape = CircleShape) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Compartir")
                        }
                    }
                    Text(
                        text = "Los músicos pueden escribir esta IP en la app o escanear el QR con su cámara (sirve incluso en iPhone/navegador).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "Activa tu Zona Wi-Fi móvil o conéctate a un router Wi-Fi y pulsa Actualizar arriba para ver el QR y la IP.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Auto broadcast toggle + current live song
        ExpressiveSectionSurface(
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            border = expressiveHairlineBorder(0.4f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Transmitir al abrir canción", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Al cambiar de canción o tono se actualiza en todos.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.autoBroadcastDetailSong,
                        onCheckedChange = onAutoBroadcastChanged
                    )
                }

                state.moderatorActiveSong?.let { live ->
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "● EN VIVO: ${live.title}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Tono actual: ${live.currentKey} (orig. ${live.originalKey})",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        TextButton(onClick = onClearBroadcast) {
                            Text("Quitar")
                        }
                    }
                }
            }
        }

        Text(
            text = "Enviar canción en vivo (${songs.size})",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        ExpressiveSectionSurface(
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            border = expressiveHairlineBorder(0.4f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                songs.sortedBy { it.title.lowercase() }.forEachIndexed { idx, song ->
                    val isLive = state.moderatorActiveSong?.id == song.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onBroadcastSong(song) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = song.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (isLive) FontWeight.Bold else FontWeight.Normal,
                                color = if (isLive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${song.originalKey} · ${song.timeSignature}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { onBroadcastSong(song) }) {
                            Text(if (isLive) "En vivo" else "Enviar")
                        }
                    }
                    if (idx < songs.lastIndex) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
                if (songs.isEmpty()) {
                    Text(
                        text = "Agrega canciones en tu repertorio para transmitirlas.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }

        Spacer(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.navigationBars)
                .height(104.dp)
        )
    }
}
