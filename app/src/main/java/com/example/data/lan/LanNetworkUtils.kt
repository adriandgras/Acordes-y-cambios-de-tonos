package com.example.data.lan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URI

enum class LanInterfaceKind(val labelEs: String) {
    HOTSPOT("Zona Wi-Fi móvil"),
    WIFI_ROUTER("Wi-Fi / Router"),
    OTHER("Red local")
}

data class LanInterfaceAddress(
    val interfaceName: String,
    val ipAddress: String,
    val broadcastAddress: String?,
    val kind: LanInterfaceKind
)

data class ParsedLanEndpoint(
    val host: String,
    val port: Int,
    val pin: String?
)

object LanNetworkUtils {

    /**
     * Enumerates active IPv4 private LAN interfaces, detecting both Android mobile hotspot
     * (`ap*`, `swlan*`, `softap*`, `wlan1/2`, `rndis*`) and Wi-Fi router (`wlan0`, `eth*`).
     */
    fun listLanInterfaces(): List<LanInterfaceAddress> {
        val result = mutableListOf<LanInterfaceAddress>()
        val interfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull() ?: return emptyList()
        while (interfaces.hasMoreElements()) {
            val ni = interfaces.nextElement()
            val isActive = runCatching { ni.isUp && !ni.isLoopback }.getOrDefault(false)
            if (!isActive) continue

            val name = ni.name.orEmpty().lowercase()
            // Skip cellular data interfaces
            if (name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("pdp")) continue

            for (ia in ni.interfaceAddresses) {
                val addr = ia.address
                if (addr !is Inet4Address || addr.isLoopbackAddress) continue
                val ip = addr.hostAddress ?: continue
                if (!isPrivateLanIpv4(ip)) continue

                val kind = classifyInterface(name, ip)
                val bcast = ia.broadcast?.hostAddress?.takeIf { it.isNotBlank() }
                result.add(
                    LanInterfaceAddress(
                        interfaceName = ni.name.orEmpty(),
                        ipAddress = ip,
                        broadcastAddress = bcast,
                        kind = kind
                    )
                )
            }
        }

        return result.sortedWith(
            compareBy<LanInterfaceAddress>(
                {
                    when (it.kind) {
                        LanInterfaceKind.HOTSPOT -> 0
                        LanInterfaceKind.WIFI_ROUTER -> 1
                        LanInterfaceKind.OTHER -> 2
                    }
                },
                { it.interfaceName }
            )
        )
    }

    fun classifyInterface(interfaceName: String, ipAddress: String): LanInterfaceKind {
        val lower = interfaceName.lowercase()
        val isHotspotName = lower.startsWith("ap") ||
            lower.startsWith("swlan") ||
            lower.startsWith("softap") ||
            lower.startsWith("tether") ||
            lower.startsWith("rndis") ||
            lower.startsWith("wlan1") ||
            lower.startsWith("wlan2") ||
            lower.startsWith("bt-pan")
        if (isHotspotName || ipAddress.startsWith("192.168.43.") || ipAddress.startsWith("192.168.49.")) {
            return LanInterfaceKind.HOTSPOT
        }
        if (lower.startsWith("wlan") || lower.startsWith("eth") || lower.startsWith("en")) {
            return LanInterfaceKind.WIFI_ROUTER
        }
        return LanInterfaceKind.OTHER
    }

    fun isPrivateLanIpv4(ip: String): Boolean {
        val parts = ip.split('.')
        if (parts.size != 4) return false
        val nums = parts.map { it.toIntOrNull() ?: return false }
        if (nums.any { it !in 0..255 }) return false
        val (a, b) = nums
        return a == 10 ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168)
    }

    /**
     * Parses user input such as:
     * - `http://192.168.43.1:8765/?pin=1234`
     * - `192.168.1.24:8765`
     * - `192.168.43.1`
     */
    fun parseEndpoint(rawInput: String, fallbackPin: String? = null): ParsedLanEndpoint? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null
        val normalized = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "http://$trimmed"
        }
        return runCatching {
            val uri = URI(normalized)
            val host = uri.host?.trim().orEmpty()
            if (host.isEmpty()) return null
            val port = if (uri.port in 1..65535) uri.port else DEFAULT_LAN_PORT
            val queryPin = uri.rawQuery
                ?.split('&')
                ?.firstOrNull { it.startsWith("pin=") }
                ?.substringAfter("pin=")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            ParsedLanEndpoint(
                host = host,
                port = port,
                pin = queryPin ?: fallbackPin?.trim()?.takeIf { it.isNotEmpty() }
            )
        }.getOrNull()
    }

    /**
     * Finds the active Wi-Fi [Network] so sockets targeting a private hotspot without internet
     * still travel over Wi-Fi even if the reader's phone has mobile data turned on.
     */
    @Suppress("DEPRECATION")
    fun findWifiNetwork(context: Context): Network? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
        return cm.allNetworks.firstOrNull { net ->
            val caps = cm.getNetworkCapabilities(net) ?: return@firstOrNull false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        }
    }

    fun generatePin(length: Int = 4): String {
        val chars = "0123456789"
        return buildString(length) {
            repeat(length) {
                append(chars[(Math.random() * chars.length).toInt().coerceIn(0, chars.lastIndex)])
            }
        }
    }

    fun generateJoinUrl(ip: String, port: Int, pin: String?): String {
        val base = "http://$ip:$port"
        return if (!pin.isNullOrBlank()) "$base/?pin=$pin" else base
    }
}

object LanQrGenerator {

    fun generateQrBitmap(content: String, sizePx: Int = 512): ImageBitmap? {
        if (content.isBlank()) return null
        return runCatching {
            val hints = mapOf(
                EncodeHintType.MARGIN to 1,
                EncodeHintType.CHARACTER_SET to "UTF-8"
            )
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val pixels = IntArray(sizePx * sizePx)
            for (y in 0 until sizePx) {
                val offset = y * sizePx
                for (x in 0 until sizePx) {
                    pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
                }
            }
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            bitmap.setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
            bitmap.asImageBitmap()
        }.getOrNull()
    }
}
