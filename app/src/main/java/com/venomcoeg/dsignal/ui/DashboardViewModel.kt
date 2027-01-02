package com.venomcoeg.dsignal.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.venomcoeg.dsignal.data.ModemSignalFetcher
import com.venomcoeg.dsignal.data.ModemWebIngestResult
import com.venomcoeg.dsignal.data.SpeedTestRunner
import com.venomcoeg.dsignal.model.ModemState
import com.venomcoeg.dsignal.model.PhoneInfoData
import com.venomcoeg.dsignal.model.SignalSnapshot
import com.venomcoeg.dsignal.model.SpeedTestPhase
import com.venomcoeg.dsignal.model.SpeedTestState
import com.venomcoeg.dsignal.model.TrafficState
import com.venomcoeg.dsignal.monitor.PhoneInfoRepository
import com.venomcoeg.dsignal.monitor.SignalRepository
import com.venomcoeg.dsignal.monitor.TrafficMonitor
import com.venomcoeg.dsignal.service.SpeedMeterState
import com.venomcoeg.dsignal.service.SpeedMonitorService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Single-screen MVVM hub: polls the radio repository every 1.2s, mirrors the process wide
 * traffic monitor, and owns the speed test + speed meter toggle.
 */
class DashboardViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = SignalRepository(application)
    private val phoneInfoRepository = PhoneInfoRepository(application)
    private val modemFetcher = ModemSignalFetcher(application)
    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _snapshot = MutableStateFlow(SignalSnapshot())
    val snapshot: StateFlow<SignalSnapshot> = _snapshot.asStateFlow()

    private val _phoneInfo = MutableStateFlow(PhoneInfoData())
    val phoneInfo: StateFlow<PhoneInfoData> = _phoneInfo.asStateFlow()

    /** Modem -> BTS state for the Modem tab (owned by [modemFetcher]). */
    val modem: StateFlow<ModemState> = modemFetcher.state

    val traffic: StateFlow<TrafficState> = TrafficMonitor.state
    val speedMeterRunning: StateFlow<Boolean> = SpeedMeterState.running

    private val _speedTest = MutableStateFlow(SpeedTestState())
    val speedTest: StateFlow<SpeedTestState> = _speedTest.asStateFlow()
    private var speedTestJob: Job? = null

    private val _selectedSubId = MutableStateFlow(-1)

    init {
        TrafficMonitor.ensureStarted()
        _selectedSubId.value = prefs.getInt(KEY_SELECTED_SUB, -1)
        // Restore the status bar speed meter across app restarts.
        if (prefs.getBoolean(KEY_SPEED_METER, false)) {
            SpeedMonitorService.setEnabled(application, true)
        }
        viewModelScope.launch {
            while (isActive) {
                val (snapshot, phoneInfo) = readSnapshotAndPhoneInfo()
                _snapshot.value = snapshot
                _phoneInfo.value = phoneInfo
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    /** Reads the dashboard snapshot and the in-app phone info in one IO pass. */
    private suspend fun readSnapshotAndPhoneInfo(): Pair<SignalSnapshot, PhoneInfoData> =
        withContext(Dispatchers.IO) {
            val snapshot = repository.read(_selectedSubId.value)
            val phoneInfo = runCatching {
                phoneInfoRepository.read(snapshot.selectedSubId)
            }.getOrNull() ?: PhoneInfoData()
            snapshot to mergeSignalIntoPhoneInfo(snapshot, phoneInfo)
        }

    /**
     * The dashboard derives a more accurate signal level / dBm from CellInfo
     * (when location is enabled); reuse it on the Phone Info screen and fall
     * back to the framework SignalStrength level otherwise.
     */
    private fun mergeSignalIntoPhoneInfo(
        snapshot: SignalSnapshot,
        phoneInfo: PhoneInfoData,
    ): PhoneInfoData {
        val dbm = snapshot.heroValue?.roundToInt()
        val level = if (snapshot.signalLevel > 0) {
            snapshot.signalLevel
        } else {
            phoneInfo.signalLevel
        }
        return phoneInfo.copy(
            signalLevel = level,
            signalDbm = dbm ?: phoneInfo.signalDbm,
            signalMetric = snapshot.heroLabel,
        )
    }

    /** Immediate re-read (Refresh BTS button / SIM switch). */
    fun refresh() {
        viewModelScope.launch {
            val (snapshot, phoneInfo) = readSnapshotAndPhoneInfo()
            _snapshot.value = snapshot
            _phoneInfo.value = phoneInfo
        }
    }

    /** Dual SIM: switch the subscription used for data / cell reading. */
    fun selectSim(subId: Int) {
        _selectedSubId.value = subId
        prefs.edit().putInt(KEY_SELECTED_SUB, subId).apply()
        refresh()
    }

    // ---------------------------------------------------------------- modem tab

    /** Manual gateway IP detection (Deteksi button). */
    fun detectModem(ip: String) = modemFetcher.detectAndFetch(ip)

    /** Persist + perform the local ZTE admin login. */
    fun loginModem(ip: String, password: String) = modemFetcher.saveAndLogin(ip, password)

    /** Forget the stored modem admin password. */
    fun clearModemPassword() = modemFetcher.clearPassword()

    /** Consume the one-shot login result event after the dialog handles it. */
    fun consumeModemLoginEvent() = modemFetcher.consumeLoginEvent()

    /** Merge cookies captured by the integrated WebView into the fetcher session. */
    fun syncModemWebCookies(cookieHeader: String?) =
        modemFetcher.importWebViewCookies(cookieHeader)

    /** Parse + apply the in-WebView goform fetch / page-text capture. */
    fun ingestModemWebRead(
        ip: String,
        cookieHeader: String?,
        signalJson: String?,
        pageText: String?,
    ): ModemWebIngestResult =
        modemFetcher.ingestWebViewRead(ip, cookieHeader, signalJson, pageText)

    override fun onCleared() {
        super.onCleared()
        modemFetcher.shutdown()
    }

    fun setSpeedMeterEnabled(enabled: Boolean) {
        SpeedMonitorService.setEnabled(getApplication(), enabled)
        prefs.edit().putBoolean(KEY_SPEED_METER, enabled).apply()
    }

    fun isSpeedMeterEnabled(): Boolean = prefs.getBoolean(KEY_SPEED_METER, false)

    fun runSpeedTest() {
        if (_speedTest.value.running) return
        speedTestJob?.cancel()
        speedTestJob = viewModelScope.launch {
            _speedTest.value = SpeedTestState(
                running = true,
                phase = SpeedTestPhase.PING,
                progress = 0f,
            )
            try {
                val result = SpeedTestRunner.run { progress ->
                    _speedTest.update { current ->
                        if (!current.running) {
                            current
                        } else {
                            current.copy(
                                phase = progress.phase,
                                progress = progress.progress.coerceIn(0f, 1f),
                                currentMbps = progress.currentMbps,
                                pingMs = progress.pingMs ?: current.pingMs,
                                downloadMbps = progress.downloadMbps ?: current.downloadMbps,
                                uploadMbps = progress.uploadMbps ?: current.uploadMbps,
                            )
                        }
                    }
                }
                _speedTest.value = SpeedTestState(
                    running = false,
                    phase = SpeedTestPhase.DONE,
                    progress = 1f,
                    currentMbps = result.downloadMbps,
                    pingMs = result.pingMs,
                    downloadMbps = result.downloadMbps,
                    uploadMbps = result.uploadMbps,
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _speedTest.value = SpeedTestState(
                    running = false,
                    phase = SpeedTestPhase.IDLE,
                    error = error.message ?: "Speed test gagal",
                )
            }
        }
    }

    /** Hands-free cancel: stop the active speed test immediately and reset the gauge. */
    fun stopSpeedTest() {
        speedTestJob?.cancel()
        speedTestJob = null
        _speedTest.value = SpeedTestState()
    }

    /** Opens the hidden RadioInfo screen, falling back to the secret dialer code. */
    fun openNetworkInfo(context: Context) {
        val explicit = Intent().apply {
            setClassName("com.android.phone", "com.android.phone.settings.RadioInfo")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val handled = try {
            context.startActivity(explicit)
            true
        } catch (t: Throwable) {
            false
        }
        if (!handled) {
            try {
                val dial = Intent(
                    Intent.ACTION_DIAL,
                    Uri.parse("tel:${Uri.encode("*#*#4636#*#*")}")
                )
                context.startActivity(dial.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (t: Throwable) {
                try {
                    context.startActivity(
                        Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (ignored: Throwable) {
                    // Nothing else we can do without extra permissions.
                }
            }
        }
    }

    fun openLocationSettings(context: Context) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (t: Throwable) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (ignored: Throwable) {
                // Ignored: the banner simply stays visible.
            }
        }
    }

    companion object {
        private const val PREFS_NAME = "dsignal_prefs"
        private const val KEY_SELECTED_SUB = "selected_sub_id"
        private const val KEY_SPEED_METER = "speed_meter_enabled"
        private const val POLL_INTERVAL_MS = 1200L
    }
}
