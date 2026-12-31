package com.aegisvpn.app

import com.aegisvpn.app.model.DnsProvider
import com.aegisvpn.app.model.Formatters
import com.aegisvpn.app.model.SplitTunnelMode
import com.aegisvpn.app.model.UserSettings
import com.aegisvpn.app.model.VpnProfile
import com.aegisvpn.app.vpn.WireGuardConfigBuilder
import com.wireguard.crypto.KeyPair
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnUnitTests {

    private fun sampleProfile(): VpnProfile {
        val clientKp = KeyPair()
        val serverKp = KeyPair()
        val config = """
            [Interface]
            PrivateKey = ${clientKp.privateKey.toBase64()}
            Address = 10.66.66.2/32
            DNS = 9.9.9.9

            [Peer]
            PublicKey = ${serverKp.publicKey.toBase64()}
            Endpoint = 198.51.100.10:51820
            AllowedIPs = 0.0.0.0/0, ::/0
            PersistentKeepalive = 25
        """.trimIndent()
        return VpnProfile(
            id = "test-1",
            name = "Test Server",
            endpoint = "198.51.100.10:51820",
            address = "10.66.66.2/32",
            publicKey = serverKp.publicKey.toBase64(),
            allowedIps = "0.0.0.0/0, ::/0",
            dnsServers = "9.9.9.9",
            configText = config
        )
    }

    @Test
    fun wireGuardConfigBuilder_appliesExcludeAndDnsOverride() {
        val settings = UserSettings(
            selectedDns = DnsProvider.CLOUDFLARE,
            splitTunnelMode = SplitTunnelMode.EXCLUDE,
            splitTunnelApps = setOf("com.example.bank", "com.example.stream"),
            overrideWireGuardDns = true
        )
        val built = WireGuardConfigBuilder.build(
            profile = sampleProfile(),
            settings = settings,
            selfPackageName = "com.aegisvpn.app"
        )
        assertTrue(built.`interface`.excludedApplications.contains("com.example.bank"))
        assertTrue(built.`interface`.excludedApplications.contains("com.example.stream"))
        assertTrue(built.`interface`.excludedApplications.contains("com.aegisvpn.app"))
        assertEquals(listOf("1.1.1.1"), built.`interface`.dnsServers.map { it.hostAddress })
    }

    @Test
    fun wireGuardConfigBuilder_appliesIncludeOnly() {
        val settings = UserSettings(
            splitTunnelMode = SplitTunnelMode.INCLUDE,
            splitTunnelApps = setOf("com.android.chrome")
        )
        val built = WireGuardConfigBuilder.build(
            profile = sampleProfile(),
            settings = settings,
            selfPackageName = "com.aegisvpn.app"
        )
        assertEquals(setOf("com.android.chrome"), built.`interface`.includedApplications)
    }

    @Test
    fun formatters_bytesAndDuration() {
        assertEquals("512 B", Formatters.bytes(512))
        assertEquals("2.0 KB", Formatters.bytes(2048))
        assertEquals("1.50 MB", Formatters.bytes((1.5 * 1024 * 1024).toLong()))
        assertEquals("00:45", Formatters.duration(45_000L))
        assertEquals("01:02:03", Formatters.duration((3600 + 120 + 3) * 1000L))
    }
}
