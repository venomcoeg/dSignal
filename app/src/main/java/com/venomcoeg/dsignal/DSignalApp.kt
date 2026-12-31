package com.venomcoeg.dsignal

import android.app.Application
import android.os.Build
import android.app.NotificationChannel
import android.app.NotificationManager
import com.venomcoeg.dsignal.monitor.TrafficMonitor
import com.venomcoeg.dsignal.service.SpeedMonitorService

class DSignalApp : Application() {

    override fun onCreate() {
        super.onCreate()
        createSpeedMeterChannel()
        TrafficMonitor.ensureStarted()
    }

    private fun createSpeedMeterChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                SpeedMonitorService.CHANNEL_ID,
                getString(R.string.speed_meter_channel),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.speed_meter_channel_desc)
                setShowBadge(false)
                enableVibration(false)
                enableLights(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}
