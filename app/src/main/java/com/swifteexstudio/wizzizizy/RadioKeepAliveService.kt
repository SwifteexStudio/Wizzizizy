package com.swifteexstudio.wizzizizy

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder

class RadioKeepAliveService : Service() {
    @Volatile private var radio: LanRadio? = null

    companion object {
        @Volatile var pendingRadio: LanRadio? = null
        @Volatile var instance: RadioKeepAliveService? = null
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        radio = pendingRadio
        val channelId = "wizzizizy_radio"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Wizzizizy radio", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("Wizzizizy is active")
                .setContentText("Your local voice radio is running")
                .setOngoing(true).build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("Wizzizizy is active")
                .setContentText("Your local voice radio is running")
                .setOngoing(true).build()
        }
        startForeground(41, notification)
    }

    fun attachRadio(instance: LanRadio) { radio = instance }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        radio?.shutdown()
        radio = null
        instance = null
        super.onDestroy()
    }
}
