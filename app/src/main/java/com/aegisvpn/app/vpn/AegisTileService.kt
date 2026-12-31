package com.aegisvpn.app.vpn

import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.aegisvpn.app.AegisApp
import com.aegisvpn.app.MainActivity
import com.aegisvpn.app.model.VpnStatus

class AegisTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        val app = application as AegisApp
        val controller = app.vpnController
        val status = controller.state.value.status

        if (status == VpnStatus.CONNECTED || status == VpnStatus.CONNECTING) {
            controller.disconnect()
            updateTile()
            return
        }

        // If system VPN permission hasn't been granted yet, launch the app to show consent dialog
        if (controller.prepareVpnPermission() != null) {
            val intent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_CONNECT_NOW, true)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pi = android.app.PendingIntent.getActivity(
                    this,
                    2,
                    intent,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pi)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
            return
        }

        controller.connect()
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val state = (application as AegisApp).vpnController.state.value

        when (state.status) {
            VpnStatus.CONNECTED -> {
                tile.state = Tile.STATE_ACTIVE
                tile.label = "ANWIN VPN"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = state.activeLabel
                }
            }
            VpnStatus.CONNECTING -> {
                tile.state = Tile.STATE_UNAVAILABLE
                tile.label = "ANWIN VPN"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "Connecting…"
                }
            }
            else -> {
                tile.state = Tile.STATE_INACTIVE
                tile.label = "ANWIN VPN"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "Off"
                }
            }
        }
        tile.updateTile()
    }
}
