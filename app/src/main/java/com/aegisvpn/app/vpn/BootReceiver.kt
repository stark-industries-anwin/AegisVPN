package com.aegisvpn.app.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.aegisvpn.app.AegisApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        val pendingResult = goAsync()
        val app = context.applicationContext as AegisApp
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.profileRepository.load()
                val settings = app.preferences.current()
                if (settings.autoConnectOnBoot && app.vpnController.prepareVpnPermission() == null) {
                    app.vpnController.connect()
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
