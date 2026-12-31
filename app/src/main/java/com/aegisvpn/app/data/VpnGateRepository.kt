package com.aegisvpn.app.data

import android.content.Context
import android.util.Base64
import com.aegisvpn.app.model.PublicVpnServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Fetches live, free public OpenVPN relay servers from the University of Tsukuba
 * VPNGate academic directory (https://www.vpngate.net/api/iphone/).
 *
 * No signup, no API key, and no manual .conf file importing required.
 */
class VpnGateRepository(private val context: Context) {

    companion object {
        private const val API_URL = "https://www.vpngate.net/api/iphone/"
        private const val CACHE_FILE = "vpngate_servers_cache.json"

        fun countryCodeToFlag(iso2: String): String {
            val code = iso2.trim().uppercase()
            if (code.length != 2 || !code.all { it in 'A'..'Z' }) return "🌍"
            val first = Character.toChars(0x1F1E6 + (code[0] - 'A'))
            val second = Character.toChars(0x1F1E6 + (code[1] - 'A'))
            return String(first) + String(second)
        }

        /**
         * Cleans a decoded VPNGate .ovpn config for OpenVPN 3 compatibility.
         */
        fun normalizeOvpn(rawOvpn: String): String {
            val cleanedLines = rawOvpn
                .replace("\r\n", "\n")
                .replace("\r", "\n")
                .lines()
                .map { it.trimEnd() }
                .filterNot { line ->
                    val t = line.trim().lowercase()
                    t.startsWith("resolv-retry ") ||
                        t.startsWith("setenv opt block-outside-dns") ||
                        t.startsWith("data-ciphers-fallback ")
                }
            return buildString {
                for (line in cleanedLines) {
                    appendLine(line)
                }
                appendLine("data-ciphers-fallback AES-128-CBC")
                appendLine("resolv-retry 10")
            }
        }

        /**
         * Pure JVM CSV parser for VPNGate's `/api/iphone/` format.
         * Accepts a pluggable [base64Decoder] so unit tests work cleanly on standard JDK.
         */
        fun parseCsv(
            csvText: String,
            base64Decoder: (String) -> String = { b64 ->
                String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
            }
        ): List<PublicVpnServer> {
            val results = mutableListOf<PublicVpnServer>()
            val lines = csvText.lineSequence()
            for (rawLine in lines) {
                val line = rawLine.trim()
                if (line.isEmpty() || line.startsWith("*") || line.startsWith("#")) continue
                val parts = line.split(',')
                if (parts.size < 15) continue

                val hostName = parts[0].trim()
                val ip = parts[1].trim()
                val score = parts[2].trim().toLongOrNull() ?: 0L
                val pingMs = parts[3].trim().toIntOrNull()?.takeIf { it > 0 && it < 5000 }
                val speedBps = parts[4].trim().toLongOrNull() ?: 0L
                val countryName = parts[5].trim().ifBlank { "Unknown" }
                val countryCode = parts[6].trim().uppercase()
                val sessions = parts[7].trim().toIntOrNull() ?: 0
                val uptimeMs = parts[8].trim().toLongOrNull() ?: 0L
                val operator = parts[12].trim()
                val ovpnB64 = parts[14].trim()

                if (ip.isBlank() || countryCode.length != 2 || ovpnB64.isBlank()) continue

                val ovpnText = runCatching {
                    normalizeOvpn(base64Decoder(ovpnB64))
                }.getOrNull() ?: continue

                if (!ovpnText.contains("remote ", ignoreCase = true) ||
                    !ovpnText.contains("<ca>", ignoreCase = true)
                ) {
                    continue
                }

                results.add(
                    PublicVpnServer(
                        id = "$countryCode-$ip-$hostName",
                        hostName = hostName.ifBlank { ip },
                        ip = ip,
                        countryCode = countryCode,
                        countryName = countryName,
                        flag = countryCodeToFlag(countryCode),
                        score = score,
                        pingMs = pingMs,
                        speedMbps = (speedBps / 1_000_000.0).toFloat(),
                        sessions = sessions,
                        uptimeMs = uptimeMs,
                        operator = operator.ifBlank { "VPNGate Volunteer" },
                        ovpnConfig = ovpnText
                    )
                )
            }
            return results.sortedByDescending { it.score }
        }
    }

    private val cacheFile = File(context.filesDir, CACHE_FILE)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _servers = MutableStateFlow<List<PublicVpnServer>>(emptyList())
    val servers: StateFlow<List<PublicVpnServer>> = _servers.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _lastUpdatedMs = MutableStateFlow(0L)
    val lastUpdatedMs: StateFlow<Long> = _lastUpdatedMs.asStateFlow()

    suspend fun loadCached() = withContext(Dispatchers.IO) {
        if (!cacheFile.exists()) return@withContext
        runCatching {
            val root = JSONObject(cacheFile.readText(Charsets.UTF_8))
            _lastUpdatedMs.value = root.optLong("updatedAt", 0L)
            val arr = root.getJSONArray("servers")
            val loaded = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        PublicVpnServer(
                            id = o.getString("id"),
                            hostName = o.getString("hostName"),
                            ip = o.getString("ip"),
                            countryCode = o.getString("countryCode"),
                            countryName = o.getString("countryName"),
                            flag = o.getString("flag"),
                            score = o.optLong("score", 0L),
                            pingMs = if (o.has("pingMs") && !o.isNull("pingMs")) o.getInt("pingMs") else null,
                            speedMbps = o.optDouble("speedMbps", 0.0).toFloat(),
                            sessions = o.optInt("sessions", 0),
                            uptimeMs = o.optLong("uptimeMs", 0L),
                            operator = o.optString("operator", "VPNGate Volunteer"),
                            ovpnConfig = o.getString("ovpnConfig")
                        )
                    )
                }
            }
            if (loaded.isNotEmpty()) {
                _servers.value = loaded
            }
        }
    }

    suspend fun refresh(force: Boolean = false): Result<List<PublicVpnServer>> =
        withContext(Dispatchers.IO) {
            val tenMinutesMs = 10L * 60L * 1000L
            if (!force && _servers.value.isNotEmpty() &&
                System.currentTimeMillis() - _lastUpdatedMs.value < tenMinutesMs
            ) {
                return@withContext Result.success(_servers.value)
            }

            _isLoading.value = true
            _lastError.value = null
            try {
                val request = Request.Builder()
                    .url(API_URL)
                    .header("User-Agent", "ANWIN-VPN/1.5.0")
                    .build()

                val parsed = httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("Server directory returned HTTP ${response.code}")
                    }
                    val csv = response.body?.string().orEmpty()
                    parseCsv(csv)
                }

                if (parsed.isEmpty()) {
                    error("No online public servers returned")
                }

                val now = System.currentTimeMillis()
                _servers.value = parsed
                _lastUpdatedMs.value = now
                saveCache(parsed, now)
                Result.success(parsed)
            } catch (e: Exception) {
                _lastError.value = e.message ?: "Unable to fetch live servers"
                Result.failure(e)
            } finally {
                _isLoading.value = false
            }
        }

    fun getBestForCountry(countryCode: String): PublicVpnServer? {
        val list = _servers.value
        if (list.isEmpty()) return null
        if (countryCode.equals("AUTO", ignoreCase = true)) {
            return list.firstOrNull()
        }
        return list
            .filter { it.countryCode.equals(countryCode, ignoreCase = true) }
            .maxByOrNull { it.score }
    }

    fun getById(id: String?): PublicVpnServer? =
        if (id.isNullOrBlank()) null else _servers.value.firstOrNull { it.id == id }

    private fun saveCache(list: List<PublicVpnServer>, updatedAt: Long) {
        runCatching {
            val arr = JSONArray()
            for (s in list.take(120)) {
                arr.put(
                    JSONObject().apply {
                        put("id", s.id)
                        put("hostName", s.hostName)
                        put("ip", s.ip)
                        put("countryCode", s.countryCode)
                        put("countryName", s.countryName)
                        put("flag", s.flag)
                        put("score", s.score)
                        if (s.pingMs != null) put("pingMs", s.pingMs) else put("pingMs", JSONObject.NULL)
                        put("speedMbps", s.speedMbps.toDouble())
                        put("sessions", s.sessions)
                        put("uptimeMs", s.uptimeMs)
                        put("operator", s.operator)
                        put("ovpnConfig", s.ovpnConfig)
                    }
                )
            }
            val root = JSONObject().apply {
                put("updatedAt", updatedAt)
                put("servers", arr)
            }
            cacheFile.writeText(root.toString(), Charsets.UTF_8)
        }
    }
}
