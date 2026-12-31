package com.aegisvpn.app.vpn

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.TrafficStats
import android.net.VpnService
import android.service.quicksettings.TileService
import android.util.Log
import androidx.core.content.ContextCompat
import com.aegisvpn.app.data.ProfileRepository
import com.aegisvpn.app.data.VpnGateRepository
import com.aegisvpn.app.data.VpnPreferences
import com.aegisvpn.app.model.SplitTunnelMode
import com.aegisvpn.app.model.TrafficSample
import com.aegisvpn.app.model.VpnMode
import com.aegisvpn.app.model.VpnRuntimeState
import com.aegisvpn.app.model.VpnStats
import com.aegisvpn.app.model.VpnStatus
import com.tim.basevpn.state.ConnectionState
import com.tim.openvpn.configuration.OpenVPNConfig
import com.tim.openvpn.connection.OpenVPNConnection
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Unified coordinator for all three VPN engines:
 * - Global Free VPN (VPNGate OpenVPN 3 via io.github.tim06:openvpn)
 * - Encrypted DNS (DoH via DnsVpnService)
 * - Custom WireGuard (com.wireguard.android.backend.GoBackend)
 */
class VpnController(
    private val context: Context,
    private val preferences: VpnPreferences,
    private val profileRepository: ProfileRepository,
    private val vpnGateRepository: VpnGateRepository
) {
    companion object {
        private const val TAG = "AegisVpnController"
        private const val MAX_SAMPLES = 36
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(VpnRuntimeState())
    val state: StateFlow<VpnRuntimeState> = _state.asStateFlow()

    private val wireGuardBackend: GoBackend by lazy { GoBackend(context.applicationContext) }
    private var statsJob: Job? = null

    private val openVpnConnection: OpenVPNConnection by lazy {
        OpenVPNConnection(context.applicationContext) { connState ->
            Log.d(TAG, "OpenVPN state -> $connState")
            when (connState) {
                ConnectionState.CONNECTED -> {
                    val since = if (_state.value.stats.connectedSinceMs > 0L) {
                        _state.value.stats.connectedSinceMs
                    } else {
                        System.currentTimeMillis()
                    }
                    _state.update {
                        it.copy(
                            status = VpnStatus.CONNECTED,
                            errorMessage = null,
                            stats = it.stats.copy(connectedSinceMs = since)
                        )
                    }
                    startStatsLoop(VpnMode.FREE_SERVERS)
                    requestTileRefresh()
                }
                ConnectionState.CONNECTING -> {
                    _state.update {
                        if (it.activeMode == VpnMode.FREE_SERVERS) {
                            it.copy(status = VpnStatus.CONNECTING, errorMessage = null)
                        } else it
                    }
                    requestTileRefresh()
                }
                ConnectionState.DISCONNECTING -> {
                    _state.update {
                        if (it.activeMode == VpnMode.FREE_SERVERS) {
                            it.copy(status = VpnStatus.DISCONNECTING)
                        } else it
                    }
                }
                ConnectionState.DISCONNECTED, ConnectionState.IDLE -> {
                    if (_state.value.activeMode == VpnMode.FREE_SERVERS &&
                        _state.value.status != VpnStatus.ERROR
                    ) {
                        stopStatsLoop()
                        _state.update {
                            it.copy(status = VpnStatus.DISCONNECTED, stats = VpnStats())
                        }
                        requestTileRefresh()
                    }
                }
                ConnectionState.PERMISSION_NOT_GRANTED -> {
                    stopStatsLoop()
                    _state.update {
                        it.copy(
                            status = VpnStatus.ERROR,
                            errorMessage = "Android VPN permission is required. Please tap Connect again."
                        )
                    }
                    requestTileRefresh()
                }
                ConnectionState.READYFORCONNECT -> Unit
            }
        }
    }

    private val wgTunnel = object : Tunnel {
        override fun getName(): String = "aegis0"
        override fun onStateChange(newState: Tunnel.State) {
            Log.d(TAG, "WireGuard tunnel state -> $newState")
            when (newState) {
                Tunnel.State.UP -> {
                    val since = if (_state.value.stats.connectedSinceMs > 0L) {
                        _state.value.stats.connectedSinceMs
                    } else {
                        System.currentTimeMillis()
                    }
                    _state.update {
                        it.copy(
                            status = VpnStatus.CONNECTED,
                            errorMessage = null,
                            stats = it.stats.copy(connectedSinceMs = since)
                        )
                    }
                    requestTileRefresh()
                }
                Tunnel.State.DOWN -> {
                    if (_state.value.activeMode == VpnMode.WIREGUARD &&
                        _state.value.status != VpnStatus.ERROR
                    ) {
                        _state.update {
                            it.copy(status = VpnStatus.DISCONNECTED, stats = VpnStats())
                        }
                        stopMonitorService()
                        requestTileRefresh()
                    }
                }
                Tunnel.State.TOGGLE -> Unit
            }
        }
    }

    fun prepareVpnPermission(): Intent? = VpnService.prepare(context)

    fun toggleCurrent() {
        val current = _state.value.status
        if (current == VpnStatus.CONNECTED || current == VpnStatus.CONNECTING) {
            disconnect()
        } else {
            connect()
        }
    }

    fun connect() {
        scope.launch {
            val settings = preferences.current()
            when (settings.selectedMode) {
                VpnMode.FREE_SERVERS -> connectFreeServer(
                    countryCode = settings.selectedCountryCode,
                    preferredServerId = settings.selectedPublicServerId
                )
                VpnMode.ENCRYPTED_DNS -> connectEncryptedDns(settings.selectedDns.id)
                VpnMode.WIREGUARD -> connectWireGuard(settings.activeProfileId)
            }
        }
    }

    fun disconnect() {
        _state.update { it.copy(status = VpnStatus.DISCONNECTING, errorMessage = null) }
        stopStatsLoop()

        // Stop OpenVPN if active
        runCatching { openVpnConnection.stop() }

        // Stop Encrypted DNS if active
        if (DnsVpnService.isRunning.get()) {
            val stopIntent = Intent(context, DnsVpnService::class.java).apply {
                action = DnsVpnService.ACTION_STOP
            }
            runCatching { context.startService(stopIntent) }
        }

        scope.launch(Dispatchers.IO) {
            // Stop WireGuard if active
            runCatching {
                if (wireGuardBackend.getState(wgTunnel) == Tunnel.State.UP) {
                    wireGuardBackend.setState(wgTunnel, Tunnel.State.DOWN, null)
                }
            }
            stopMonitorService()
            _state.update {
                it.copy(
                    status = VpnStatus.DISCONNECTED,
                    errorMessage = null,
                    stats = VpnStats()
                )
            }
            requestTileRefresh()
        }
    }

    private suspend fun stopOtherEngines(keepMode: VpnMode) {
        if (keepMode != VpnMode.FREE_SERVERS) {
            runCatching { openVpnConnection.stop() }
        }
        if (keepMode != VpnMode.ENCRYPTED_DNS && DnsVpnService.isRunning.get()) {
            val stopIntent = Intent(context, DnsVpnService::class.java).apply {
                action = DnsVpnService.ACTION_STOP
            }
            runCatching { context.startService(stopIntent) }
        }
        if (keepMode != VpnMode.WIREGUARD) {
            runCatching {
                if (wireGuardBackend.getState(wgTunnel) == Tunnel.State.UP) {
                    wireGuardBackend.setState(wgTunnel, Tunnel.State.DOWN, null)
                }
            }
            stopMonitorService()
        }
    }

    private fun connectFreeServer(countryCode: String, preferredServerId: String?) {
        val now = System.currentTimeMillis()
        _state.value = VpnRuntimeState(
            status = VpnStatus.CONNECTING,
            activeMode = VpnMode.FREE_SERVERS,
            activeLabel = "Finding live server…",
            activeEndpoint = "VPNGate Directory",
            errorMessage = null,
            stats = VpnStats(connectedSinceMs = now)
        )
        requestTileRefresh()

        scope.launch(Dispatchers.IO) {
            stopOtherEngines(VpnMode.FREE_SERVERS)

            // Ensure live server list is loaded
            if (vpnGateRepository.servers.value.isEmpty()) {
                vpnGateRepository.loadCached()
            }
            if (vpnGateRepository.servers.value.isEmpty()) {
                vpnGateRepository.refresh(force = true)
            }

            val server = vpnGateRepository.getById(preferredServerId)?.takeIf {
                countryCode.equals("AUTO", ignoreCase = true) ||
                    it.countryCode.equals(countryCode, ignoreCase = true)
            } ?: vpnGateRepository.getBestForCountry(countryCode)
                ?: vpnGateRepository.servers.value.firstOrNull()

            if (server == null) {
                _state.update {
                    it.copy(
                        status = VpnStatus.ERROR,
                        activeMode = VpnMode.FREE_SERVERS,
                        errorMessage = "Could not load live public servers. Check internet and tap Refresh.",
                        stats = VpnStats()
                    )
                }
                requestTileRefresh()
                return@launch
            }

            val settings = preferences.current()
            val allowedApps: Set<String> = when (settings.splitTunnelMode) {
                SplitTunnelMode.INCLUDE -> settings.splitTunnelApps.filter { it != context.packageName }.toSet()
                else -> emptySet()
            }

            _state.update {
                it.copy(
                    status = VpnStatus.CONNECTING,
                    activeMode = VpnMode.FREE_SERVERS,
                    activeLabel = "${server.flag} ${server.countryName}",
                    activeEndpoint = "${server.ip} • OpenVPN",
                    errorMessage = null,
                    stats = VpnStats(connectedSinceMs = System.currentTimeMillis())
                )
            }

            try {
                val config = OpenVPNConfig(
                    name = "${server.countryName} (${server.hostName})",
                    configuration = server.ovpnConfig
                )
                openVpnConnection.start(
                    config,
                    allowedApps,
                    null,
                    null
                )
            } catch (e: Exception) {
                Log.e(TAG, "OpenVPN start failed", e)
                _state.update {
                    it.copy(
                        status = VpnStatus.ERROR,
                        activeMode = VpnMode.FREE_SERVERS,
                        errorMessage = e.message ?: "Failed to start OpenVPN connection",
                        stats = VpnStats()
                    )
                }
                requestTileRefresh()
            }
        }
    }

    private fun connectEncryptedDns(providerId: String) {
        scope.launch(Dispatchers.IO) {
            stopOtherEngines(VpnMode.ENCRYPTED_DNS)
            val intent = Intent(context, DnsVpnService::class.java).apply {
                action = DnsVpnService.ACTION_START
                putExtra(DnsVpnService.EXTRA_PROVIDER_ID, providerId)
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }

    private fun connectWireGuard(profileId: String?) {
        val profile = profileRepository.getById(profileId)
            ?: profileRepository.profiles.value.firstOrNull()

        if (profile == null) {
            _state.update {
                it.copy(
                    status = VpnStatus.ERROR,
                    activeMode = VpnMode.WIREGUARD,
                    errorMessage = "Import or create a WireGuard profile first."
                )
            }
            return
        }

        val now = System.currentTimeMillis()
        _state.value = VpnRuntimeState(
            status = VpnStatus.CONNECTING,
            activeMode = VpnMode.WIREGUARD,
            activeLabel = profile.name,
            activeEndpoint = profile.endpoint,
            errorMessage = null,
            stats = VpnStats(connectedSinceMs = now)
        )
        requestTileRefresh()

        scope.launch(Dispatchers.IO) {
            try {
                stopOtherEngines(VpnMode.WIREGUARD)
                val settings = preferences.current()
                val wgConfig = WireGuardConfigBuilder.build(
                    profile = profile,
                    settings = settings,
                    selfPackageName = context.packageName
                )
                wireGuardBackend.setState(wgTunnel, Tunnel.State.UP, wgConfig)
                startMonitorService()
                startStatsLoop(VpnMode.WIREGUARD)
            } catch (e: Exception) {
                Log.e(TAG, "WireGuard connect failed", e)
                stopMonitorService()
                _state.update {
                    it.copy(
                        status = VpnStatus.ERROR,
                        activeMode = VpnMode.WIREGUARD,
                        errorMessage = e.message ?: "WireGuard failed to connect",
                        stats = VpnStats()
                    )
                }
                requestTileRefresh()
            }
        }
    }

    fun clearError() {
        _state.update {
            if (it.status == VpnStatus.ERROR) {
                it.copy(status = VpnStatus.DISCONNECTED, errorMessage = null)
            } else {
                it.copy(errorMessage = null)
            }
        }
    }

    fun onExternalState(
        status: VpnStatus,
        mode: VpnMode,
        label: String,
        endpoint: String,
        connectedSinceMs: Long
    ) {
        _state.update {
            it.copy(
                status = status,
                activeMode = mode,
                activeLabel = label,
                activeEndpoint = endpoint,
                errorMessage = null,
                stats = if (status == VpnStatus.CONNECTED) {
                    it.stats.copy(connectedSinceMs = connectedSinceMs)
                } else {
                    VpnStats(connectedSinceMs = connectedSinceMs)
                }
            )
        }
        if (status == VpnStatus.CONNECTED) {
            startStatsLoop(mode)
        } else if (status == VpnStatus.DISCONNECTED) {
            stopStatsLoop()
        }
        requestTileRefresh()
    }

    fun onExternalDisconnected(mode: VpnMode) {
        if (_state.value.activeMode == mode) {
            stopStatsLoop()
            _state.update {
                it.copy(status = VpnStatus.DISCONNECTED, errorMessage = null, stats = VpnStats())
            }
            requestTileRefresh()
        }
    }

    fun onExternalError(mode: VpnMode, message: String) {
        stopStatsLoop()
        _state.update {
            it.copy(
                status = VpnStatus.ERROR,
                activeMode = mode,
                errorMessage = message,
                stats = VpnStats()
            )
        }
        requestTileRefresh()
    }

    private fun startStatsLoop(mode: VpnMode) {
        stopStatsLoop()
        statsJob = scope.launch(Dispatchers.IO) {
            val baseTotalRx = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
            val baseTotalTx = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
            var lastRx = 0L
            var lastTx = 0L
            var firstTick = true
            var tickCount = 0

            while (isActive && _state.value.status == VpnStatus.CONNECTED) {
                delay(1000L)
                tickCount++

                val (rx, tx, queries, blocked) = when (mode) {
                    VpnMode.ENCRYPTED_DNS -> {
                        StatsSnapshot(
                            rx = DnsVpnService.rxBytes.get(),
                            tx = DnsVpnService.txBytes.get(),
                            queries = DnsVpnService.dnsQueries.get(),
                            blocked = DnsVpnService.dnsBlocked.get()
                        )
                    }
                    VpnMode.WIREGUARD -> {
                        val wgStats = runCatching { wireGuardBackend.getStatistics(wgTunnel) }.getOrNull()
                        StatsSnapshot(
                            rx = wgStats?.totalRx() ?: 0L,
                            tx = wgStats?.totalTx() ?: 0L,
                            queries = 0L,
                            blocked = 0L
                        )
                    }
                    VpnMode.FREE_SERVERS -> {
                        val curRx = (TrafficStats.getTotalRxBytes().coerceAtLeast(0L) - baseTotalRx).coerceAtLeast(0L)
                        val curTx = (TrafficStats.getTotalTxBytes().coerceAtLeast(0L) - baseTotalTx).coerceAtLeast(0L)
                        StatsSnapshot(curRx, curTx, 0L, 0L)
                    }
                }

                val rxRate = if (firstTick) 0L else (rx - lastRx).coerceAtLeast(0L)
                val txRate = if (firstTick) 0L else (tx - lastTx).coerceAtLeast(0L)
                firstTick = false
                lastRx = rx
                lastTx = tx

                _state.update { current ->
                    val samples = (current.stats.samples + TrafficSample(rxRate, txRate))
                        .takeLast(MAX_SAMPLES)
                    current.copy(
                        stats = current.stats.copy(
                            rxBytes = rx,
                            txBytes = tx,
                            rxBytesPerSec = rxRate,
                            txBytesPerSec = txRate,
                            dnsQueries = queries,
                            dnsBlocked = blocked,
                            samples = samples
                        )
                    )
                }

                if (mode == VpnMode.ENCRYPTED_DNS && tickCount % 2 == 0) {
                    val s = _state.value
                    val manager = context.getSystemService(NotificationManager::class.java)
                    manager?.notify(
                        VpnNotifications.NOTIFICATION_ID,
                        VpnNotifications.buildNotification(
                            context = context,
                            title = "Protected • ${s.activeLabel}",
                            subtitle = "Encrypted DNS active",
                            connectedSinceMs = s.stats.connectedSinceMs,
                            rxBytesPerSec = rxRate,
                            txBytesPerSec = txRate,
                            dnsQueries = queries
                        )
                    )
                }
            }
        }
    }

    private fun stopStatsLoop() {
        statsJob?.cancel()
        statsJob = null
    }

    private fun startMonitorService() {
        val intent = Intent(context, VpnMonitorService::class.java).apply {
            action = VpnMonitorService.ACTION_START
        }
        runCatching { ContextCompat.startForegroundService(context, intent) }
    }

    private fun stopMonitorService() {
        val intent = Intent(context, VpnMonitorService::class.java).apply {
            action = VpnMonitorService.ACTION_STOP
        }
        runCatching { context.startService(intent) }
    }

    private fun requestTileRefresh() {
        runCatching {
            TileService.requestListeningState(
                context,
                ComponentName(context, AegisTileService::class.java)
            )
        }
    }

    private data class StatsSnapshot(
        val rx: Long,
        val tx: Long,
        val queries: Long,
        val blocked: Long
    )
}
