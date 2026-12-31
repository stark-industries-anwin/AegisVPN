package com.aegisvpn.app.ui

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aegisvpn.app.AegisApp
import com.aegisvpn.app.model.AppInfo
import com.aegisvpn.app.model.DnsProvider
import com.aegisvpn.app.model.PublicVpnServer
import com.aegisvpn.app.model.SplitTunnelMode
import com.aegisvpn.app.model.UserSettings
import com.aegisvpn.app.model.VpnCountries
import com.aegisvpn.app.model.VpnCountry
import com.aegisvpn.app.model.VpnMode
import com.aegisvpn.app.model.VpnProfile
import com.aegisvpn.app.model.VpnRuntimeState
import com.aegisvpn.app.model.VpnStatus
import com.aegisvpn.app.update.AppUpdater
import com.aegisvpn.app.update.ReleaseInfo
import com.aegisvpn.app.update.UpdateState
import com.aegisvpn.app.vpn.LatencyProber
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as AegisApp
    private val prefs = app.preferences
    private val profilesRepo = app.profileRepository
    private val vpnGateRepo = app.vpnGateRepository
    private val appsRepo = app.installedAppsRepository
    private val controller = app.vpnController
    private val updater = app.appUpdater

    val runtimeState: StateFlow<VpnRuntimeState> = controller.state
    val updateState: StateFlow<UpdateState> = updater.state
    val settings: StateFlow<UserSettings> = prefs.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = UserSettings()
    )
    val profiles: StateFlow<List<VpnProfile>> = profilesRepo.profiles
    val publicServers: StateFlow<List<PublicVpnServer>> = vpnGateRepo.servers
    val publicServersLoading: StateFlow<Boolean> = vpnGateRepo.isLoading
    val publicServersError: StateFlow<String?> = vpnGateRepo.lastError

    private val _apps = MutableStateFlow<List<AppInfo>>(emptyList())
    val apps: StateFlow<List<AppInfo>> = _apps.asStateFlow()

    private val _appsLoading = MutableStateFlow(false)
    val appsLoading: StateFlow<Boolean> = _appsLoading.asStateFlow()

    private val _latenciesMs = MutableStateFlow<Map<String, Long>>(emptyMap())
    val latenciesMs: StateFlow<Map<String, Long>> = _latenciesMs.asStateFlow()

    private val _isPinging = MutableStateFlow(false)
    val isPinging: StateFlow<Boolean> = _isPinging.asStateFlow()

    private var pendingImportCountryCode: String? = null

    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastMessage = _toastMessage.asSharedFlow()

    init {
        viewModelScope.launch {
            val current = prefs.current()
            val sixHoursMs = 6L * 60L * 60L * 1000L
            val now = System.currentTimeMillis()
            if (current.autoCheckUpdates && now - current.lastUpdateCheckMs >= sixHoursMs) {
                prefs.setLastUpdateCheckMs(now)
                updater.checkForUpdates(silentIfUpToDate = true)
            }
        }
    }

    fun prepareVpnPermission(): Intent? = controller.prepareVpnPermission()

    fun toggleConnection() {
        controller.toggleCurrent()
    }

    fun connectAfterPermission() {
        controller.connect()
    }

    fun dismissError() {
        controller.clearError()
    }

    fun selectMode(mode: VpnMode) {
        viewModelScope.launch {
            prefs.setMode(mode)
            if (runtimeState.value.status == VpnStatus.CONNECTED &&
                runtimeState.value.activeMode != mode
            ) {
                _toastMessage.tryEmit("Reconnect to switch to ${mode.label}")
            }
        }
    }

    fun selectDns(provider: DnsProvider) {
        viewModelScope.launch {
            prefs.setDnsProvider(provider)
            if (runtimeState.value.status == VpnStatus.CONNECTED &&
                runtimeState.value.activeMode == VpnMode.ENCRYPTED_DNS
            ) {
                controller.connect()
                _toastMessage.tryEmit("Switched DNS Shield to ${provider.displayName}")
            } else {
                _toastMessage.tryEmit("Selected ${provider.displayName} DoH")
            }
        }
    }

    fun selectProfile(profile: VpnProfile) {
        viewModelScope.launch {
            prefs.setActiveProfileId(profile.id)
            prefs.setMode(VpnMode.WIREGUARD)
            if (!profile.countryCode.isNullOrBlank()) {
                prefs.setSelectedCountryCode(profile.countryCode)
            }
            _toastMessage.tryEmit("Selected \"${profile.name}\"")
        }
    }

    fun selectLiveCountry(countryCode: String, countryName: String, server: PublicVpnServer) {
        viewModelScope.launch {
            prefs.setSelectedCountryCode(countryCode)
            prefs.setSelectedPublicServerId(server.id)
            prefs.setMode(VpnMode.FREE_SERVERS)
            _toastMessage.tryEmit("Selected ${server.flag} $countryName • ${server.speedMbps.toInt()} Mbps")
            if (runtimeState.value.status == VpnStatus.CONNECTED) {
                controller.connect()
            }
        }
    }

    fun selectAutoCountry() {
        viewModelScope.launch {
            prefs.setSelectedCountryCode(VpnCountries.AUTO_CODE)
            val best = vpnGateRepo.getBestForCountry(VpnCountries.AUTO_CODE)
            prefs.setSelectedPublicServerId(best?.id)
            prefs.setMode(VpnMode.FREE_SERVERS)
            _toastMessage.tryEmit(
                best?.let { "Auto → ${it.flag} ${it.countryName}" } ?: "Fastest server selected"
            )
            if (runtimeState.value.status == VpnStatus.CONNECTED) {
                controller.connect()
            }
        }
    }

    fun refreshPublicServers() {
        viewModelScope.launch {
            vpnGateRepo.refresh(force = true)
                .onSuccess { list ->
                    val countries = list.map { it.countryCode }.distinct().size
                    _toastMessage.tryEmit("Loaded ${list.size} live servers across $countries countries")
                }
                .onFailure { err ->
                    _toastMessage.tryEmit("Refresh failed: ${err.message}")
                }
        }
    }

    fun setPendingImportCountry(countryCode: String?) {
        pendingImportCountryCode = countryCode
    }

    fun assignProfileCountry(profile: VpnProfile, countryCode: String?) {
        viewModelScope.launch {
            profilesRepo.assignCountry(profile.id, countryCode)
            val label = VpnCountries.findOrNull(countryCode)?.let { "${it.flag} ${it.name}" } ?: "Unassigned"
            _toastMessage.tryEmit("${profile.name} → $label")
        }
    }

    fun measureLatencies() {
        val currentProfiles = profilesRepo.profiles.value
        if (currentProfiles.isEmpty() || _isPinging.value) return
        viewModelScope.launch {
            _isPinging.value = true
            val results = currentProfiles.map { profile ->
                async {
                    profile.id to LatencyProber.measureEndpointMs(profile.endpoint)
                }
            }.awaitAll()
            val updated = _latenciesMs.value.toMutableMap()
            var reachable = 0
            for ((id, rtt) in results) {
                if (rtt != null) {
                    updated[id] = rtt
                    reachable++
                }
            }
            _latenciesMs.value = updated
            _isPinging.value = false
            _toastMessage.tryEmit(
                if (reachable > 0) "Updated ping for $reachable server(s)"
                else "No TCP response from endpoints (WireGuard uses UDP)"
            )
        }
    }

    fun importConfig(name: String, rawConfig: String) {
        val forcedCountry = pendingImportCountryCode
        pendingImportCountryCode = null
        viewModelScope.launch {
            profilesRepo.importProfile(name, rawConfig, countryCode = forcedCountry)
                .onSuccess { profile ->
                    prefs.setActiveProfileId(profile.id)
                    prefs.setMode(VpnMode.WIREGUARD)
                    if (!profile.countryCode.isNullOrBlank()) {
                        prefs.setSelectedCountryCode(profile.countryCode)
                    }
                    _toastMessage.tryEmit("Imported \"${profile.name}\"")
                }
                .onFailure { err ->
                    _toastMessage.tryEmit("Invalid WireGuard config: ${err.message}")
                }
        }
    }

    fun saveManualProfile(
        name: String,
        privateKey: String,
        address: String,
        dns: String,
        peerPublicKey: String,
        presharedKey: String,
        endpoint: String,
        allowedIps: String,
        keepalive: String
    ) {
        val raw = profilesRepo.buildConfigText(
            privateKey = privateKey,
            address = address,
            dns = dns,
            peerPublicKey = peerPublicKey,
            presharedKey = presharedKey,
            endpoint = endpoint,
            allowedIps = allowedIps,
            keepalive = keepalive
        )
        importConfig(name.ifBlank { endpoint.substringBefore(":") }, raw)
    }

    fun generateKeyPair(): Pair<String, String> = profilesRepo.generateKeyPair()

    fun deleteProfile(profile: VpnProfile) {
        viewModelScope.launch {
            val wasActive = settings.value.activeProfileId == profile.id
            profilesRepo.deleteProfile(profile.id)
            if (wasActive) {
                prefs.setActiveProfileId(profilesRepo.profiles.value.firstOrNull()?.id)
            }
            _toastMessage.tryEmit("Deleted \"${profile.name}\"")
        }
    }

    fun ensureAppsLoaded() {
        if (_apps.value.isNotEmpty() || _appsLoading.value) return
        viewModelScope.launch {
            _appsLoading.value = true
            _apps.value = appsRepo.getApps(includeSystem = false)
            _appsLoading.value = false
        }
    }

    fun setSplitTunnelMode(mode: SplitTunnelMode) {
        viewModelScope.launch {
            prefs.setSplitTunnelMode(mode)
        }
    }

    fun toggleSplitTunnelApp(packageName: String) {
        viewModelScope.launch {
            prefs.toggleSplitTunnelApp(packageName)
        }
    }

    fun clearSplitTunnelApps() {
        viewModelScope.launch {
            prefs.clearSplitTunnelApps()
        }
    }

    fun setAutoConnectOnBoot(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setAutoConnectOnBoot(enabled)
            _toastMessage.tryEmit(
                if (enabled) "Auto-connect on boot enabled" else "Auto-connect on boot disabled"
            )
        }
    }

    fun setOverrideWireGuardDns(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setOverrideWireGuardDns(enabled)
        }
    }

    fun setAutoCheckUpdates(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setAutoCheckUpdates(enabled)
        }
    }

    fun checkForUpdates() {
        viewModelScope.launch {
            prefs.setLastUpdateCheckMs(System.currentTimeMillis())
            val found = updater.checkForUpdates(silentIfUpToDate = false)
            if (found == null) {
                when (val s = updater.state.value) {
                    is UpdateState.UpToDate -> _toastMessage.tryEmit("You're on the latest version (v${s.currentVersion})")
                    is UpdateState.Error -> _toastMessage.tryEmit(s.message)
                    else -> Unit
                }
            }
        }
    }

    fun downloadUpdate(release: ReleaseInfo, onReady: (File) -> Unit) {
        viewModelScope.launch {
            val file = updater.downloadUpdate(release)
            if (file != null) {
                onReady(file)
            } else {
                val err = (updater.state.value as? UpdateState.Error)?.message ?: "Download failed"
                _toastMessage.tryEmit(err)
            }
        }
    }

    fun canInstallPackages(): Boolean = updater.canInstallPackages()

    fun buildInstallSettingsIntent(): Intent = updater.buildInstallSettingsIntent()

    fun buildInstallApkIntent(apkFile: File): Intent = updater.buildInstallApkIntent(apkFile)

    fun dismissUpdate() {
        updater.dismiss()
    }

    fun showMessage(msg: String) {
        _toastMessage.tryEmit(msg)
    }
}
