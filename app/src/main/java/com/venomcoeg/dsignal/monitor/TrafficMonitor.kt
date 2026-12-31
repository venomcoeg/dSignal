package com.venomcoeg.dsignal.monitor

import android.net.TrafficStats
import com.venomcoeg.dsignal.model.TrafficState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Samples [TrafficStats] once per second and publishes live throughput plus session totals.
 *
 * A single process-wide monitor keeps the dashboard numbers and the status bar speed meter
 * perfectly consistent: both read the same [StateFlow].
 */
object TrafficMonitor {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    private val _state = MutableStateFlow(TrafficState())
    val state: StateFlow<TrafficState> = _state.asStateFlow()

    /** Starts sampling exactly once; safe to call from the Application and the service. */
    @Synchronized
    fun ensureStarted() {
        if (job?.isActive == true) return

        val startRx = TrafficStats.getTotalRxBytes()
        val startTx = TrafficStats.getTotalTxBytes()
        if (startRx < 0L || startTx < 0L) {
            _state.update { it.copy(supported = false) }
            return
        }

        _state.value = TrafficState(
            totalDownload = 0L,
            totalUpload = 0L,
            startedAt = System.currentTimeMillis(),
            supported = true,
        )

        job = scope.launch {
            var lastRx = startRx
            var lastTx = startTx
            while (isActive) {
                delay(SAMPLE_INTERVAL_MS)
                val rx = TrafficStats.getTotalRxBytes()
                val tx = TrafficStats.getTotalTxBytes()
                if (rx < 0L || tx < 0L) {
                    _state.update { it.copy(supported = false, downloadBps = 0L, uploadBps = 0L) }
                    break
                }
                val downloaded = (rx - lastRx).coerceAtLeast(0L)
                val uploaded = (tx - lastTx).coerceAtLeast(0L)
                lastRx = rx
                lastTx = tx
                _state.update {
                    it.copy(
                        downloadBps = downloaded,
                        uploadBps = uploaded,
                        totalDownload = (rx - startRx).coerceAtLeast(0L),
                        totalUpload = (tx - startTx).coerceAtLeast(0L),
                        supported = true,
                        sampledAt = System.currentTimeMillis(),
                    )
                }
            }
        }
    }

    /** Clears the session counters (speed test / manual reset). */
    fun resetSession() {
        ensureStarted()
        _state.update {
            it.copy(
                totalDownload = 0L,
                totalUpload = 0L,
                downloadBps = 0L,
                uploadBps = 0L,
                startedAt = System.currentTimeMillis(),
            )
        }
    }

    private const val SAMPLE_INTERVAL_MS = 1000L
}
