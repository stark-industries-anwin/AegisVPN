package com.aegisvpn.app

import android.app.Application
import com.aegisvpn.app.data.InstalledAppsRepository
import com.aegisvpn.app.data.ProfileRepository
import com.aegisvpn.app.data.VpnGateRepository
import com.aegisvpn.app.data.VpnPreferences
import com.aegisvpn.app.update.AppUpdater
import com.aegisvpn.app.vpn.VpnController
import com.aegisvpn.app.vpn.VpnNotifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AegisApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var preferences: VpnPreferences
        private set
    lateinit var profileRepository: ProfileRepository
        private set
    lateinit var vpnGateRepository: VpnGateRepository
        private set
    lateinit var installedAppsRepository: InstalledAppsRepository
        private set
    lateinit var vpnController: VpnController
        private set
    lateinit var appUpdater: AppUpdater
        private set

    override fun onCreate() {
        super.onCreate()
        preferences = VpnPreferences(this)
        profileRepository = ProfileRepository(this)
        vpnGateRepository = VpnGateRepository(this)
        installedAppsRepository = InstalledAppsRepository(this)
        vpnController = VpnController(this, preferences, profileRepository, vpnGateRepository)
        appUpdater = AppUpdater(this)
        VpnNotifications.ensureChannel(this)

        appScope.launch {
            profileRepository.load()
            vpnGateRepository.loadCached()
            vpnGateRepository.refresh(force = false)
        }
    }
}
