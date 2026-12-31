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

/** Result / progress of the quick speed test. */
data class SpeedTestState(
    val running: Boolean = false,
    val progress: Float = 0f,
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    val error: String? = null,
)
