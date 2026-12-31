package com.aegisvpn.app.data

import android.content.Context
import com.aegisvpn.app.model.VpnCountries
import com.aegisvpn.app.model.VpnProfile
import com.wireguard.config.Config
import com.wireguard.crypto.KeyPair
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.StringReader
import java.util.UUID

/**
 * Stores WireGuard server profiles encrypted with Android Keystore AES-256-GCM.
 */
class ProfileRepository(private val context: Context) {

    private val storageFile = File(context.filesDir, "wireguard_profiles.enc")
    private val _profiles = MutableStateFlow<List<VpnProfile>>(emptyList())
    val profiles: StateFlow<List<VpnProfile>> = _profiles.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        if (!storageFile.exists()) {
            _profiles.value = emptyList()
            return@withContext
        }
        val list = runCatching {
            val encrypted = storageFile.readText(Charsets.UTF_8)
            val jsonText = KeystoreHelper.decrypt(encrypted)
            val array = JSONArray(jsonText)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val configText = obj.getString("configText")
                    val name = obj.getString("name")
                    val parsed = parseSummary(configText)
                    val storedCountry = obj.optString("countryCode").takeIf { it.isNotBlank() }
                    val resolvedCountry = storedCountry
                        ?: VpnCountries.detectCountryCode(name, parsed.endpoint)
                    add(
                        VpnProfile(
                            id = obj.getString("id"),
                            name = name,
                            endpoint = parsed.endpoint,
                            address = parsed.address,
                            publicKey = parsed.publicKey,
                            allowedIps = parsed.allowedIps,
                            dnsServers = parsed.dnsServers,
                            configText = configText,
                            countryCode = resolvedCountry,
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
        _profiles.value = list
    }

    suspend fun importProfile(
        name: String,
        rawConfig: String,
        countryCode: String? = null
    ): Result<VpnProfile> =
        withContext(Dispatchers.IO) {
            runCatching {
                val sanitizedName = name
                    .removeSuffix(".conf")
                    .trim()
                    .ifBlank { "WireGuard Server" }
                val config = Config.parse(BufferedReader(StringReader(rawConfig.trim())))
                val normalized = config.toWgQuickString()
                val summary = parseSummary(config)
                val resolvedCountry = countryCode?.takeIf { it.isNotBlank() }
                    ?: VpnCountries.detectCountryCode(sanitizedName, summary.endpoint)
                val profile = VpnProfile(
                    id = UUID.randomUUID().toString(),
                    name = sanitizedName,
                    endpoint = summary.endpoint,
                    address = summary.address,
                    publicKey = summary.publicKey,
                    allowedIps = summary.allowedIps,
                    dnsServers = summary.dnsServers,
                    configText = normalized,
                    countryCode = resolvedCountry,
                    createdAt = System.currentTimeMillis()
                )
                val updated = _profiles.value + profile
                persist(updated)
                _profiles.value = updated
                profile
            }
        }

    suspend fun assignCountry(id: String, countryCode: String?) = withContext(Dispatchers.IO) {
        val updated = _profiles.value.map { existing ->
            if (existing.id == id) {
                existing.copy(countryCode = countryCode?.uppercase()?.takeIf { it != VpnCountries.AUTO_CODE })
            } else {
                existing
            }
        }
        persist(updated)
        _profiles.value = updated
    }

    suspend fun updateProfile(id: String, name: String, rawConfig: String): Result<VpnProfile> =
        withContext(Dispatchers.IO) {
            runCatching {
                val config = Config.parse(BufferedReader(StringReader(rawConfig.trim())))
                val normalized = config.toWgQuickString()
                val summary = parseSummary(config)
                val updated = _profiles.value.map { existing ->
                    if (existing.id == id) {
                        existing.copy(
                            name = name.trim().ifBlank { existing.name },
                            endpoint = summary.endpoint,
                            address = summary.address,
                            publicKey = summary.publicKey,
                            allowedIps = summary.allowedIps,
                            dnsServers = summary.dnsServers,
                            configText = normalized
                        )
                    } else {
                        existing
                    }
                }
                persist(updated)
                _profiles.value = updated
                updated.first { it.id == id }
            }
        }

    suspend fun deleteProfile(id: String) = withContext(Dispatchers.IO) {
        val updated = _profiles.value.filterNot { it.id == id }
        persist(updated)
        _profiles.value = updated
    }

    fun getById(id: String?): VpnProfile? =
        if (id == null) null else _profiles.value.firstOrNull { it.id == id }

    fun generateKeyPair(): Pair<String, String> {
        val kp = KeyPair()
        return kp.privateKey.toBase64() to kp.publicKey.toBase64()
    }

    fun buildConfigText(
        privateKey: String,
        address: String,
        dns: String,
        peerPublicKey: String,
        presharedKey: String,
        endpoint: String,
        allowedIps: String,
        keepalive: String
    ): String = buildString {
        appendLine("[Interface]")
        appendLine("PrivateKey = ${privateKey.trim()}")
        appendLine("Address = ${address.trim()}")
        if (dns.isNotBlank()) {
            appendLine("DNS = ${dns.trim()}")
        }
        appendLine()
        appendLine("[Peer]")
        appendLine("PublicKey = ${peerPublicKey.trim()}")
        if (presharedKey.isNotBlank()) {
            appendLine("PresharedKey = ${presharedKey.trim()}")
        }
        appendLine("Endpoint = ${endpoint.trim()}")
        appendLine("AllowedIPs = ${allowedIps.trim().ifBlank { "0.0.0.0/0, ::/0" }}")
        if (keepalive.isNotBlank()) {
            appendLine("PersistentKeepalive = ${keepalive.trim()}")
        }
    }

    private fun persist(list: List<VpnProfile>) {
        val array = JSONArray()
        for (p in list) {
            array.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("configText", p.configText)
                    if (!p.countryCode.isNullOrBlank()) {
                        put("countryCode", p.countryCode)
                    }
                    put("createdAt", p.createdAt)
                }
            )
        }
        val encrypted = KeystoreHelper.encrypt(array.toString())
        storageFile.writeText(encrypted, Charsets.UTF_8)
    }

    private data class ParsedSummary(
        val endpoint: String,
        val address: String,
        val publicKey: String,
        val allowedIps: String,
        val dnsServers: String
    )

    private fun parseSummary(rawConfig: String): ParsedSummary =
        runCatching {
            parseSummary(Config.parse(BufferedReader(StringReader(rawConfig))))
        }.getOrDefault(ParsedSummary("—", "—", "—", "0.0.0.0/0", "—"))

    private fun parseSummary(config: Config): ParsedSummary {
        val iface = config.`interface`
        val peer = config.peers.firstOrNull()
        val endpoint = peer?.endpoint?.map { it.toString() }?.orElse("Unset") ?: "Unset"
        val address = iface.addresses.joinToString(", ") { it.toString() }.ifBlank { "—" }
        val publicKey = peer?.publicKey?.toBase64() ?: "—"
        val allowedIps = peer?.allowedIps?.joinToString(", ") { it.toString() } ?: "0.0.0.0/0"
        val dns = iface.dnsServers.joinToString(", ") { it.hostAddress ?: "" }
            .ifBlank { iface.dnsSearchDomains.joinToString(", ") }
            .ifBlank { "System default" }
        return ParsedSummary(endpoint, address, publicKey, allowedIps, dns)
    }
}
