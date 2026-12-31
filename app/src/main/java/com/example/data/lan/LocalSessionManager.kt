package com.example.data.lan

import android.content.Context
import com.example.data.model.Song
import com.example.data.model.Tag
import com.example.domain.chord.AccidentalSpelling
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LocalSessionRole {
    NONE,
    MODERATOR,
    READER
}

data class LocalSessionUiState(
    val role: LocalSessionRole = LocalSessionRole.NONE,
    // Moderator fields
    val roomName: String = "Alabanza",
    val moderatorName: String = "Moderador",
    val pin: String? = null,
    val port: Int = DEFAULT_LAN_PORT,
    val interfaces: List<LanInterfaceAddress> = emptyList(),
    val selectedIp: String? = null,
    val connectedClients: Int = 0,
    val moderatorActiveSong: LanActiveSong? = null,
    val autoBroadcastDetailSong: Boolean = true,
    // Reader fields
    val readerHost: String = "",
    val readerPort: Int = DEFAULT_LAN_PORT,
    val readerPin: String? = null,
    val readerConnected: Boolean = false,
    val readerSnapshot: LanRoomSnapshot? = null,
    val readerManualSong: LanSongFull? = null,
    val readerStatusMessage: String? = null,
    val errorMessage: String? = null
) {
    val activeJoinUrl: String?
        get() = selectedIp?.let { LanNetworkUtils.generateJoinUrl(it, port, pin) }
}

/**
 * App-wide coordinator for local Wi-Fi Moderator / Reader live sessions.
 * Works equally on Android mobile hotspots (with or without internet) and Wi-Fi routers.
 */
object LocalSessionManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(LocalSessionUiState())
    val state: StateFlow<LocalSessionUiState> = _state.asStateFlow()

    private val beaconListener = LanBeaconListener()
    val discoveredRooms: StateFlow<List<LanDiscoveredRoom>> = beaconListener.discoveredRooms

    private var server: ModeratorLanServer? = null
    private var beaconBroadcaster: LanBeaconBroadcaster? = null
    private var clientCountJob: Job? = null
    private var readerClient: ReaderLanClient? = null
    private var readerStreamJob: Job? = null

    @Volatile
    private var latestSongs: List<Song> = emptyList()

    @Volatile
    private var latestTags: List<Tag> = emptyList()

    fun refreshInterfaces() {
        val list = LanNetworkUtils.listLanInterfaces()
        _state.update { current ->
            val keep = current.selectedIp?.takeIf { ip -> list.any { it.ipAddress == ip } }
            current.copy(
                interfaces = list,
                selectedIp = keep ?: list.firstOrNull()?.ipAddress
            )
        }
    }

    fun selectInterfaceIp(ip: String) {
        _state.update { it.copy(selectedIp = ip) }
    }

    fun startDiscovery() {
        beaconListener.start(scope)
    }

    fun stopDiscovery() {
        beaconListener.stop()
    }

    fun setAutoBroadcastDetailSong(enabled: Boolean) {
        _state.update { it.copy(autoBroadcastDetailSong = enabled) }
    }

    fun updateLibrarySnapshot(songs: List<Song>, tags: List<Tag>) {
        latestSongs = songs
        latestTags = tags
        server?.updateState(songs, tags, _state.value.moderatorActiveSong)
    }

    fun startModerator(
        context: Context,
        roomName: String,
        moderatorName: String,
        requirePin: Boolean,
        customPin: String?,
        songs: List<Song>,
        tags: List<Tag>
    ) {
        stopReader()
        stopModeratorInternal()

        val cleanRoom = roomName.trim().ifBlank { "Alabanza" }.take(40)
        val cleanMod = moderatorName.trim().ifBlank { "Moderador" }.take(30)
        val effectivePin = if (requirePin) {
            customPin?.trim()?.takeIf { it.isNotEmpty() }?.take(8) ?: LanNetworkUtils.generatePin(4)
        } else {
            null
        }

        latestSongs = songs
        latestTags = tags

        val newServer = ModeratorLanServer(
            roomName = cleanRoom,
            moderatorName = cleanMod,
            pin = effectivePin,
            preferredPort = DEFAULT_LAN_PORT
        )
        newServer.start(scope).onSuccess { boundPort ->
            server = newServer
            newServer.updateState(songs, tags, null)

            val ifaces = LanNetworkUtils.listLanInterfaces()
            val primaryIp = ifaces.firstOrNull()?.ipAddress

            val broadcaster = LanBeaconBroadcaster()
            broadcaster.start(scope) { newServer.buildBeaconPayload() }
            beaconBroadcaster = broadcaster

            _state.value = LocalSessionUiState(
                role = LocalSessionRole.MODERATOR,
                roomName = cleanRoom,
                moderatorName = cleanMod,
                pin = effectivePin,
                port = boundPort,
                interfaces = ifaces,
                selectedIp = primaryIp,
                connectedClients = 0,
                moderatorActiveSong = null,
                autoBroadcastDetailSong = _state.value.autoBroadcastDetailSong
            )

            val statusText = primaryIp?.let { "$it:$boundPort • 0 lectores" }
                ?: "Puerto $boundPort • Activa Wi-Fi o Zona Wi-Fi"
            LocalSessionService.start(context.applicationContext, statusText)

            clientCountJob = scope.launch {
                newServer.connectedClients.collect { count ->
                    _state.update { it.copy(connectedClients = count) }
                    val ip = _state.value.selectedIp
                    val label = ip?.let { "$it:$boundPort • $count ${if (count == 1) "lector" else "lectores"}" }
                        ?: "$count ${if (count == 1) "lector" else "lectores"}"
                    LocalSessionService.updateStatus(context.applicationContext, label)
                }
            }
        }.onFailure { e ->
            _state.update {
                it.copy(errorMessage = e.localizedMessage ?: "No se pudo iniciar el servidor Wi-Fi local.")
            }
        }
    }

    fun stopModerator(context: Context) {
        stopModeratorInternal()
        LocalSessionService.stop(context.applicationContext)
    }

    internal fun stopModeratorInternal() {
        clientCountJob?.cancel()
        clientCountJob = null
        beaconBroadcaster?.stop()
        beaconBroadcaster = null
        server?.stop()
        server = null
        if (_state.value.role == LocalSessionRole.MODERATOR) {
            _state.update {
                LocalSessionUiState(
                    roomName = it.roomName,
                    moderatorName = it.moderatorName,
                    autoBroadcastDetailSong = it.autoBroadcastDetailSong
                )
            }
        }
    }

    fun broadcastSong(
        song: Song,
        semitones: Int,
        spelling: AccidentalSpelling
    ) {
        val srv = server ?: return
        val active = LocalLanProtocol.buildActiveSong(song, semitones, spelling)
        _state.update { it.copy(moderatorActiveSong = active) }
        srv.updateState(latestSongs, latestTags, active)
    }

    fun clearBroadcastSong() {
        val srv = server ?: return
        _state.update { it.copy(moderatorActiveSong = null) }
        srv.updateState(latestSongs, latestTags, null)
    }

    fun joinAsReader(
        context: Context,
        rawEndpoint: String,
        manualPin: String?
    ) {
        val parsed = LanNetworkUtils.parseEndpoint(rawEndpoint, manualPin)
        if (parsed == null) {
            _state.update { it.copy(errorMessage = "Dirección inválida. Usa IP o IP:puerto (ej. 192.168.43.1).") }
            return
        }
        joinAsReader(context, parsed.host, parsed.port, parsed.pin)
    }

    fun joinAsReader(
        context: Context,
        host: String,
        port: Int,
        pin: String?
    ) {
        stopModerator(context)
        stopReader()

        val appContext = context.applicationContext
        val client = ReaderLanClient(
            socketProvider = {
                val wifiNet = if (LanNetworkUtils.isPrivateLanIpv4(host)) {
                    LanNetworkUtils.findWifiNetwork(appContext)
                } else {
                    null
                }
                wifiNet?.socketFactory?.createSocket() ?: java.net.Socket()
            }
        )
        readerClient = client

        _state.update {
            it.copy(
                role = LocalSessionRole.READER,
                readerHost = host,
                readerPort = port,
                readerPin = pin?.trim()?.takeIf { p -> p.isNotEmpty() },
                readerConnected = false,
                readerSnapshot = null,
                readerManualSong = null,
                readerStatusMessage = "Conectando con $host:$port…",
                errorMessage = null
            )
        }

        readerStreamJob = scope.launch {
            when (val initial = client.fetchState(host, port, pin)) {
                is LanHttpResult.Unauthorized -> {
                    _state.update {
                        it.copy(
                            role = LocalSessionRole.NONE,
                            readerConnected = false,
                            readerStatusMessage = null,
                            errorMessage = "PIN incorrecto o requerido por el moderador."
                        )
                    }
                    return@launch
                }
                is LanHttpResult.Error -> {
                    _state.update {
                        it.copy(
                            readerConnected = false,
                            readerStatusMessage = initial.messageEs
                        )
                    }
                }
                is LanHttpResult.Success -> {
                    _state.update {
                        it.copy(
                            readerConnected = true,
                            readerSnapshot = initial.data,
                            readerStatusMessage = null,
                            errorMessage = null
                        )
                    }
                }
            }

            client.streamEvents(
                host = host,
                port = port,
                pin = pin,
                onSnapshot = { snap ->
                    _state.update {
                        it.copy(
                            readerConnected = true,
                            readerSnapshot = snap,
                            readerStatusMessage = null,
                            errorMessage = null
                        )
                    }
                },
                onConnectionChanged = { connected, msg ->
                    _state.update {
                        it.copy(
                            readerConnected = connected,
                            readerStatusMessage = msg
                        )
                    }
                },
                onUnauthorized = {
                    _state.update {
                        it.copy(
                            role = LocalSessionRole.NONE,
                            readerConnected = false,
                            readerStatusMessage = null,
                            errorMessage = "El moderador cambió el PIN. Vuelve a conectarte."
                        )
                    }
                }
            )
        }
    }

    fun openReaderSong(songId: String) {
        val client = readerClient ?: return
        val s = _state.value
        scope.launch {
            when (val res = client.fetchSong(s.readerHost, s.readerPort, songId, s.readerPin)) {
                is LanHttpResult.Success -> {
                    _state.update { it.copy(readerManualSong = res.data, errorMessage = null) }
                }
                is LanHttpResult.Unauthorized -> {
                    _state.update { it.copy(errorMessage = "PIN requerido para abrir esta canción.") }
                }
                is LanHttpResult.Error -> {
                    _state.update { it.copy(errorMessage = res.messageEs) }
                }
            }
        }
    }

    fun followModeratorLive() {
        _state.update { it.copy(readerManualSong = null) }
    }

    fun stopReader() {
        readerStreamJob?.cancel()
        readerStreamJob = null
        readerClient?.closeStream()
        readerClient = null
        if (_state.value.role == LocalSessionRole.READER) {
            _state.update {
                LocalSessionUiState(
                    roomName = it.roomName,
                    moderatorName = it.moderatorName,
                    readerHost = it.readerHost,
                    readerPort = it.readerPort,
                    readerPin = it.readerPin,
                    autoBroadcastDetailSong = it.autoBroadcastDetailSong
                )
            }
        }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }
}
