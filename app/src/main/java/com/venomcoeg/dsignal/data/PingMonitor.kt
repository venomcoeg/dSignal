package com.venomcoeg.dsignal.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Ping otomatis ke host target (default 8.8.8.8, fallback 1.1.1.1).
 *
 * Menjalankan `ping -c 1 -W 2 <host>` di [Dispatchers.IO] dan menerbitkan hasil
 * melalui [state] setiap 3 detik. Hentikan dengan [stop] saat layar/tab tidak aktif
 * untuk hemat baterai.
 */
object PingMonitor {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    private val _state = MutableStateFlow(PingResult())
    val state: StateFlow<PingResult> = _state.asStateFlow()

    /** Mulai polling ping (3 detik sekali). Aman dipanggil berulang kali. */
    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            while (isActive) {
                _state.value = doPing()
                delay(3000L)
            }
        }
    }

    /** Hentikan polling ping. */
    fun stop() {
        job?.cancel()
        job = null
        _state.value = PingResult()
    }

    /** Jalankan satu kali ping dan kembalikan hasil. */
    private fun doPing(): PingResult {
        val hosts = listOf("8.8.8.8", "1.1.1.1")
        for (host in hosts) {
            val result = runPing(host)
            if (result.latencyMs != null) {
                return result.copy(host = host)
            }
        }
        return PingResult(host = hosts.first(), latencyMs = null, error = "Timeout / Offline")
    }

    /** Jalankan `ping -c 1 -W 2 <host>` dan parse `time=XX.X ms`. */
    private fun runPing(host: String): PingResult {
        return try {
            val process = ProcessBuilder("ping", "-c", "1", "-W", "2", host)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().readText()
            process.waitFor(5, TimeUnit.SECONDS)

            val latency = output
                .lines()
                .mapNotNull { it.substringAfterLast("time=")?.substringBefore(" ms")?.toFloatOrNull() }
                .firstOrNull()

            if (latency != null) {
                PingResult(host = host, latencyMs = latency.roundToInt(), error = null)
            } else {
                PingResult(host = host, latencyMs = null, error = "Timeout")
            }
        } catch (e: Exception) {
            PingResult(host = host, latencyMs = null, error = e.message ?: "Error")
        }
    }
}

/** Hasil satu kali pemindaian ping. */
data class PingResult(
    val host: String = "8.8.8.8",
    val latencyMs: Int? = null,
    val error: String? = null,
) {
    val isOk: Boolean get() = latencyMs != null && error == null

    val color: androidx.compose.ui.graphics.Color get() = when {
        latencyMs == null || error != null -> com.venomcoeg.dsignal.ui.theme.BadRed
        latencyMs < 50 -> com.venomcoeg.dsignal.ui.theme.SignalGreen
        latencyMs < 120 -> com.venomcoeg.dsignal.ui.theme.WarnAmber
        else -> com.venomcoeg.dsignal.ui.theme.BadRed
    }

    val label: String get() = when {
        latencyMs == null -> if (error != null) error else "Offline"
        else -> "$latencyMs ms"
    }

    val badgeLabel: String get() = when {
        latencyMs == null || error != null -> "Offline"
        latencyMs < 50 -> "Bagus"
        latencyMs < 120 -> "Cukup"
        else -> "Lambat"
    }
}
