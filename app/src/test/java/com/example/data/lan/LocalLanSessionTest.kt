package com.example.data.lan

import com.example.data.model.Song
import com.example.data.model.Tag
import com.example.domain.chord.AccidentalSpelling
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocalLanSessionTest {

    @Test
    fun classifyInterface_detectsMobileHotspotAndWifiRouter() {
        assertEquals(LanInterfaceKind.HOTSPOT, LanNetworkUtils.classifyInterface("ap0", "192.168.43.1"))
        assertEquals(LanInterfaceKind.HOTSPOT, LanNetworkUtils.classifyInterface("swlan0", "192.168.187.1"))
        assertEquals(LanInterfaceKind.HOTSPOT, LanNetworkUtils.classifyInterface("softap0", "192.168.49.1"))
        assertEquals(LanInterfaceKind.HOTSPOT, LanNetworkUtils.classifyInterface("wlan1", "192.168.43.1"))
        assertEquals(LanInterfaceKind.WIFI_ROUTER, LanNetworkUtils.classifyInterface("wlan0", "192.168.1.42"))
        assertEquals(LanInterfaceKind.WIFI_ROUTER, LanNetworkUtils.classifyInterface("eth0", "10.0.0.15"))
    }

    @Test
    fun isPrivateLanIpv4_acceptsOnlyRfc1918() {
        assertTrue(LanNetworkUtils.isPrivateLanIpv4("192.168.43.1"))
        assertTrue(LanNetworkUtils.isPrivateLanIpv4("192.168.1.10"))
        assertTrue(LanNetworkUtils.isPrivateLanIpv4("10.0.0.5"))
        assertTrue(LanNetworkUtils.isPrivateLanIpv4("172.16.5.2"))
        assertTrue(LanNetworkUtils.isPrivateLanIpv4("172.31.255.1"))

        assertFalse(LanNetworkUtils.isPrivateLanIpv4("172.32.0.1"))
        assertFalse(LanNetworkUtils.isPrivateLanIpv4("8.8.8.8"))
        assertFalse(LanNetworkUtils.isPrivateLanIpv4("127.0.0.1"))
        assertFalse(LanNetworkUtils.isPrivateLanIpv4("not-an-ip"))
    }

    @Test
    fun parseEndpoint_supportsUrlHostPortAndBareIp() {
        val full = LanNetworkUtils.parseEndpoint("http://192.168.43.1:9001/?pin=4821")
        assertNotNull(full)
        assertEquals("192.168.43.1", full!!.host)
        assertEquals(9001, full.port)
        assertEquals("4821", full.pin)

        val hostPort = LanNetworkUtils.parseEndpoint("192.168.1.24:8765", fallbackPin = "1234")
        assertNotNull(hostPort)
        assertEquals("192.168.1.24", hostPort!!.host)
        assertEquals(8765, hostPort.port)
        assertEquals("1234", hostPort.pin)

        val bare = LanNetworkUtils.parseEndpoint("192.168.43.1")
        assertNotNull(bare)
        assertEquals("192.168.43.1", bare!!.host)
        assertEquals(DEFAULT_LAN_PORT, bare.port)
        assertNull(bare.pin)

        assertNull(LanNetworkUtils.parseEndpoint("   "))
    }

    @Test
    fun discoveryBeacon_roundTrips() {
        val payload = LocalLanProtocol.encodeDiscoveryBeacon(
            port = 8765,
            roomName = "Ensayo Domingo",
            moderatorName = "Adrian",
            pinRequired = true,
            songCount = 12,
            activeSongTitle = "A Dios sea la Gloria"
        )
        val decoded = LocalLanProtocol.decodeDiscoveryBeacon("192.168.1.18", payload)
        assertNotNull(decoded)
        assertEquals("192.168.1.18", decoded!!.host)
        assertEquals(8765, decoded.port)
        assertEquals("Ensayo Domingo", decoded.roomName)
        assertEquals("Adrian", decoded.moderatorName)
        assertTrue(decoded.pinRequired)
        assertEquals(12, decoded.songCount)
        assertEquals("A Dios sea la Gloria", decoded.activeSongTitle)

        assertNull(LocalLanProtocol.decodeDiscoveryBeacon("192.168.1.18", """{"magic":"OTHER"}"""))
    }

    @Test
    fun serverAndClient_enforcesPinFetchesSongAndStreamsLiveUpdates() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = ModeratorLanServer(
            roomName = "Culto Dominical",
            moderatorName = "Director",
            pin = "4321",
            preferredPort = 0
        )
        val port = server.start(scope).getOrThrow()
        assertTrue(port > 0)

        val song = Song(
            id = "s1",
            title = "A Dios sea la Gloria",
            artist = "",
            originalKey = "D",
            timeSignature = "4/4",
            content = "**Coro**\n||: D D/F# | G(3t) D/F# |"
        )
        val tag = Tag(id = "t1", name = "Domingo")
        server.updateState(
            songs = listOf(song.copy(tagIds = listOf("t1"))),
            tags = listOf(tag),
            activeSong = LocalLanProtocol.buildActiveSong(song, semitones = 0, spelling = AccidentalSpelling.AUTO)
        )

        val client = ReaderLanClient()
        try {
            // Wrong PIN must be rejected with 401 Unauthorized
            val denied = client.fetchState("127.0.0.1", port, pin = "0000")
            assertTrue(denied is LanHttpResult.Unauthorized)

            // Valid PIN returns snapshot
            val stateRes = client.fetchState("127.0.0.1", port, pin = "4321")
            assertTrue(stateRes is LanHttpResult.Success)
            val snap = (stateRes as LanHttpResult.Success).data
            assertEquals("Culto Dominical", snap.roomName)
            assertEquals(1, snap.songs.size)
            assertEquals("D", snap.activeSong?.currentKey)

            // Read full song in read-only mode
            val songRes = client.fetchSong("127.0.0.1", port, songId = "s1", pin = "4321")
            assertTrue(songRes is LanHttpResult.Success)
            val full = (songRes as LanHttpResult.Success).data
            assertEquals("A Dios sea la Gloria", full.title)
            assertTrue(full.folders.contains("Domingo"))

            // SSE stream receives initial snapshot and subsequent live transposition update
            val initialEvent = CompletableDeferred<LanRoomSnapshot>()
            val transposedEvent = CompletableDeferred<LanRoomSnapshot>()
            val streamJob = scope.launch {
                client.streamEvents(
                    host = "127.0.0.1",
                    port = port,
                    pin = "4321",
                    onSnapshot = { incoming ->
                        if (!initialEvent.isCompleted) {
                            initialEvent.complete(incoming)
                        } else if (incoming.activeSong?.currentKey == "E" && !transposedEvent.isCompleted) {
                            transposedEvent.complete(incoming)
                        }
                    },
                    onConnectionChanged = { _, _ -> },
                    onUnauthorized = {}
                )
            }

            withTimeout(5000L) {
                val first = initialEvent.await()
                assertEquals("D", first.activeSong?.currentKey)
            }

            // Moderator transposes D -> E (+2 semitones)
            server.updateState(
                songs = listOf(song),
                tags = listOf(tag),
                activeSong = LocalLanProtocol.buildActiveSong(song, semitones = 2, spelling = AccidentalSpelling.SHARP)
            )

            withTimeout(5000L) {
                val updated = transposedEvent.await()
                assertEquals("E", updated.activeSong?.currentKey)
                assertTrue(updated.activeSong!!.transposedContent.contains("||: E E/G# | A(3t) E/G# |"))
            }

            streamJob.cancel()
        } finally {
            client.closeStream()
            server.stop()
            scope.cancel()
        }
    }

    @Test
    fun webViewerHtml_containsLiveEndpoints() {
        val html = LanWebViewerHtml.build()
        assertTrue(html.contains("/api/state"))
        assertTrue(html.contains("/api/events"))
        assertTrue(html.contains("/api/song/"))
    }
}
