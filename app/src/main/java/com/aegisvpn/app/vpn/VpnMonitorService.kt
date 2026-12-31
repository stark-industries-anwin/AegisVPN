package com.aegisvpn.app.vpn

import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.aegisvpn.app.AegisApp
import com.aegisvpn.app.model.VpnMode
import com.aegisvpn.app.model.VpnStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground notification monitor for active WireGuard sessions so the user sees
 * live transfer speed, uptime, and a persistent Disconnect button even when the app is closed.
 */
class VpnMonitorService : Service() {

    companion object {
        const val ACTION_START = "com.aegisvpn.app.MONITOR_START"
        const val ACTION_STOP = "com.aegisvpn.app.MONITOR_STOP"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var updateJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                updateJob?.cancel()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val state = (application as AegisApp).vpnController.state.value
                VpnNotifications.startForegroundCompat(
                    this,
                    VpnNotifications.buildNotification(
                        context = this,
                        title = "Protected • ${state.activeLabel}",
                        subtitle = state.activeEndpoint,
                        connectedSinceMs = state.stats.connectedSinceMs,
                        rxBytesPerSec = state.stats.rxBytesPerSec,
                        txBytesPerSec = state.stats.txBytesPerSec
                    )
                )
                startUpdating()
                return START_STICKY
            }
        }
    }

    private fun startUpdating() {
        updateJob?.cancel()
        val manager = getSystemService(NotificationManager::class.java)
        val controller = (application as AegisApp).vpnController

        updateJob = scope.launch {
            while (isActive) {
                delay(1500L)
                val state = controller.state.value
                if (state.status != VpnStatus.CONNECTED || state.activeMode != VpnMode.WIREGUARD) {
                    if (state.status == VpnStatus.DISCONNECTED || state.status == VpnStatus.ERROR) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        break
                    }
                    continue
                }
                manager?.notify(
                    VpnNotifications.NOTIFICATION_ID,
                    VpnNotifications.buildNotification(
                        context = this@VpnMonitorService,
                        title = "Protected • ${state.activeLabel}",
                        subtitle = state.activeEndpoint,
                        connectedSinceMs = state.stats.connectedSinceMs,
                        rxBytesPerSec = state.stats.rxBytesPerSec,
                        txBytesPerSec = state.stats.txBytesPerSec
                    )
                )
            }
        }
    }

    override fun onDestroy() {
        updateJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }
}
