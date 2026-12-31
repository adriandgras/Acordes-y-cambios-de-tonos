package com.example.data.lan

import android.util.Log
import com.example.data.model.Song
import com.example.data.model.Tag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Pure-JDK HTTP/1.1 + Server-Sent Events (SSE) local LAN server.
 * Listens on 0.0.0.0 so it works identically on mobile hotspot (`ap*`/`swlan*`) and Wi-Fi router (`wlan0`).
 */
class ModeratorLanServer(
    private val roomName: String,
    private val moderatorName: String,
    private val pin: String?,
    private val preferredPort: Int = DEFAULT_LAN_PORT
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptExecutor = Executors.newCachedThreadPool()
    private var heartbeatJob: Job? = null

    private val sseClients = CopyOnWriteArrayList<SseClient>()
    private val _connectedClients = MutableStateFlow(0)
    val connectedClients: StateFlow<Int> = _connectedClients.asStateFlow()

    @Volatile
    var actualPort: Int = preferredPort
        private set

    @Volatile
    private var currentSongsById: Map<String, Song> = emptyMap()

    @Volatile
    private var currentTagsById: Map<String, Tag> = emptyMap()

    @Volatile
    private var currentSnapshot: LanRoomSnapshot = LanRoomSnapshot(
        roomName = roomName,
        moderatorName = moderatorName
    )

    @Volatile
    private var currentSnapshotJson: String = LocalLanProtocol.encodeRoomSnapshot(currentSnapshot)

    fun start(scope: CoroutineScope): Result<Int> = runCatching {
        if (running.get()) return@runCatching actualPort
        if (acceptExecutor.isShutdown) {
            acceptExecutor = Executors.newCachedThreadPool()
        }

        val socket = try {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress("0.0.0.0", preferredPort), 32)
            }
        } catch (_: Exception) {
            // Fallback to any free port if preferred port is occupied
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress("0.0.0.0", 0), 32)
            }
        }
        serverSocket = socket
        actualPort = socket.localPort
        running.set(true)

        acceptExecutor.execute { acceptLoop(socket) }

        heartbeatJob = scope.launch(Dispatchers.IO) {
            while (isActive && running.get()) {
                delay(15_000L)
                sendHeartbeat()
            }
        }
        actualPort
    }

    fun stop() {
        if (!running.getAndSet(false)) return
        heartbeatJob?.cancel()
        heartbeatJob = null
        sseClients.forEach { it.close() }
        sseClients.clear()
        _connectedClients.value = 0
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptExecutor.shutdownNow()
    }

    fun updateState(
        songs: List<Song>,
        tags: List<Tag>,
        activeSong: LanActiveSong?
    ) {
        val tagsById = buildMap {
            put(Tag.FAVORITES_ID, Tag.favoritesVirtualTag())
            tags.forEach { put(it.id, it) }
        }
        currentTagsById = tagsById
        currentSongsById = songs.associateBy { it.id }
        val summaries = songs
            .sortedBy { it.title.lowercase() }
            .map { LocalLanProtocol.toSummary(it, tagsById) }

        val snapshot = LanRoomSnapshot(
            roomName = roomName,
            moderatorName = moderatorName,
            activeSong = activeSong,
            songs = summaries,
            updatedAtMillis = System.currentTimeMillis()
        )
        currentSnapshot = snapshot
        currentSnapshotJson = LocalLanProtocol.encodeRoomSnapshot(snapshot)
        broadcastSnapshot(currentSnapshotJson)
    }

    fun buildBeaconPayload(): String {
        val snap = currentSnapshot
        return LocalLanProtocol.encodeDiscoveryBeacon(
            port = actualPort,
            roomName = roomName,
            moderatorName = moderatorName,
            pinRequired = !pin.isNullOrBlank(),
            songCount = snap.songs.size,
            activeSongTitle = snap.activeSong?.title
        )
    }

    private fun acceptLoop(server: ServerSocket) {
        while (running.get()) {
            val client = try {
                server.accept()
            } catch (_: Exception) {
                break
            }
            acceptExecutor.execute {
                handleClient(client)
            }
        }
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.tcpNoDelay = true
            socket.soTimeout = 10_000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            val requestLine = reader.readLine() ?: run {
                socket.close()
                return
            }
            val parts = requestLine.split(' ')
            if (parts.size < 2) {
                socket.close()
                return
            }
            val method = parts[0].uppercase()
            val rawTarget = parts[1]

            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
            }

            val qIdx = rawTarget.indexOf('?')
            val path = if (qIdx >= 0) rawTarget.substring(0, qIdx) else rawTarget
            val queryParams = if (qIdx >= 0) parseQuery(rawTarget.substring(qIdx + 1)) else emptyMap()
            val providedPin = queryParams["pin"] ?: headers["x-room-pin"]

            val out = BufferedOutputStream(socket.getOutputStream())

            if (method == "OPTIONS") {
                writeResponse(out, 204, "No Content", "text/plain; charset=utf-8", ByteArray(0))
                socket.close()
                return
            }
            if (method != "GET") {
                writeJsonError(out, 405, "Method Not Allowed", "Solo se permite lectura (GET).")
                socket.close()
                return
            }

            when {
                path == "/" || path == "/index.html" -> {
                    val html = LanWebViewerHtml.build().toByteArray(Charsets.UTF_8)
                    writeResponse(out, 200, "OK", "text/html; charset=utf-8", html)
                    socket.close()
                }

                path == "/api/ping" -> {
                    val snap = currentSnapshot
                    val json = JSONObject().apply {
                        put("roomName", roomName)
                        put("moderatorName", moderatorName)
                        put("protocolVersion", LAN_PROTOCOL_VERSION)
                        put("pinRequired", !pin.isNullOrBlank())
                        put("songCount", snap.songs.size)
                        put("activeSongTitle", snap.activeSong?.title ?: JSONObject.NULL)
                    }.toString()
                    writeResponse(out, 200, "OK", "application/json; charset=utf-8", json.toByteArray(Charsets.UTF_8))
                    socket.close()
                }

                !isAuthorized(providedPin) -> {
                    writeJsonError(out, 401, "Unauthorized", "PIN requerido o incorrecto.")
                    socket.close()
                }

                path == "/api/state" -> {
                    writeResponse(
                        out,
                        200,
                        "OK",
                        "application/json; charset=utf-8",
                        currentSnapshotJson.toByteArray(Charsets.UTF_8)
                    )
                    socket.close()
                }

                path.startsWith("/api/song/") -> {
                    val songId = runCatching {
                        URLDecoder.decode(path.removePrefix("/api/song/"), "UTF-8")
                    }.getOrDefault("")
                    val song = currentSongsById[songId]
                    if (song == null) {
                        writeJsonError(out, 404, "Not Found", "Canción no encontrada.")
                    } else {
                        val json = LocalLanProtocol.encodeFullSong(
                            LocalLanProtocol.toFullSong(song, currentTagsById)
                        )
                        writeResponse(out, 200, "OK", "application/json; charset=utf-8", json.toByteArray(Charsets.UTF_8))
                    }
                    socket.close()
                }

                path == "/api/events" -> {
                    // Keep socket open for SSE streaming
                    socket.soTimeout = 0
                    val headerBytes = (
                        "HTTP/1.1 200 OK\r\n" +
                            "Content-Type: text/event-stream; charset=utf-8\r\n" +
                            "Cache-Control: no-cache\r\n" +
                            "Connection: keep-alive\r\n" +
                            "Access-Control-Allow-Origin: *\r\n" +
                            "X-Accel-Buffering: no\r\n\r\n"
                        ).toByteArray(Charsets.UTF_8)
                    out.write(headerBytes)
                    out.flush()

                    val sseClient = SseClient(socket, out)
                    sseClients.add(sseClient)
                    _connectedClients.value = sseClients.size

                    // Push current snapshot immediately on connect
                    if (!sseClient.sendEvent("snapshot", currentSnapshotJson)) {
                        removeClient(sseClient)
                        return
                    }

                    // Block until client disconnects or server stops
                    try {
                        while (running.get() && !socket.isClosed) {
                            val b = socket.getInputStream().read()
                            if (b == -1) break
                        }
                    } catch (_: Exception) {
                        // Client disconnected
                    } finally {
                        removeClient(sseClient)
                    }
                }

                else -> {
                    writeJsonError(out, 404, "Not Found", "Ruta no encontrada.")
                    socket.close()
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "Client closed: ${e.message}")
            runCatching { socket.close() }
        }
    }

    private fun isAuthorized(providedPin: String?): Boolean {
        if (pin.isNullOrBlank()) return true
        return providedPin?.trim() == pin.trim()
    }

    private fun broadcastSnapshot(json: String) {
        val dead = mutableListOf<SseClient>()
        for (client in sseClients) {
            if (!client.sendEvent("snapshot", json)) {
                dead.add(client)
            }
        }
        if (dead.isNotEmpty()) {
            dead.forEach(::removeClient)
        }
    }

    private fun sendHeartbeat() {
        val dead = mutableListOf<SseClient>()
        for (client in sseClients) {
            if (!client.sendComment("ping")) {
                dead.add(client)
            }
        }
        if (dead.isNotEmpty()) {
            dead.forEach(::removeClient)
        }
    }

    private fun removeClient(client: SseClient) {
        client.close()
        sseClients.remove(client)
        _connectedClients.value = sseClients.size
    }

    private fun parseQuery(query: String): Map<String, String> =
        query.split('&')
            .mapNotNull { pair ->
                val eq = pair.indexOf('=')
                if (eq <= 0) return@mapNotNull null
                val k = runCatching { URLDecoder.decode(pair.substring(0, eq), "UTF-8") }.getOrNull() ?: return@mapNotNull null
                val v = runCatching { URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }.getOrNull() ?: ""
                k to v
            }.toMap()

    private fun writeJsonError(out: OutputStream, code: Int, reason: String, message: String) {
        val json = JSONObject().put("error", message).toString().toByteArray(Charsets.UTF_8)
        writeResponse(out, code, reason, "application/json; charset=utf-8", json)
    }

    private fun writeResponse(
        out: OutputStream,
        code: Int,
        reason: String,
        contentType: String,
        body: ByteArray
    ) {
        val headers = (
            "HTTP/1.1 $code $reason\r\n" +
                "Content-Type: $contentType\r\n" +
                "Content-Length: ${body.size}\r\n" +
                "Cache-Control: no-store\r\n" +
                "Access-Control-Allow-Origin: *\r\n" +
                "Connection: close\r\n\r\n"
            ).toByteArray(Charsets.UTF_8)
        out.write(headers)
        if (body.isNotEmpty()) out.write(body)
        out.flush()
    }

    private class SseClient(
        private val socket: Socket,
        private val out: OutputStream
    ) {
        private val lock = Any()

        fun sendEvent(event: String, data: String): Boolean = synchronized(lock) {
            runCatching {
                val payload = "event: $event\ndata: $data\n\n".toByteArray(Charsets.UTF_8)
                out.write(payload)
                out.flush()
                true
            }.getOrDefault(false)
        }

        fun sendComment(comment: String): Boolean = synchronized(lock) {
            runCatching {
                out.write(": $comment\n\n".toByteArray(Charsets.UTF_8))
                out.flush()
                true
            }.getOrDefault(false)
        }

        fun close() {
            runCatching { socket.close() }
        }
    }

    private companion object {
        const val TAG = "ModeratorLanServer"
    }
}
