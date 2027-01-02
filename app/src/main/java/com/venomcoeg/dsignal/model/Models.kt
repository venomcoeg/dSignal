package com.venomcoeg.dsignal.model

/** A single SIM / subscription entry. */
data class SimSlot(
    val subId: Int,
    val name: String,
    val plmn: String,
    val slotIndex: Int,
    val isDefaultData: Boolean,
    /** "Seluler Standby" when WiFi is the active data transport. */
    val standby: Boolean = false,
)

/** Decoded serving cell information. */
data class CellUi(
    val technology: String,
    val cellId: String? = null,
    val enb: String? = null,
    val tac: String? = null,
    val pci: String? = null,
    val channel: String? = null,
    val band: String? = null,
    val frequency: String? = null,
    val bandwidth: String? = null,
    val plmn: String? = null,
)

/** Signal quality classification used by the metric cards. */
enum class Quality(val label: String) {
    EXCELLENT("Excellent"),
    GOOD("Good"),
    FAIR("Fair"),
    BAD("Bad"),
    NA("N/A"),
}

/** The four measured parameters shown in the metric grid. */
enum class MetricKind(val label: String, val unit: String, val min: Float, val max: Float, val t3: Float, val t2: Float, val t1: Float) {
    RSSI("RSSI", "dBm", -110f, -55f, -85f, -75f, -65f),
    RSRP("RSRP", "dBm", -120f, -70f, -110f, -95f, -80f),
    RSRQ("RSRQ", "dB", -20f, -3f, -17f, -13f, -10f),
    SINR("SINR", "dB", -10f, 30f, 0f, 13f, 20f);

    /** Quality bucket for [value]; null / out-of-range values are NA. */
    fun quality(value: Float?): Quality = when {
        value == null || value.isNaN() -> Quality.NA
        value >= t1 -> Quality.EXCELLENT
        value >= t2 -> Quality.GOOD
        value >= t3 -> Quality.FAIR
        else -> Quality.BAD
    }

    /**
     * Percentage for the progress bar, piecewise mapped so that the bar always
     * agrees with [quality]: Bad 0-20, Fair 20-45, Good 45-70, Excellent 70-100.
     */
    fun percent(value: Float?): Int {
        if (value == null || value.isNaN()) return 0
        val v = value.coerceIn(min, max)
        return when {
            v >= t1 -> (70 + 30 * (v - t1) / (max - t1)).toInt().coerceIn(70, 100)
            v >= t2 -> (45 + 25 * (v - t2) / (t1 - t2)).toInt().coerceIn(45, 70)
            v >= t3 -> (20 + 25 * (v - t3) / (t2 - t3)).toInt().coerceIn(20, 45)
            else -> (20 * (v - min) / (t3 - min)).toInt().coerceIn(0, 20)
        }
    }
}

/** WiFi information when the active data transport is WiFi. */
data class WifiInfo(
    val ssid: String?,
    val rssi: Int?,
    val linkSpeedMbps: Int?,
    val frequencyMhz: Int?,
    val channel: Int?,
    val band: String?,
)

/** Full dashboard state, refreshed every 1-2 seconds. */
data class SignalSnapshot(
    val timestamp: Long = 0L,
    val operatorName: String = "-",
    val plmn: String = "-",
    val networkType: String = "-",
    val sims: List<SimSlot> = emptyList(),
    val selectedSubId: Int = -1,
    val cell: CellUi? = null,
    /** Label of the first grid metric, "RSSI" or "RSCP" depending on technology. */
    val primaryMetricLabel: String = "RSSI",
    /** Label of the hero value: RSRP (LTE/NR), RSCP (WCDMA) or RSSI (GSM). */
    val heroLabel: String = "RSRP",
    val heroValue: Float? = null,
    val rssi: Float? = null,
    val rsrp: Float? = null,
    val rsrq: Float? = null,
    val sinr: Float? = null,
    val signalLevel: Int = 0,
    val locationEnabled: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val hasPhoneStatePermission: Boolean = false,
    val message: String? = null,
    /** WiFi info when the active data transport is WiFi; null otherwise. */
    val wifi: WifiInfo? = null,
) {
    val metrics: List<Pair<MetricKind, Float?>>
        get() = listOf(
            MetricKind.RSSI to rssi,
            MetricKind.RSRP to rsrp,
            MetricKind.RSRQ to rsrq,
            MetricKind.SINR to sinr,
        )
}

/** Live traffic counters shared by the UI and the speed meter service. */
data class TrafficState(
    val downloadBps: Long = 0L,
    val uploadBps: Long = 0L,
    val totalDownload: Long = 0L,
    val totalUpload: Long = 0L,
    val startedAt: Long = System.currentTimeMillis(),
    val supported: Boolean = true,
    /** Timestamp of the last sample; guarantees a state emission every second. */
    val sampledAt: Long = 0L,
) {
    val sessionElapsed: Long get() = System.currentTimeMillis() - startedAt
    val totalBytes: Long get() = totalDownload + totalUpload
}

/** Active phase of the quick speed test. */
enum class SpeedTestPhase { IDLE, PING, DOWNLOAD, UPLOAD, DONE }

/** Result / live progress of the quick speed test. */
data class SpeedTestState(
    val running: Boolean = false,
    val phase: SpeedTestPhase = SpeedTestPhase.IDLE,
    val progress: Float = 0f,
    /** Live EMA-smoothed throughput for the active phase (Mbps). */
    val currentMbps: Double = 0.0,
    val pingMs: Double? = null,
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    val error: String? = null,
)

/**
 * Detailed telephony / subscription facts rendered by the in-app
 * [com.venomcoeg.dsignal.ui.PhoneInfoScreen]. Every field is nullable so the UI can
 * fall back to "N/A" whenever the OS / carrier / permission blocks the read.
 */
data class PhoneInfoData(
    val operatorName: String? = null,
    /** MCC+MNC concatenated, e.g. "33010". */
    val plmn: String? = null,
    val mcc: String? = null,
    val mnc: String? = null,
    /** True = roaming, false = home network, null = unknown / denied. */
    val isRoaming: Boolean? = null,
    /** Raw [android.telephony.TelephonyManager] DATA_* state, used for status colouring. */
    val dataStateCode: Int? = null,
    /** Localised data service status, e.g. "Terhubung". */
    val dataState: String? = null,
    /** Data network technology name, e.g. "LTE (4G)" / "NR (5G)". */
    val dataNetworkType: String? = null,
    /** Voice network technology name, e.g. "LTE (VoLTE)" / "GSM". */
    val voiceNetworkType: String? = null,
    /** Signal level on the app's 0..5 scale. */
    val signalLevel: Int? = null,
    /** Best known reference power in dBm (RSRP / RSCP / RSSI). */
    val signalDbm: Int? = null,
    /** Which reference power backs [signalDbm], e.g. "RSRP". */
    val signalMetric: String? = null,
    /** MSISDN / line 1 number when the carrier provisions it and permission allows. */
    val phoneNumber: String? = null,
    /** Subscription id used for this read. */
    val selectedSubId: Int? = null,
    /** Platform default data subscription id. */
    val defaultDataSubId: Int? = null,
    val hasPhonePermission: Boolean = false,
)

/** Detected local modem / gateway brand. */
enum class ModemBrand { UNKNOWN, ZTE, HUAWEI, WIFI_ONLY }

/** Local modem connection / login state. */
enum class ModemConnStatus { IDLE, DETECTING, GUEST, LOGGED_IN, WIFI_ONLY, ERROR }

/** One-shot result of a modem login attempt, observed by the login dialog. */
data class ModemLoginEvent(
    val id: Long,
    val success: Boolean,
    val message: String?,
)

/**
 * State for the "Modem" tab: the modem -> BTS radio facts fetched over the local
 * Wi-Fi LAN from a ZTE / Huawei CPE, plus gateway / login bookkeeping.
 *
 * All radio fields are kept as raw strings/floats so negative values and precision
 * are preserved exactly as reported by the modem (no rounding of the source values).
 */
data class ModemState(
    /** Gateway discovered from the active Wi-Fi (e.g. 192.168.0.1). */
    val gatewayIp: String? = null,
    /** Last manually entered / successfully used IP, persisted in prefs. */
    val savedIp: String? = null,
    /** IP currently being queried. */
    val activeIp: String? = null,
    val brand: ModemBrand = ModemBrand.UNKNOWN,
    /** Short name for detected brands outside ZTE/Huawei (TP-Link, Tenda, FiberHome, ...). */
    val brandName: String? = null,
    val status: ModemConnStatus = ModemConnStatus.IDLE,
    /** True only for a user-initiated detection (drives the Deteksi spinner). */
    val isDetecting: Boolean = false,
    val isLoggingIn: Boolean = false,
    val loginEvent: ModemLoginEvent? = null,
    val hasSavedPassword: Boolean = false,
    /** True after a rejected local modem login (drives the "Gagal" button state). */
    val loginFailed: Boolean = false,
    val message: String? = null,
    /** Last modem HTTP / auth status for the compact debug line. */
    val lastHttpInfo: String? = null,
    val updatedAt: Long = 0L,

    /** OpenWrt ubus session ID (from webtoken cookie / ubus login). */
    val ubusSessionId: String? = null,

    // ---- Radio / BTS facts (modem -> tower) ----
    val signalBar: Int? = null,
    val networkType: String? = null,
    val operator: String? = null,
    /** Primary reference power used by the hero number (RSRP/NR-RSRP/RSSI). */
    val signalDbm: Int? = null,
    val rssi: Float? = null,
    val rsrp: Float? = null,
    val rsrq: Float? = null,
    val sinr: Float? = null,
    val lteRsrp: Float? = null,
    val nrRsrp: Float? = null,
    val cellId: String? = null,
    val lteCellId: String? = null,
    val nrCellId: String? = null,
    val pci: String? = null,
    val ltePci: String? = null,
    val nrPci: String? = null,
    val enodebId: String? = null,
    val lteBand: String? = null,
    val nrBand: String? = null,
    val earfcn: String? = null,
    val arfcn: String? = null,
    val tac: String? = null,
) {
    /** Best Cell ID across LTE / NR / generic. */
    val displayCellId: String? get() = cellId ?: lteCellId ?: nrCellId

    /** Best PCI across LTE / NR / generic. */
    val displayPci: String? get() = pci ?: ltePci ?: nrPci

    /** Best band label across NR / LTE. */
    val displayBand: String? get() = nrBand ?: lteBand

    /** EARFCN / NR-ARFCN for the chip. */
    val displayEarfcn: String? get() = earfcn ?: arfcn
}
