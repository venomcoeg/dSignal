package com.venomcoeg.dsignal.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.venomcoeg.dsignal.MainActivity
import com.venomcoeg.dsignal.R
import com.venomcoeg.dsignal.core.formatBytes
import com.venomcoeg.dsignal.core.formatDuration
import com.venomcoeg.dsignal.core.formatMbps
import com.venomcoeg.dsignal.core.formatSpeed
import com.venomcoeg.dsignal.core.formatSpeedCompact
import com.venomcoeg.dsignal.monitor.TrafficMonitor
import com.venomcoeg.dsignal.model.TrafficState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Shared "is the status bar speed meter alive" flag for the UI toggle. */
object SpeedMeterState {
    val running = MutableStateFlow(false)
}

/**
 * Foreground service that keeps the live throughput on screen:
 *  - a monochrome speed icon next to the clock in the status bar
 *  - a persistent notification carrying DL/UL and the session totals
 */
class SpeedMonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var collectorJob: Job? = null
    private var foreground = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        TrafficMonitor.ensureStarted()

        if (!foreground) {
            val notification = buildNotification(TrafficMonitor.state.value)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            foreground = true
        } else {
            publish(TrafficMonitor.state.value)
        }

        if (collectorJob == null) {
            collectorJob = scope.launch {
                TrafficMonitor.state.collect { state ->
                    if (foreground) publish(state)
                }
            }
        }

        SpeedMeterState.running.value = true
        return START_STICKY
    }

    /** Posts (or re-posts) the meter notification once the notification permission allows it. */
    private fun publish(state: TrafficState) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, buildNotification(state))
    }

    override fun onDestroy() {
        collectorJob?.cancel()
        scope.cancel()
        foreground = false
        SpeedMeterState.running.value = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(state: TrafficState): Notification {
        val iconText = formatSpeedCompact(state.downloadBps)
        val firstLine = "DL: ${formatSpeed(state.downloadBps)} | UL: ${formatSpeed(state.uploadBps)}"
        val bigText = buildString {
            appendLine(firstLine)
            appendLine("DL: ${formatMbps(state.downloadBps)}  |  UL: ${formatMbps(state.uploadBps)}")
            append("Sesi: D ${formatBytes(state.totalDownload)} • U ${formatBytes(state.totalUpload)} • T ${formatBytes(state.totalBytes)}")
            append(" • ${formatDuration(state.sessionElapsed)}")
        }

        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        builder
            .setSmallIcon(SpeedMeterIcon.build(this, iconText))
            .setContentTitle(getString(R.string.app_name) + " Speed Meter")
            .setContentText(firstLine)
            .setStyle(Notification.BigTextStyle().bigText(bigText))
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setPriority(Notification.PRIORITY_MIN)
            .setCategory(Notification.CATEGORY_SERVICE)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        return builder.build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.speed_meter_channel),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.speed_meter_channel_desc)
                setShowBadge(false)
                enableVibration(false)
                enableLights(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "dsignal_speed_meter"
        private const val NOTIFICATION_ID = 4242

        fun setEnabled(context: Context, enabled: Boolean) {
            val intent = Intent(context, SpeedMonitorService::class.java)
            if (enabled) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } else {
                context.stopService(intent)
            }
        }
    }
}
