package com.sawrose.locator.core.location

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.sawrose.locator.core.model.NotificationConfig

class LocationForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val channelId = intent?.getStringExtra(EXTRA_CHANNEL_ID) ?: DEFAULT_CHANNEL_ID
        val channelName = intent?.getStringExtra(EXTRA_CHANNEL_NAME) ?: DEFAULT_CHANNEL_NAME
        val title = intent?.getStringExtra(EXTRA_TITLE) ?: DEFAULT_TITLE
        val text = intent?.getStringExtra(EXTRA_TEXT) ?: DEFAULT_TEXT
        val notificationId = intent?.getIntExtra(EXTRA_NOTIFICATION_ID, DEFAULT_NOTIFICATION_ID)
            ?: DEFAULT_NOTIFICATION_ID
        val smallIconRes = intent?.getIntExtra(EXTRA_SMALL_ICON_RES, 0)?.takeIf { it != 0 }
            ?: applicationInfo.icon.takeIf { it != 0 }
            ?: android.R.drawable.ic_menu_mylocation

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                channelId,
                channelName,
                NotificationManager.IMPORTANCE_LOW,
            )
            manager?.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(smallIconRes)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .build()

        val foregroundServiceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        } else {
            0
        }
        ServiceCompat.startForeground(this, notificationId, notification, foregroundServiceType)

        return START_STICKY
    }

    companion object {
        private const val EXTRA_CHANNEL_ID = "extra_channel_id"
        private const val EXTRA_CHANNEL_NAME = "extra_channel_name"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_TEXT = "extra_text"
        private const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
        private const val EXTRA_SMALL_ICON_RES = "extra_small_icon_res"

        private const val DEFAULT_CHANNEL_ID = "locator_location_channel"
        private const val DEFAULT_CHANNEL_NAME = "Location Updates"
        private const val DEFAULT_TITLE = "Location tracking active"
        private const val DEFAULT_TEXT = "Updating your location in the background"
        private const val DEFAULT_NOTIFICATION_ID = 1001

        fun start(context: Context, config: NotificationConfig) {
            val intent = Intent(context, LocationForegroundService::class.java).apply {
                putExtra(EXTRA_CHANNEL_ID, config.channelId)
                putExtra(EXTRA_CHANNEL_NAME, config.channelName)
                putExtra(EXTRA_TITLE, config.title)
                putExtra(EXTRA_TEXT, config.text)
                putExtra(EXTRA_NOTIFICATION_ID, config.notificationId)
                config.smallIconRes?.let { putExtra(EXTRA_SMALL_ICON_RES, it) }
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, LocationForegroundService::class.java))
        }
    }
}
