package com.aegisvpn.app.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.aegisvpn.app.AegisApp

class VpnActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == VpnNotifications.ACTION_DISCONNECT) {
            (context.applicationContext as AegisApp).vpnController.disconnect()
        }
    }
}
