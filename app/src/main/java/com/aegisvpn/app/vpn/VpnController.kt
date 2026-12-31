package com.aegisvpn.app.vpn

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.service.quicksettings.TileService
import android.util.Log
import androidx.core.content.ContextCompat
import com.aegisvpn.app.data.ProfileRepository
import com.aegisvpn.app.data.VpnGateRepository
import com.aegisvpn.app.data.VpnPreferences
import com.aegisvpn.app.model.TrafficSample
import com.aegisvpn.app.model.VpnMode
import com.aegisvpn.app.model.VpnRuntimeState
import com.aegisvpn.app.model.VpnStats
import com.aegisvpn.app.model.VpnStatus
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
 * Unified coordinator for all three single-process VPN engines:
 * - Global Free VPN (VPNGate via direct OpenVpn3Service)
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

        if (OpenVpn3Service.isRunning.get()) {
            val stopIntent = Intent(context, OpenVpn3Service::class.java).apply {
                action = OpenVpn3Service.ACTION_STOP
            }
            runCatching { context.startService(stopIntent) }
        }

        if (DnsVpnService.isRunning.get()) {
            val stopIntent = Intent(context, DnsVpnService::class.java).apply {
                action = DnsVpnService.ACTION_STOP
            }
            runCatching { context.startService(stopIntent) }
        }

        scope.launch(Dispatchers.IO) {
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
        if (keepMode != VpnMode.FREE_SERVERS && OpenVpn3Service.isRunning.get()) {
            val stopIntent = Intent(context, OpenVpn3Service::class.java).apply {
                action = OpenVpn3Service.ACTION_STOP
            }
            runCatching { context.startService(stopIntent) }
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
            activeLabel = "Connecting to live relay…",
            activeEndpoint = "OpenVPN 3",
            errorMessage = null,
            stats = VpnStats(connectedSinceMs = now)
        )
        requestTileRefresh()

        scope.launch(Dispatchers.IO) {
            stopOtherEngines(VpnMode.FREE_SERVERS)
            val intent = Intent(context, OpenVpn3Service::class.java).apply {
                action = OpenVpn3Service.ACTION_START
                putExtra(OpenVpn3Service.EXTRA_COUNTRY_CODE, countryCode)
                if (!preferredServerId.isNullOrBlank()) {
                    putExtra(OpenVpn3Service.EXTRA_SERVER_ID, preferredServerId)
                }
            }
            ContextCompat.startForegroundService(context, intent)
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
                        OpenVpn3Service.refreshTransportStats()
                        StatsSnapshot(
                            rx = OpenVpn3Service.rxBytes.get(),
                            tx = OpenVpn3Service.txBytes.get(),
                            queries = 0L,
                            blocked = 0L
                        )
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

                if (tickCount % 2 == 0) {
                    val s = _state.value
                    val manager = context.getSystemService(NotificationManager::class.java)
                    when (mode) {
                        VpnMode.ENCRYPTED_DNS -> {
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
                        VpnMode.FREE_SERVERS -> {
                            manager?.notify(
                                VpnNotifications.NOTIFICATION_ID,
                                VpnNotifications.buildNotification(
                                    context = context,
                                    title = "Protected • ${s.activeLabel}",
                                    subtitle = s.activeEndpoint,
                                    connectedSinceMs = s.stats.connectedSinceMs,
                                    rxBytesPerSec = rxRate,
                                    txBytesPerSec = txRate
                                )
                            )
                        }
                        VpnMode.WIREGUARD -> Unit
                    }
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
