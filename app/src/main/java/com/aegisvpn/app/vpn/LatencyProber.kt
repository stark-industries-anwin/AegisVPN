package com.aegisvpn.app.vpn

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Measures real TCP handshake latency (RTT in ms) to a WireGuard endpoint host.
 * Returns null if the host cannot be reached via TCP (no fake numbers).
 */
object LatencyProber {

    suspend fun measureEndpointMs(endpoint: String, timeoutMs: Int = 1800): Long? =
        withContext(Dispatchers.IO) {
            val host = extractHost(endpoint) ?: return@withContext null
            val candidatePorts = listOfNotNull(
                extractPort(endpoint),
                443,
                80
            ).distinct()

            for (port in candidatePorts) {
                val rtt = probeTcp(host, port, timeoutMs)
                if (rtt != null) return@withContext rtt
            }
            null
        }

    private fun probeTcp(host: String, port: Int, timeoutMs: Int): Long? = runCatching {
        val startNs = System.nanoTime()
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), timeoutMs)
        }
        ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
    }.getOrNull()

    private fun extractHost(endpoint: String): String? {
        val trimmed = endpoint.trim()
        if (trimmed.isBlank() || trimmed == "—" || trimmed.equals("Unset", ignoreCase = true)) {
            return null
        }
        // IPv6 [addr]:port
        if (trimmed.startsWith("[")) {
            return trimmed.substringAfter("[").substringBefore("]").ifBlank { null }
        }
        return trimmed.substringBeforeLast(":").ifBlank { null }
    }

    private fun extractPort(endpoint: String): Int? {
        val trimmed = endpoint.trim()
        val portStr = if (trimmed.startsWith("[")) {
            trimmed.substringAfter("]:", "")
        } else {
            trimmed.substringAfterLast(":", "")
        }
        return portStr.toIntOrNull()?.takeIf { it in 1..65535 }
    }
}
