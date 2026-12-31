package com.aegisvpn.app.model

import android.graphics.drawable.Drawable

enum class VpnMode(val label: String, val subtitle: String) {
    FREE_SERVERS("Global VPN", "Live free servers"),
    ENCRYPTED_DNS("DNS Shield", "Zero-server DoH"),
    WIREGUARD("WireGuard", "Custom .conf")
}

enum class VpnStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    DISCONNECTING,
    ERROR
}

enum class SplitTunnelMode(val label: String, val description: String) {
    OFF("Off", "All apps use the VPN tunnel"),
    EXCLUDE("Exclude Apps", "Selected apps bypass the VPN"),
    INCLUDE("Include Only", "Only selected apps use the VPN")
}

enum class DnsProvider(
    val id: String,
    val displayName: String,
    val tagline: String,
    val dohUrl: String,
    val hostname: String,
    val bootstrapIps: List<String>,
    val plainDnsFallback: String,
    val blocksTrackers: Boolean = false
) {
    CLOUDFLARE(
        id = "cloudflare",
        displayName = "Cloudflare",
        tagline = "Ultra-fast global privacy DNS",
        dohUrl = "https://cloudflare-dns.com/dns-query",
        hostname = "cloudflare-dns.com",
        bootstrapIps = listOf("1.1.1.1", "1.0.0.1"),
        plainDnsFallback = "1.1.1.1"
    ),
    ADGUARD(
        id = "adguard",
        displayName = "AdGuard DNS",
        tagline = "Blocks ads, trackers & phishing",
        dohUrl = "https://dns.adguard-dns.com/dns-query",
        hostname = "dns.adguard-dns.com",
        bootstrapIps = listOf("94.140.14.14", "94.140.15.15"),
        plainDnsFallback = "94.140.14.14",
        blocksTrackers = true
    ),
    QUAD9(
        id = "quad9",
        displayName = "Quad9",
        tagline = "Security & malware blocking",
        dohUrl = "https://dns.quad9.net/dns-query",
        hostname = "dns.quad9.net",
        bootstrapIps = listOf("9.9.9.9", "149.112.112.112"),
        plainDnsFallback = "9.9.9.9",
        blocksTrackers = true
    ),
    GOOGLE(
        id = "google",
        displayName = "Google Public DNS",
        tagline = "Reliable low-latency resolver",
        dohUrl = "https://dns.google/dns-query",
        hostname = "dns.google",
        bootstrapIps = listOf("8.8.8.8", "8.8.4.4"),
        plainDnsFallback = "8.8.8.8"
    );

    companion object {
        fun fromId(id: String?): DnsProvider =
            entries.firstOrNull { it.id == id } ?: CLOUDFLARE
    }
}

data class VpnProfile(
    val id: String,
    val name: String,
    val endpoint: String,
    val address: String,
    val publicKey: String,
    val allowedIps: String,
    val dnsServers: String,
    val configText: String,
    val countryCode: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

data class PublicVpnServer(
    val id: String,
    val hostName: String,
    val ip: String,
    val countryCode: String,
    val countryName: String,
    val flag: String,
    val score: Long,
    val pingMs: Int?,
    val speedMbps: Float,
    val sessions: Int,
    val uptimeMs: Long,
    val operator: String,
    val ovpnConfig: String
)

data class AppInfo(
    val packageName: String,
    val label: String,
    val isSystemApp: Boolean,
    val icon: Drawable? = null
)

data class TrafficSample(
    val rxBytesPerSec: Long,
    val txBytesPerSec: Long,
    val timestampMs: Long = System.currentTimeMillis()
)

data class VpnStats(
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val rxBytesPerSec: Long = 0L,
    val txBytesPerSec: Long = 0L,
    val dnsQueries: Long = 0L,
    val dnsBlocked: Long = 0L,
    val connectedSinceMs: Long = 0L,
    val lastHandshakeMs: Long = 0L,
    val samples: List<TrafficSample> = emptyList()
)

data class VpnRuntimeState(
    val status: VpnStatus = VpnStatus.DISCONNECTED,
    val activeMode: VpnMode = VpnMode.FREE_SERVERS,
    val activeLabel: String = "Fastest Free Server",
    val activeEndpoint: String = "VPNGate Directory",
    val errorMessage: String? = null,
    val stats: VpnStats = VpnStats()
)

data class UserSettings(
    val selectedMode: VpnMode = VpnMode.FREE_SERVERS,
    val selectedDns: DnsProvider = DnsProvider.CLOUDFLARE,
    val activeProfileId: String? = null,
    val splitTunnelMode: SplitTunnelMode = SplitTunnelMode.OFF,
    val splitTunnelApps: Set<String> = emptySet(),
    val autoConnectOnBoot: Boolean = false,
    val overrideWireGuardDns: Boolean = false,
    val autoCheckUpdates: Boolean = true,
    val lastUpdateCheckMs: Long = 0L,
    val selectedCountryCode: String = VpnCountries.AUTO_CODE,
    val selectedPublicServerId: String? = null
)

object Formatters {
    fun bytes(bytes: Long): String {
        val b = bytes.coerceAtLeast(0L)
        return when {
            b < 1024L -> "$b B"
            b < 1024L * 1024L -> String.format("%.1f KB", b / 1024.0)
            b < 1024L * 1024L * 1024L -> String.format("%.2f MB", b / (1024.0 * 1024.0))
            else -> String.format("%.2f GB", b / (1024.0 * 1024.0 * 1024.0))
        }
    }

    fun speed(bytesPerSec: Long): String = "${bytes(bytesPerSec)}/s"

    fun duration(elapsedMs: Long): String {
        val totalSeconds = (elapsedMs / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format("%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%02d:%02d", minutes, seconds)
        }
    }
}
