package com.aegisvpn.app.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import androidx.core.app.NotificationCompat
import com.aegisvpn.app.MainActivity
import com.aegisvpn.app.R
import com.aegisvpn.app.model.Formatters

object VpnNotifications {
    const val CHANNEL_ID = "aegis_vpn_status"
    const val NOTIFICATION_ID = 4102
    const val ACTION_DISCONNECT = "com.aegisvpn.app.ACTION_DISCONNECT"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notification_channel_desc)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    fun buildNotification(
        context: Context,
        title: String,
        subtitle: String,
        connectedSinceMs: Long = 0L,
        rxBytesPerSec: Long = 0L,
        txBytesPerSec: Long = 0L,
        dnsQueries: Long? = null,
        showDisconnectAction: Boolean = true
    ): Notification {
        ensureChannel(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val speedPart = "↓ ${Formatters.speed(rxBytesPerSec)}  ↑ ${Formatters.speed(txBytesPerSec)}"
        val detail = if (dnsQueries != null) {
            "$subtitle • $dnsQueries DNS"
        } else {
            "$subtitle • $speedPart"
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_vpn)
            .setColor(0xFF00E5A0.toInt())
            .setContentTitle(title)
            .setContentText(detail)
            .setContentIntent(openPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

        if (connectedSinceMs > 0L) {
            builder.setUsesChronometer(true).setWhen(connectedSinceMs).setShowWhen(true)
        } else {
            builder.setShowWhen(false)
        }

        if (showDisconnectAction) {
            val disconnectIntent = Intent(context, VpnActionReceiver::class.java).apply {
                action = ACTION_DISCONNECT
            }
            val disconnectPending = PendingIntent.getBroadcast(
                context,
                1,
                disconnectIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(
                R.drawable.ic_tile_vpn,
                context.getString(R.string.action_disconnect),
                disconnectPending
            )
        }

        return builder.build()
    }

    fun startForegroundCompat(service: android.app.Service, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            service.startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            service.startForeground(NOTIFICATION_ID, notification)
        }
    }
}
