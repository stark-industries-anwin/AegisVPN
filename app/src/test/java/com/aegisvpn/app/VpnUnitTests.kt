package com.aegisvpn.app

import com.aegisvpn.app.model.DnsProvider
import com.aegisvpn.app.model.Formatters
import com.aegisvpn.app.model.SplitTunnelMode
import com.aegisvpn.app.model.UserSettings
import com.aegisvpn.app.model.VpnCountries
import com.aegisvpn.app.model.VpnProfile
import com.aegisvpn.app.model.VpnRegion
import com.aegisvpn.app.update.AppUpdater
import com.aegisvpn.app.vpn.WireGuardConfigBuilder
import com.wireguard.crypto.KeyPair
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    @Test
    fun appUpdater_comparesSemanticVersions() {
        assertTrue(AppUpdater.isNewerVersion("v1.2.0", "1.1.0"))
        assertTrue(AppUpdater.isNewerVersion("v1.1.1", "1.1.0"))
        assertTrue(AppUpdater.isNewerVersion("2.0.0", "v1.9.9"))
        assertFalse(AppUpdater.isNewerVersion("v1.1.0", "1.1.0"))
        assertFalse(AppUpdater.isNewerVersion("v1.0.9", "1.1.0"))
    }

    @Test
    fun appUpdater_parsesGitHubReleaseJson() {
        val sampleJson = """
            {
              "tag_name": "v1.2.0",
              "body": "Faster DoH caching and UI polish",
              "html_url": "https://github.com/stark-industries-anwin/AegisVPN/releases/tag/v1.2.0",
              "assets": [
                {
                  "name": "AegisVPN-v1.2.0.apk",
                  "size": 32500000,
                  "digest": "sha256:abcdef0123456789",
                  "browser_download_url": "https://example.com/AegisVPN-v1.2.0.apk"
                }
              ]
            }
        """.trimIndent()
        val info = AppUpdater.parseLatestReleaseJson(sampleJson)
        assertNotNull(info)
        assertEquals("1.2.0", info?.version)
        assertEquals("v1.2.0", info?.tagName)
        assertEquals("AegisVPN-v1.2.0.apk", info?.apkFileName)
        assertEquals(32500000L, info?.apkSizeBytes)
        assertEquals("abcdef0123456789", info?.expectedSha256)
    }

    @Test
    fun vpnCountries_detectsFromProfileNameAndEndpoint() {
        assertEquals("IN", VpnCountries.detectCountryCode("mumbai-home-01", "198.51.100.1:51820"))
        assertEquals("IN", VpnCountries.detectCountryCode("IN-01", "198.51.100.1:51820"))
        assertEquals("DE", VpnCountries.detectCountryCode("de-fra-02", "fra.example.net:51820"))
        assertEquals("GB", VpnCountries.detectCountryCode("uk-fast", "198.51.100.2:51820"))
        assertEquals("SG", VpnCountries.detectCountryCode("sg_node", "198.51.100.3:51820"))
        assertEquals("MY", VpnCountries.detectCountryCode("MY-kul-01", "198.51.100.4:51820"))
        assertNull(VpnCountries.detectCountryCode("my-private-box", "203.0.113.5:51820"))
        assertNull(VpnCountries.detectCountryCode("fast-no-log-box", "203.0.113.6:51820"))
    }

    @Test
    fun vpnCountries_filtersByRegionQueryAndServers() {
        val counts = mapOf("IN" to 2, "DE" to 1)
        val asiaWithServers = VpnCountries.filter("", VpnRegion.ASIA, true, counts)
        assertEquals(listOf("IN"), asiaWithServers.map { it.code })

        val searchLondon = VpnCountries.filter("london", VpnRegion.ALL, false, emptyMap())
        assertEquals(listOf("GB"), searchLondon.map { it.code })

        val allWithServers = VpnCountries.filter("", VpnRegion.ALL, true, counts)
        assertEquals(setOf("IN", "DE"), allWithServers.map { it.code }.toSet())
    }
}
