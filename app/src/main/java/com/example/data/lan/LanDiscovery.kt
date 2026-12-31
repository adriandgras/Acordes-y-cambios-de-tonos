package com.example.data.lan

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

/**
 * Best-effort UDP LAN beacon broadcaster for Wi-Fi routers (where broadcast works reliably).
 * Mobile hotspots sometimes drop UDP broadcast; QR code + direct IP:port always works as primary path.
 */
class LanBeaconBroadcaster {
    private var job: Job? = null

    fun start(
        scope: CoroutineScope,
        beaconProvider: () -> String
    ) {
        stop()
        job = scope.launch(Dispatchers.IO) {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket().apply { broadcast = true }
                while (isActive) {
                    val payload = beaconProvider().toByteArray(Charsets.UTF_8)
                    val targets = linkedSetOf("255.255.255.255")
                    LanNetworkUtils.listLanInterfaces().forEach { iface ->
                        iface.broadcastAddress?.let { targets.add(it) }
                    }
                    for (host in targets) {
                        runCatching {
                            val packet = DatagramPacket(
                                payload,
                                payload.size,
                                InetAddress.getByName(host),
                                DISCOVERY_UDP_PORT
                            )
                            socket.send(packet)
                        }
                    }
                    delay(2000L)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "UDP beacon stopped: ${e.message}")
            } finally {
                runCatching { socket?.close() }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    private companion object {
        const val TAG = "LanBeaconBroadcaster"
    }
}

/**
 * Listens for UDP beacons from active Moderators on the same Wi-Fi router / subnet.
 */
class LanBeaconListener {
    private val _discoveredRooms = MutableStateFlow<List<LanDiscoveredRoom>>(emptyList())
    val discoveredRooms: StateFlow<List<LanDiscoveredRoom>> = _discoveredRooms.asStateFlow()

    private var job: Job? = null
    private var socket: DatagramSocket? = null

    fun start(scope: CoroutineScope) {
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.IO) {
            val roomsMap = linkedMapOf<String, LanDiscoveredRoom>()
            try {
                val ds = DatagramSocket(null).apply {
                    reuseAddress = true
                    bind(java.net.InetSocketAddress(DISCOVERY_UDP_PORT))
                    soTimeout = 1500
                }
                socket = ds
                val buffer = ByteArray(2048)
                while (isActive) {
                    try {
                        val packet = DatagramPacket(buffer, buffer.size)
                        ds.receive(packet)
                        val senderIp = packet.address?.hostAddress ?: continue
                        val msg = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
                        val room = LocalLanProtocol.decodeDiscoveryBeacon(senderIp, msg) ?: continue
                        roomsMap["${room.host}:${room.port}"] = room
                    } catch (_: SocketTimeoutException) {
                        // Prune stale entries below
                    }
                    val now = System.currentTimeMillis()
                    roomsMap.entries.removeAll { (_, r) -> now - r.lastSeenMillis > STALE_TIMEOUT_MS }
                    _discoveredRooms.value = roomsMap.values.sortedBy { it.roomName.lowercase() }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "UDP discovery unavailable: ${e.message}")
            } finally {
                runCatching { socket?.close() }
                socket = null
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        runCatching { socket?.close() }
        socket = null
        _discoveredRooms.value = emptyList()
    }

    private companion object {
        const val TAG = "LanBeaconListener"
        const val STALE_TIMEOUT_MS = 8000L
    }
}
