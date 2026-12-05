package com.example.server

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.Locale

data class NetworkToolResult(
    val toolName: String,
    val target: String,
    val success: Boolean,
    val summary: String,
    val details: List<String>,
    val latencyMs: Long
)

/**
 * Real Android networking diagnostics: DNS resolution, HTTP probe, TCP port check, and Wake-on-LAN.
 */
object NetworkTools {

    suspend fun dnsLookup(rawHost: String): NetworkToolResult = withContext(Dispatchers.IO) {
        val host = rawHost.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore('/')
            .substringBefore(':')
        if (host.isBlank()) {
            return@withContext NetworkToolResult("DNS Lookup", rawHost, false, "Enter a valid hostname.", emptyList(), 0L)
        }
        val start = System.nanoTime()
        try {
            val addresses = InetAddress.getAllByName(host)
            val ms = (System.nanoTime() - start) / 1_000_000L
            val lines = addresses.mapIndexed { idx, addr ->
                val family = if (addr.address.size == 4) "IPv4" else "IPv6"
                "${idx + 1}. [$family] ${addr.hostAddress ?: "?"}"
            }
            NetworkToolResult(
                toolName = "DNS Lookup",
                target = host,
                success = true,
                summary = "Resolved ${addresses.size} record(s) in ${ms} ms",
                details = lines,
                latencyMs = ms
            )
        } catch (e: Exception) {
            val ms = (System.nanoTime() - start) / 1_000_000L
            NetworkToolResult(
                toolName = "DNS Lookup",
                target = host,
                success = false,
                summary = "Resolution failed: ${e.localizedMessage ?: e.javaClass.simpleName}",
                details = emptyList(),
                latencyMs = ms
            )
        }
    }

    suspend fun httpCheck(rawUrl: String): NetworkToolResult = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) {
            return@withContext NetworkToolResult("HTTP Check", rawUrl, false, "Enter a URL to probe.", emptyList(), 0L)
        }
        val normalized = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val start = System.nanoTime()
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(normalized).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "VenuServer-HealthCheck/1.0")
            }
            val code = conn.responseCode
            val message = conn.responseMessage.orEmpty()
            val ms = (System.nanoTime() - start) / 1_000_000L
            val contentType = conn.contentType ?: "unknown"
            val serverHeader = conn.getHeaderField("Server") ?: conn.getHeaderField("X-Powered-By") ?: "not disclosed"
            val ok = code in 200..399
            NetworkToolResult(
                toolName = "HTTP Check",
                target = normalized,
                success = ok,
                summary = "HTTP $code $message (${ms} ms)",
                details = listOf(
                    "Status: $code $message",
                    "Latency: ${ms} ms",
                    "Content-Type: $contentType",
                    "Server: $serverHeader"
                ),
                latencyMs = ms
            )
        } catch (e: Exception) {
            val ms = (System.nanoTime() - start) / 1_000_000L
            NetworkToolResult(
                toolName = "HTTP Check",
                target = normalized,
                success = false,
                summary = "Request failed: ${e.localizedMessage ?: e.javaClass.simpleName}",
                details = emptyList(),
                latencyMs = ms
            )
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun tcpPortProbe(rawHost: String, port: Int): NetworkToolResult = withContext(Dispatchers.IO) {
        val host = rawHost.trim()
        if (host.isBlank() || port !in 1..65535) {
            return@withContext NetworkToolResult(
                toolName = "TCP Port Probe",
                target = "$host:$port",
                success = false,
                summary = "Enter a valid host and port (1–65535).",
                details = emptyList(),
                latencyMs = 0L
            )
        }
        val start = System.nanoTime()
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), 3000)
                val ms = (System.nanoTime() - start) / 1_000_000L
                val remoteIp = socket.inetAddress?.hostAddress ?: host
                NetworkToolResult(
                    toolName = "TCP Port Probe",
                    target = "$host:$port",
                    success = true,
                    summary = "Port $port is OPEN (${ms} ms)",
                    details = listOf(
                        "Remote IP: $remoteIp",
                        "Port: $port (TCP)",
                        "Handshake: ${ms} ms"
                    ),
                    latencyMs = ms
                )
            }
        } catch (e: Exception) {
            val ms = (System.nanoTime() - start) / 1_000_000L
            NetworkToolResult(
                toolName = "TCP Port Probe",
                target = "$host:$port",
                success = false,
                summary = "Port $port closed or unreachable (${e.localizedMessage ?: "timeout"})",
                details = listOf("Elapsed: ${ms} ms"),
                latencyMs = ms
            )
        }
    }

    suspend fun sendWakeOnLan(rawMac: String, broadcastIp: String = "255.255.255.255"): NetworkToolResult =
        withContext(Dispatchers.IO) {
            val cleanHex = rawMac.trim().replace(":", "").replace("-", "").replace(".", "").uppercase(Locale.US)
            if (cleanHex.length != 12 || !cleanHex.all { it in '0'..'9' || it in 'A'..'F' }) {
                return@withContext NetworkToolResult(
                    toolName = "Wake on LAN",
                    target = rawMac,
                    success = false,
                    summary = "Invalid MAC address. Use format AA:BB:CC:DD:EE:FF.",
                    details = emptyList(),
                    latencyMs = 0L
                )
            }
            val start = System.nanoTime()
            try {
                val macBytes = ByteArray(6) { idx ->
                    cleanHex.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
                }
                val packetBytes = ByteArray(6 + 16 * 6)
                for (i in 0 until 6) packetBytes[i] = 0xFF.toByte()
                for (i in 6 until packetBytes.size step 6) {
                    System.arraycopy(macBytes, 0, packetBytes, i, 6)
                }
                val formattedMac = (0 until 12 step 2).joinToString(":") { cleanHex.substring(it, it + 2) }
                val address = InetAddress.getByName(broadcastIp.trim().ifBlank { "255.255.255.255" })
                DatagramSocket().use { socket ->
                    socket.broadcast = true
                    val packet = DatagramPacket(packetBytes, packetBytes.size, address, 9)
                    socket.send(packet)
                }
                val ms = (System.nanoTime() - start) / 1_000_000L
                NetworkToolResult(
                    toolName = "Wake on LAN",
                    target = formattedMac,
                    success = true,
                    summary = "Magic packet broadcast (102 bytes) sent to $formattedMac",
                    details = listOf(
                        "Broadcast: ${address.hostAddress}:9 (UDP)",
                        "Payload: 6×0xFF + 16×MAC"
                    ),
                    latencyMs = ms
                )
            } catch (e: Exception) {
                val ms = (System.nanoTime() - start) / 1_000_000L
                NetworkToolResult(
                    toolName = "Wake on LAN",
                    target = rawMac,
                    success = false,
                    summary = "Broadcast failed: ${e.localizedMessage ?: e.javaClass.simpleName}",
                    details = emptyList(),
                    latencyMs = ms
                )
            }
        }
}
