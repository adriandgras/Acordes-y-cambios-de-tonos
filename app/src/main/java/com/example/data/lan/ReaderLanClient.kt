package com.example.data.lan

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URLEncoder

sealed class LanHttpResult<out T> {
    data class Success<T>(val data: T) : LanHttpResult<T>()
    data object Unauthorized : LanHttpResult<Nothing>()
    data class Error(val messageEs: String) : LanHttpResult<Nothing>()
}

/**
 * Raw TCP HTTP/1.1 + SSE client for local Wi-Fi/hotspot sessions.
 * Uses raw Sockets to avoid global cleartext config and to support explicit Wi-Fi Network binding
 * when a reader's phone is connected to a mobile hotspot with no internet access.
 */
class ReaderLanClient(
    private val socketProvider: () -> Socket = { Socket() }
) {

    @Volatile
    private var activeEventSocket: Socket? = null

    suspend fun fetchState(
        host: String,
        port: Int,
        pin: String?
    ): LanHttpResult<LanRoomSnapshot> = withContext(Dispatchers.IO) {
        val path = appendPin("/api/state", pin)
        when (val res = performGet(host, port, path, pin)) {
            is LanHttpResult.Success -> {
                runCatching {
                    LocalLanProtocol.decodeRoomSnapshot(res.data)
                }.fold(
                    onSuccess = { LanHttpResult.Success(it) },
                    onFailure = { LanHttpResult.Error("Respuesta inválida del moderador.") }
                )
            }
            is LanHttpResult.Unauthorized -> LanHttpResult.Unauthorized
            is LanHttpResult.Error -> res
        }
    }

    suspend fun fetchSong(
        host: String,
        port: Int,
        songId: String,
        pin: String?
    ): LanHttpResult<LanSongFull> = withContext(Dispatchers.IO) {
        val encodedId = URLEncoder.encode(songId, "UTF-8")
        val path = appendPin("/api/song/$encodedId", pin)
        when (val res = performGet(host, port, path, pin)) {
            is LanHttpResult.Success -> {
                runCatching {
                    LocalLanProtocol.decodeFullSong(res.data)
                }.fold(
                    onSuccess = { LanHttpResult.Success(it) },
                    onFailure = { LanHttpResult.Error("No se pudo leer la canción.") }
                )
            }
            is LanHttpResult.Unauthorized -> LanHttpResult.Unauthorized
            is LanHttpResult.Error -> res
        }
    }

    /**
     * Subscribes to `/api/events` SSE stream with automatic reconnect until cancelled.
     */
    suspend fun streamEvents(
        host: String,
        port: Int,
        pin: String?,
        onSnapshot: (LanRoomSnapshot) -> Unit,
        onConnectionChanged: (connected: Boolean, messageEs: String?) -> Unit,
        onUnauthorized: () -> Unit
    ) = withContext(Dispatchers.IO) {
        val path = appendPin("/api/events", pin)
        while (currentCoroutineContext().isActive) {
            var socket: Socket? = null
            try {
                socket = createConnectedSocket(host, port, connectTimeoutMs = 5000)
                socket.soTimeout = 30_000
                activeEventSocket = socket

                val req = buildGetRequest(host, port, path, pin, accept = "text/event-stream", close = false)
                socket.getOutputStream().apply {
                    write(req.toByteArray(Charsets.UTF_8))
                    flush()
                }

                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                val statusLine = reader.readLine()
                    ?: throw IllegalStateException("Conexión cerrada por el moderador.")
                val statusCode = parseStatusCode(statusLine)

                // Consume headers
                while (true) {
                    val h = reader.readLine() ?: break
                    if (h.isEmpty()) break
                }

                if (statusCode == 401) {
                    onUnauthorized()
                    return@withContext
                }
                if (statusCode != 200) {
                    throw IllegalStateException("Error HTTP $statusCode")
                }

                onConnectionChanged(true, null)

                var eventName = ""
                val dataBuffer = StringBuilder()
                while (currentCoroutineContext().isActive) {
                    val line = reader.readLine() ?: break
                    when {
                        line.startsWith(":") -> {
                            // Heartbeat comment keeps socket alive
                        }
                        line.startsWith("event:") -> {
                            eventName = line.removePrefix("event:").trim()
                        }
                        line.startsWith("data:") -> {
                            if (dataBuffer.isNotEmpty()) dataBuffer.append('\n')
                            dataBuffer.append(line.removePrefix("data:").trimStart())
                        }
                        line.isEmpty() -> {
                            if (eventName == "snapshot" && dataBuffer.isNotEmpty()) {
                                val raw = dataBuffer.toString()
                                runCatching { LocalLanProtocol.decodeRoomSnapshot(raw) }
                                    .onSuccess(onSnapshot)
                            }
                            eventName = ""
                            dataBuffer.clear()
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (currentCoroutineContext().isActive) {
                    onConnectionChanged(false, "Reconectando con el moderador…")
                }
            } finally {
                runCatching { socket?.close() }
                if (activeEventSocket === socket) activeEventSocket = null
            }

            if (currentCoroutineContext().isActive) {
                delay(2000L)
            }
        }
    }

    fun closeStream() {
        runCatching { activeEventSocket?.close() }
        activeEventSocket = null
    }

    private fun performGet(
        host: String,
        port: Int,
        path: String,
        pin: String?
    ): LanHttpResult<String> {
        var socket: Socket? = null
        return try {
            socket = createConnectedSocket(host, port, connectTimeoutMs = 4500)
            socket.soTimeout = 7000
            val req = buildGetRequest(host, port, path, pin, accept = "application/json", close = true)
            socket.getOutputStream().apply {
                write(req.toByteArray(Charsets.UTF_8))
                flush()
            }

            val input = BufferedInputStream(socket.getInputStream())
            val statusLine = readAsciiLine(input)
                ?: return LanHttpResult.Error("El moderador no respondió.")
            val statusCode = parseStatusCode(statusLine)

            var contentLength = -1
            while (true) {
                val line = readAsciiLine(input) ?: break
                if (line.isEmpty()) break
                if (line.lowercase().startsWith("content-length:")) {
                    contentLength = line.substringAfter(':').trim().toIntOrNull() ?: -1
                }
            }

            if (statusCode == 401) return LanHttpResult.Unauthorized
            if (statusCode !in 200..299) {
                return LanHttpResult.Error("No se pudo conectar (código $statusCode).")
            }

            val bodyBytes = if (contentLength >= 0) {
                readExactBytes(input, contentLength)
            } else {
                input.readBytes()
            }
            LanHttpResult.Success(String(bodyBytes, Charsets.UTF_8))
        } catch (e: Exception) {
            LanHttpResult.Error(
                "No se alcanzó $host:$port. Verifica que ambos estén en la misma zona Wi-Fi o router."
            )
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun createConnectedSocket(host: String, port: Int, connectTimeoutMs: Int): Socket {
        val sock = runCatching { socketProvider() }.getOrElse { Socket() }
        sock.tcpNoDelay = true
        sock.connect(InetSocketAddress(host, port), connectTimeoutMs)
        return sock
    }

    private fun buildGetRequest(
        host: String,
        port: Int,
        path: String,
        pin: String?,
        accept: String,
        close: Boolean
    ): String = buildString {
        append("GET ").append(path).append(" HTTP/1.1\r\n")
        append("Host: ").append(host).append(':').append(port).append("\r\n")
        append("Accept: ").append(accept).append("\r\n")
        if (!pin.isNullOrBlank()) {
            append("X-Room-Pin: ").append(pin.trim()).append("\r\n")
        }
        append("Connection: ").append(if (close) "close" else "keep-alive").append("\r\n\r\n")
    }

    private fun appendPin(path: String, pin: String?): String {
        val p = pin?.trim().orEmpty()
        if (p.isEmpty()) return path
        val sep = if (path.contains('?')) '&' else '?'
        return "$path${sep}pin=${URLEncoder.encode(p, "UTF-8")}"
    }

    private fun parseStatusCode(statusLine: String): Int {
        val parts = statusLine.split(' ')
        return parts.getOrNull(1)?.toIntOrNull() ?: 0
    }

    private fun readAsciiLine(input: InputStream): String? {
        val out = ByteArrayOutputStream()
        var sawAny = false
        while (true) {
            val b = input.read()
            if (b == -1) return if (sawAny) String(out.toByteArray(), Charsets.UTF_8) else null
            sawAny = true
            if (b == '\n'.code) {
                val bytes = out.toByteArray()
                val len = if (bytes.isNotEmpty() && bytes.last() == '\r'.code.toByte()) bytes.size - 1 else bytes.size
                return String(bytes, 0, len, Charsets.UTF_8)
            }
            out.write(b)
        }
    }

    private fun readExactBytes(input: InputStream, count: Int): ByteArray {
        val buf = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = input.read(buf, offset, count - offset)
            if (read == -1) break
            offset += read
        }
        return if (offset == count) buf else buf.copyOf(offset)
    }
}
