package com.aegisvpn.app.vpn

import android.app.NotificationManager
import android.content.Intent
import android.net.VpnService
import android.util.Log
import com.aegisvpn.app.AegisApp
import com.aegisvpn.app.model.PublicVpnServer
import com.aegisvpn.app.model.SplitTunnelMode
import com.aegisvpn.app.model.VpnMode
import com.aegisvpn.app.model.VpnStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import net.openvpn.ovpn3.ClientAPI_Config
import net.openvpn.ovpn3.ClientAPI_Event
import net.openvpn.ovpn3.ClientAPI_ExternalPKICertRequest
import net.openvpn.ovpn3.ClientAPI_ExternalPKISignRequest
import net.openvpn.ovpn3.ClientAPI_LogInfo
import net.openvpn.ovpn3.ClientAPI_OpenVPNClient
import net.openvpn.ovpn3.ClientAPI_ProvideCreds
import net.openvpn.ovpn3.ClientAPI_StringVec
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Direct single-process Android VpnService powered by OpenVPN 3 (libovpn3.so).
 *
 * Key fixes over the library's default multi-process wrapper:
 * - Actually starts via startForegroundService (no un-bound service null drop).
 * - Enables legacy algorithms (AES-128-CBC / SHA1) & legacy TLS profile required by VPNGate relays.
 * - Reports real state, errors, and transport_stats() directly to VpnController.
 * - Automatically falls back to the next live relay in the selected country on failure.
 */
class OpenVpn3Service : VpnService() {

    companion object {
        private const val TAG = "AnwinOpenVpn3"
        const val ACTION_START = "com.aegisvpn.app.OPENVPN_START"
        const val ACTION_STOP = "com.aegisvpn.app.OPENVPN_STOP"
        const val EXTRA_COUNTRY_CODE = "extra_country_code"
        const val EXTRA_SERVER_ID = "extra_server_id"

        private const val MAX_FALLBACK_ATTEMPTS = 10
        private const val TCP_PROBE_TIMEOUT_MS = 2200

        val isRunning = AtomicBoolean(false)
        val isConnected = AtomicBoolean(false)
        val rxBytes = AtomicLong(0L)
        val txBytes = AtomicLong(0L)
        private val nativeLoaded = AtomicBoolean(false)

        @Volatile
        private var activeClient: ClientAPI_OpenVPNClient? = null

        fun ensureNativeLibraryLoaded(): Throwable? {
            if (nativeLoaded.get()) return null
            return synchronized(this) {
                if (nativeLoaded.get()) {
                    null
                } else {
                    try {
                        System.loadLibrary("ovpn3")
                        nativeLoaded.set(true)
                        null
                    } catch (t: Throwable) {
                        Log.e(TAG, "Failed to load native libovpn3.so", t)
                        t
                    }
                }
            }
        }

        fun refreshTransportStats() {
            val client = activeClient ?: return
            if (!isConnected.get()) return
            runCatching {
                val stats = client.transport_stats()
                rxBytes.set(stats.bytesIn.coerceAtLeast(0L))
                txBytes.set(stats.bytesOut.coerceAtLeast(0L))
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stopRequested = AtomicBoolean(false)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopAll(notifyController = true)
                return START_NOT_STICKY
            }
            ACTION_START, null -> {
                val countryCode = intent?.getStringExtra(EXTRA_COUNTRY_CODE) ?: "AUTO"
                val serverId = intent?.getStringExtra(EXTRA_SERVER_ID)
                startWithFallback(countryCode, serverId)
                return START_STICKY
            }
            else -> return START_NOT_STICKY
        }
    }

    override fun onRevoke() {
        stopAll(notifyController = true)
        super.onRevoke()
    }

    override fun onDestroy() {
        stopAll(notifyController = false)
        scope.cancel()
        super.onDestroy()
    }

    private fun startWithFallback(countryCode: String, preferredServerId: String?) {
        stopActiveClientOnly()
        stopRequested.set(false)
        isRunning.set(true)
        isConnected.set(false)
        rxBytes.set(0L)
        txBytes.set(0L)

        val app = application as AegisApp
        val startNotification = VpnNotifications.buildNotification(
            context = this,
            title = "ANWIN VPN • Connecting…",
            subtitle = "Selecting best live relay",
            connectedSinceMs = 0L
        )
        VpnNotifications.startForegroundCompat(this, startNotification)

        scope.launch {
            try {
                val loadError = ensureNativeLibraryLoaded()
                if (loadError != null) {
                    failAndStop("OpenVPN engine failed to load: ${loadError.message ?: loadError.javaClass.simpleName}")
                    return@launch
                }

                if (app.vpnGateRepository.servers.value.isEmpty()) {
                    app.vpnGateRepository.loadCached()
                }
                if (app.vpnGateRepository.servers.value.isEmpty()) {
                    app.vpnGateRepository.refresh(force = true)
                }

                val candidates = selectCandidates(
                    servers = app.vpnGateRepository.servers.value,
                    countryCode = countryCode,
                    preferredServerId = preferredServerId
                )

                if (candidates.isEmpty()) {
                    failAndStop("No live public servers available. Check internet and tap Refresh.")
                    return@launch
                }

                val settings = app.preferences.current()
                var lastFailureReason = "Could not establish OpenVPN tunnel"

                for ((index, server) in candidates.withIndex()) {
                    if (stopRequested.get()) return@launch

                    val attemptLabel = if (candidates.size > 1) {
                        "Attempt ${index + 1}/${candidates.size} • ${server.ip}"
                    } else {
                        "${server.ip} • OpenVPN 3"
                    }
                    updateNotification(
                        title = "Connecting • ${server.flag} ${server.countryName}",
                        subtitle = attemptLabel,
                        connectedSinceMs = 0L
                    )
                    app.vpnController.onExternalState(
                        status = VpnStatus.CONNECTING,
                        mode = VpnMode.FREE_SERVERS,
                        label = "${server.flag} ${server.countryName}",
                        endpoint = attemptLabel,
                        connectedSinceMs = System.currentTimeMillis()
                    )

                    // Skip unreachable TCP relays in ~2s instead of waiting for full OpenVPN timeout
                    val tcpTarget = extractTcpRemote(server.ovpnConfig)
                    if (tcpTarget != null && !isTcpReachable(tcpTarget.first, tcpTarget.second)) {
                        lastFailureReason = "Relay ${server.ip}:${tcpTarget.second} unreachable on your network"
                        Log.w(TAG, "Fast-skipping unreachable TCP relay ${server.ip}:${tcpTarget.second}")
                        continue
                    }

                    val result = runSingleServer(server, settings.splitTunnelMode, settings.splitTunnelApps)
                    if (stopRequested.get() || result.connected) {
                        return@launch
                    }
                    lastFailureReason = result.errorMessage ?: "Server ${server.ip} unreachable"
                    Log.w(TAG, "Relay ${server.ip} failed: $lastFailureReason — trying next")
                }

                if (!stopRequested.get()) {
                    failAndStop(lastFailureReason)
                }
            } catch (t: Throwable) {
                Log.e(TAG, "OpenVPN launcher error", t)
                if (!stopRequested.get()) {
                    failAndStop(t.message ?: t.javaClass.simpleName)
                }
            }
        }
    }

    private fun selectCandidates(
        servers: List<PublicVpnServer>,
        countryCode: String,
        preferredServerId: String?
    ): List<PublicVpnServer> {
        if (servers.isEmpty()) return emptyList()
        val matching = if (countryCode.equals("AUTO", ignoreCase = true)) {
            servers
        } else {
            servers.filter { it.countryCode.equals(countryCode, ignoreCase = true) }
                .ifEmpty { servers }
        }
        val preferred = preferredServerId?.let { id -> matching.firstOrNull { it.id == id } }
        val sorted = matching.sortedByDescending { it.score }
        val ordered = if (preferred != null) {
            listOf(preferred) + sorted.filterNot { it.id == preferred.id }
        } else {
            sorted
        }
        return ordered.take(MAX_FALLBACK_ATTEMPTS)
    }

    private data class AttemptResult(val connected: Boolean, val errorMessage: String?)

    private fun runSingleServer(
        server: PublicVpnServer,
        splitMode: SplitTunnelMode,
        splitApps: Set<String>
    ): AttemptResult {
        val app = application as AegisApp
        var becameConnected = false
        var lastError: String? = null
        val connectedAt = AtomicLong(0L)
        val recentLogs = ArrayDeque<String>()

        fun recordLog(text: String) {
            synchronized(recentLogs) {
                if (recentLogs.size >= 10) recentLogs.removeFirst()
                recentLogs.addLast(text)
            }
        }

        fun formatError(eventName: String, info: String): String {
            val base = if (info.isNotBlank()) "$eventName: $info" else eventName
            val hint = synchronized(recentLogs) {
                recentLogs.lastOrNull { line ->
                    line.contains("AUTH_FAILED", true) ||
                        line.contains("ERROR", true) ||
                        line.contains("FAIL", true) ||
                        line.contains("TLS", true) ||
                        line.contains("cipher", true) ||
                        line.contains("refused", true) ||
                        line.contains("full", true)
                } ?: recentLogs.lastOrNull()
            }
            return if (!hint.isNullOrBlank() && !base.contains(hint)) {
                "$base\n${hint.take(140)}"
            } else {
                base
            }
        }

        val client = object : ClientAPI_OpenVPNClient() {
            private var tunBuilder: Builder = Builder()

            override fun socket_protect(socket: Int, remote: String?, ipv6: Boolean): Boolean {
                return protect(socket)
            }

            override fun tun_builder_new(): Boolean {
                tunBuilder = Builder()
                    .setSession("ANWIN VPN (${server.countryName})")
                    .setMtu(1500)
                return true
            }

            override fun tun_builder_set_layer(layer: Int): Boolean = true

            override fun tun_builder_set_remote_address(address: String?, ipv6: Boolean): Boolean = true

            override fun tun_builder_set_mtu(mtu: Int): Boolean {
                if (mtu in 576..9000) {
                    runCatching { tunBuilder.setMtu(mtu) }
                }
                return true
            }

            override fun tun_builder_set_session_name(name: String?): Boolean {
                if (!name.isNullOrBlank()) {
                    runCatching { tunBuilder.setSession("ANWIN VPN • ${server.countryName}") }
                }
                return true
            }

            override fun tun_builder_add_address(
                address: String?,
                prefixLength: Int,
                gateway: String?,
                ipv6: Boolean,
                net30: Boolean
            ): Boolean {
                if (address.isNullOrBlank()) return false
                return runCatching {
                    tunBuilder.addAddress(address, prefixLength)
                    true
                }.getOrDefault(false)
            }

            override fun tun_builder_reroute_gw(ipv4: Boolean, ipv6: Boolean, flags: Long): Boolean {
                return runCatching {
                    if (ipv4) tunBuilder.addRoute("0.0.0.0", 0)
                    if (ipv6) tunBuilder.addRoute("::", 0)
                    true
                }.getOrDefault(true)
            }

            override fun tun_builder_add_route(
                address: String?,
                prefixLength: Int,
                metric: Int,
                ipv6: Boolean
            ): Boolean {
                if (address.isNullOrBlank()) return true
                runCatching { tunBuilder.addRoute(address, prefixLength) }
                return true
            }

            override fun tun_builder_exclude_route(
                address: String?,
                prefixLength: Int,
                metric: Int,
                ipv6: Boolean
            ): Boolean = true

            override fun tun_builder_add_dns_server(address: String?, ipv6: Boolean): Boolean {
                if (!address.isNullOrBlank()) {
                    runCatching { tunBuilder.addDnsServer(address) }
                }
                return true
            }

            override fun tun_builder_add_search_domain(domain: String?): Boolean {
                if (!domain.isNullOrBlank()) {
                    runCatching { tunBuilder.addSearchDomain(domain) }
                }
                return true
            }

            override fun tun_builder_establish(): Int {
                // Apply split tunneling rules cleanly
                when (splitMode) {
                    SplitTunnelMode.OFF -> {
                        runCatching { tunBuilder.addDisallowedApplication(packageName) }
                    }
                    SplitTunnelMode.EXCLUDE -> {
                        val excluded = splitApps + packageName
                        for (pkg in excluded) {
                            runCatching { tunBuilder.addDisallowedApplication(pkg) }
                        }
                    }
                    SplitTunnelMode.INCLUDE -> {
                        val included = splitApps.filter { it != packageName }
                        if (included.isEmpty()) {
                            runCatching { tunBuilder.addDisallowedApplication(packageName) }
                        } else {
                            for (pkg in included) {
                                runCatching { tunBuilder.addAllowedApplication(pkg) }
                            }
                        }
                    }
                }

                // Ensure at least one DNS resolver is configured on the tunnel
                runCatching { tunBuilder.addDnsServer("1.1.1.1") }

                val pfd = runCatching { tunBuilder.establish() }.getOrNull() ?: return -1
                return pfd.detachFd()
            }

            override fun tun_builder_persist(): Boolean = true

            override fun tun_builder_get_local_networks(ipv6: Boolean): ClientAPI_StringVec =
                ClientAPI_StringVec()

            override fun tun_builder_establish_lite() {}

            override fun tun_builder_set_route_metric_default(metric: Int): Boolean = true

            override fun tun_builder_add_proxy_bypass(bypassHost: String?): Boolean = true

            override fun tun_builder_set_proxy_auto_config_url(url: String?): Boolean = true

            override fun tun_builder_set_proxy_http(host: String?, port: Int): Boolean = true

            override fun tun_builder_set_proxy_https(host: String?, port: Int): Boolean = true

            override fun tun_builder_add_wins_server(address: String?): Boolean = true

            override fun tun_builder_set_allow_family(af: Int, allow: Boolean): Boolean = true

            override fun tun_builder_set_adapter_domain_suffix(name: String?): Boolean = true

            override fun tun_builder_teardown(disconnect: Boolean) {
                if (disconnect) {
                    isConnected.set(false)
                }
            }

            override fun log(loginfo: ClientAPI_LogInfo?) {
                val text = loginfo?.text?.trim().orEmpty()
                if (text.isNotEmpty()) {
                    Log.d(TAG, "ovpn3: $text")
                    recordLog(text)
                }
            }

            override fun pause_on_connection_timeout(): Boolean = false

            override fun external_pki_cert_request(req: ClientAPI_ExternalPKICertRequest?) {
                Log.d(TAG, "external_pki_cert_request ignored")
            }

            override fun external_pki_sign_request(req: ClientAPI_ExternalPKISignRequest?) {
                Log.d(TAG, "external_pki_sign_request ignored")
            }

            override fun event(ev: ClientAPI_Event?) {
                if (ev == null) return
                val name = ev.name.orEmpty()
                val info = ev.info.orEmpty()
                Log.d(TAG, "event [$name] error=${ev.error} fatal=${ev.fatal} info=$info")

                if (ev.error || ev.fatal) {
                    lastError = formatError(name, info)
                }

                when (name) {
                    "CONNECTED" -> {
                        becameConnected = true
                        isConnected.set(true)
                        val since = System.currentTimeMillis()
                        connectedAt.set(since)
                        updateNotification(
                            title = "Protected • ${server.flag} ${server.countryName}",
                            subtitle = "${server.ip} • OpenVPN 3",
                            connectedSinceMs = since
                        )
                        app.vpnController.onExternalState(
                            status = VpnStatus.CONNECTED,
                            mode = VpnMode.FREE_SERVERS,
                            label = "${server.flag} ${server.countryName}",
                            endpoint = "${server.ip} • OpenVPN 3",
                            connectedSinceMs = since
                        )
                    }
                    "DISCONNECTED" -> {
                        isConnected.set(false)
                        if (becameConnected && !stopRequested.get()) {
                            app.vpnController.onExternalDisconnected(VpnMode.FREE_SERVERS)
                        }
                    }
                    "AUTH_FAILED", "CONNECTION_TIMEOUT", "TRANSPORT_ERROR", "CLIENT_HALT", "CERT_VERIFY_FAIL", "TLS_VERSION_MIN" -> {
                        lastError = formatError(name, info)
                        if (!becameConnected) {
                            runCatching { stop() }
                        }
                    }
                }
            }
        }

        activeClient = client

        return try {
            val apiConfig = ClientAPI_Config().apply {
                content = server.ovpnConfig
                tunPersist = true
                compressionMode = "asym"
                enableLegacyAlgorithms = true
                enableNonPreferredDCAlgorithms = true
                dco = false
                tlsCertProfileOverride = "legacy"
                tlsVersionMinOverride = "tls_1_0"
                tlsCipherList = "DEFAULT:@SECLEVEL=0"
                allowUnusedAddrFamilies = "yes"
                googleDnsFallback = true
                connTimeout = 8
                retryOnAuthFailed = false
                allowLocalLanAccess = false
                info = true
            }

            val eval = client.eval_config(apiConfig)
            if (eval.error) {
                return AttemptResult(false, "Config error: ${eval.message}")
            }

            // Always supply VPNGate anonymous credentials — some SoftEther relays reject missing creds
            val creds = ClientAPI_ProvideCreds().apply {
                username = "vpn"
                password = "vpn"
                cachePassword = true
            }
            val credStatus = client.provide_creds(creds)
            if (credStatus.error) {
                Log.w(TAG, "provide_creds warning: ${credStatus.message}")
            }

            val status = client.connect()
            if (status.error) {
                val msg = status.message?.takeIf { it.isNotBlank() } ?: status.status ?: "Connect failed"
                return AttemptResult(becameConnected, msg)
            }
            AttemptResult(becameConnected, lastError)
        } catch (t: Throwable) {
            AttemptResult(becameConnected, t.message ?: t.javaClass.simpleName)
        } finally {
            isConnected.set(false)
            if (activeClient === client) {
                activeClient = null
            }
            runCatching { client.delete() }
        }
    }

    private fun extractTcpRemote(ovpnConfig: String): Pair<String, Int>? {
        val isTcp = ovpnConfig.lineSequence().any {
            it.trim().lowercase().startsWith("proto tcp")
        }
        if (!isTcp) return null
        val remoteLine = ovpnConfig.lineSequence().firstOrNull {
            it.trim().lowercase().startsWith("remote ")
        } ?: return null
        val parts = remoteLine.trim().split(Regex("\\s+"))
        if (parts.size < 3) return null
        val host = parts[1].trim()
        val port = parts[2].trim().toIntOrNull() ?: return null
        return if (host.isNotBlank() && port in 1..65535) host to port else null
    }

    private fun isTcpReachable(host: String, port: Int): Boolean {
        val socket = java.net.Socket()
        return try {
            protect(socket)
            socket.connect(java.net.InetSocketAddress(host, port), TCP_PROBE_TIMEOUT_MS)
            true
        } catch (_: Exception) {
            false
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun updateNotification(title: String, subtitle: String, connectedSinceMs: Long) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(
            VpnNotifications.NOTIFICATION_ID,
            VpnNotifications.buildNotification(
                context = this,
                title = title,
                subtitle = subtitle,
                connectedSinceMs = connectedSinceMs
            )
        )
    }

    private fun failAndStop(message: String) {
        isRunning.set(false)
        isConnected.set(false)
        (application as AegisApp).vpnController.onExternalError(VpnMode.FREE_SERVERS, message)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun stopActiveClientOnly() {
        val client = activeClient
        activeClient = null
        isConnected.set(false)
        if (client != null) {
            scope.launch(Dispatchers.IO) {
                runCatching { client.stop() }
            }
        }
    }

    private fun stopAll(notifyController: Boolean) {
        stopRequested.set(true)
        isRunning.set(false)
        stopActiveClientOnly()
        if (notifyController) {
            (application as AegisApp).vpnController.onExternalDisconnected(VpnMode.FREE_SERVERS)
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
}
