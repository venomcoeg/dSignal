package com.venomcoeg.dsignal.monitor

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import android.net.wifi.WifiInfo as SystemWifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.telephony.CellIdentityCdma
import android.telephony.CellIdentityGsm
import android.telephony.CellIdentityLte
import android.telephony.CellIdentityNr
import android.telephony.CellIdentityWcdma
import android.telephony.CellInfo
import android.telephony.CellInfoCdma
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellSignalStrengthNr
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.venomcoeg.dsignal.core.GsmBands
import com.venomcoeg.dsignal.core.LteBands
import com.venomcoeg.dsignal.core.NrBands
import com.venomcoeg.dsignal.core.WcdmaBands
import com.venomcoeg.dsignal.core.formatFrequency
import com.venomcoeg.dsignal.model.CellUi
import com.venomcoeg.dsignal.model.SignalSnapshot
import com.venomcoeg.dsignal.model.SimSlot
import kotlin.math.log10

/**
 * Non-root radio monitor.
 *
 * Reads the serving cell (operator, PLMN, network generation, CI/TAC/PCI, EARFCN -> band/frequency)
 * and the four signal metrics through the public telephony APIs. Nothing here requires root:
 * cell info additionally needs the location permission *and* the location toggle to be enabled,
 * which is an Android platform restriction.
 */
class SignalRepository(private val context: Context) {

    private data class CellRead(
        val cell: CellUi,
        val primaryLabel: String,
        val primaryValue: Float?,
        val primaryMetricLabel: String,
        val rssi: Float?,
        val rsrp: Float?,
        val rsrq: Float?,
        val sinr: Float?,
    )

    private val telephonyManager: TelephonyManager
        get() = context.getSystemService(TelephonyManager::class.java)

    private val subscriptionManager: SubscriptionManager
        get() = context.getSystemService(SubscriptionManager::class.java)

    private val connectivityManager: ConnectivityManager
        get() = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val wifiManager: WifiManager
        get() = context.getSystemService(Context.WIFI_SERVICE) as WifiManager

    private val hasLocationPermission: Boolean
        get() = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    private val hasPhoneStatePermission: Boolean
        get() = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

    private val hasWifiPermission: Boolean
        get() = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    /** Android requires the location toggle to be on before it exposes Cell ID data. */
    fun isLocationEnabled(): Boolean {
        val lm = context.getSystemService(LocationManager::class.java) ?: return false
        return try {
            @Suppress("DEPRECATION")
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                @Suppress("DEPRECATION")
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        } catch (t: Throwable) {
            false
        }
    }

    /** Returns true when the currently active network transport is WiFi. */
    fun isWifiActive(): Boolean {
        if (!hasWifiPermission) return false
        return try {
            val network = connectivityManager.activeNetwork
            if (network == null) return false
            val caps = connectivityManager.getNetworkCapabilities(network) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        } catch (t: Throwable) {
            false
        }
    }

    /** Reads WiFi details when WiFi is the active transport. */
    fun readWifi(): com.venomcoeg.dsignal.model.WifiInfo? {
        if (!isWifiActive()) return null
        return try {
            val wifiInfo: SystemWifiInfo = wifiManager.connectionInfo
            if (wifiInfo == null) return null
            val ssid = wifiInfo.ssid?.let {
                when {
                    it == null || it == "<unknown ssid>" || it.isEmpty() -> null
                    else -> it.removeSurrounding("\"")
                }
            }
            val rssi = wifiInfo.rssi
            val linkSpeed = wifiInfo.linkSpeed
            val freq = wifiInfo.frequency
            // channelNumber is not available pre-API 33; derive channel from frequency
            val channel = when {
                freq in 2412..2484 -> (freq - 2412) / 5 + 1
                freq in 5170..5825 -> (freq - 5170) / 5 + 1
                freq in 5955..7115 -> (freq - 5955) / 5 + 1
                else -> null
            }
            val band = when {
                freq in 2400..2483 -> "2.4 GHz"
                freq in 5150..5850 -> "5 GHz"
                freq in 5925..7125 -> "6 GHz"
                else -> "?"
            }
            com.venomcoeg.dsignal.model.WifiInfo(
                ssid = ssid,
                rssi = if (rssi == -127 || rssi == Int.MAX_VALUE) null else rssi,
                linkSpeedMbps = if (linkSpeed <= 0) null else linkSpeed,
                frequencyMhz = if (freq <= 0) null else freq,
                channel = channel,
                band = band,
            )
        } catch (t: Throwable) {
            null
        }
    }

    /** Subscriptions visible to the app (dual SIM support). */
    fun readSims(): List<SimSlot> {
        if (!hasPhoneStatePermission) return emptyList()
        val defaultData = try {
            SubscriptionManager.getDefaultDataSubscriptionId()
        } catch (t: Throwable) {
            SubscriptionManager.INVALID_SUBSCRIPTION_ID
        }
        val list = try {
            subscriptionManager.activeSubscriptionInfoList
        } catch (t: SecurityException) {
            null
        } ?: return emptyList()

        return list.mapIndexed { index, info ->
            val slot = if (Build.VERSION.SDK_INT >= 29) info.simSlotIndex else index
            val name = info.displayName?.toString()?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: "SIM ${slot + 1}"
            SimSlot(
                subId = info.subscriptionId,
                name = name,
                plmn = plmnOf(info),
                slotIndex = slot,
                isDefaultData = info.subscriptionId == defaultData,
            )
        }.sortedBy { it.slotIndex }
    }

    @Suppress("DEPRECATION")
    private fun plmnOf(info: android.telephony.SubscriptionInfo): String {
        val mcc = if (Build.VERSION.SDK_INT >= 29) info.mccString else info.mcc.toString()
        val mnc = if (Build.VERSION.SDK_INT >= 29) info.mncString else info.mnc.toString()
        return if (mcc.isNullOrBlank() || mnc.isNullOrBlank() || mcc == "-1" || mnc == "-1") "-"
        else mcc + mnc
    }

    /** Builds the complete dashboard snapshot. Safe to call without any permission. */
    fun read(selectedSubId: Int): SignalSnapshot {
        val locationOn = isLocationEnabled()
        val locationPermission = hasLocationPermission
        val phonePermission = hasPhoneStatePermission

        val wifiActive = isWifiActive()
        val sims = readSims().map { it.copy(standby = wifiActive) }
        val wifiInfo = if (wifiActive) readWifi() else null
        val subId = when {
            selectedSubId > 0 -> selectedSubId
            else -> try {
                SubscriptionManager.getDefaultDataSubscriptionId()
            } catch (t: Throwable) {
                SubscriptionManager.INVALID_SUBSCRIPTION_ID
            }
        }
        val tm = if (subId > 0) {
            try {
                telephonyManager.createForSubscriptionId(subId)
            } catch (t: Throwable) {
                telephonyManager
            }
        } else {
            telephonyManager
        }

        val activeSim = sims.firstOrNull { it.subId == subId } ?: sims.firstOrNull()
        val operatorName = firstNotBlank(
            tm.networkOperatorName,
            activeSim?.name,
            tm.simOperatorName,
        ) ?: "Unknown operator"
        val plmn = firstNotBlank(
            tm.networkOperator,
            activeSim?.takeIf { it.plmn != "-" }?.plmn,
            tm.simOperator,
        ) ?: "-"

        val networkType = if (phonePermission) networkTypeLabel(tm) else "-"
        val read = if (locationPermission && locationOn) readCell(tm) else null

        val message = when {
            !locationPermission -> "Izin Lokasi belum diberikan - Cell ID tidak tersedia"
            !locationOn -> "Lokasi (GPS) belum aktif - Android mewajibkan Lokasi menyala"
            phonePermission && read == null -> "Membaca sel BTS terdaftar..."
            else -> null
        }

        return SignalSnapshot(
            timestamp = System.currentTimeMillis(),
            operatorName = operatorName,
            plmn = plmn,
            networkType = networkType,
            sims = sims,
            selectedSubId = if (subId > 0) subId else -1,
            cell = read?.cell,
            primaryMetricLabel = read?.primaryMetricLabel ?: "RSSI",
            heroLabel = read?.primaryLabel ?: "RSRP",
            heroValue = read?.primaryValue,
            rssi = read?.rssi,
            rsrp = read?.rsrp,
            rsrq = read?.rsrq,
            sinr = read?.sinr,
            signalLevel = levelOf(read?.primaryValue ?: read?.rsrp),
            locationEnabled = locationOn,
            hasLocationPermission = locationPermission,
            hasPhoneStatePermission = phonePermission,
            message = message,
            wifi = wifiInfo,
        )
    }

    /** Signal bars 0..5 derived from the reference power. */
    private fun levelOf(value: Float?): Int = when {
        value == null || value.isNaN() -> 0
        value >= -80f -> 5
        value >= -90f -> 4
        value >= -100f -> 3
        value >= -110f -> 2
        value >= -120f -> 1
        else -> 0
    }

    // ---------------------------------------------------------------- cell info

    private fun readCell(tm: TelephonyManager): CellRead? {
        val list = try {
            tm.allCellInfo
        } catch (t: SecurityException) {
            null
        } ?: return null
        if (list.isEmpty()) return null

        val target = list.firstOrNull { it.isRegistered } ?: list.firstOrNull() ?: return null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && target is CellInfoNr) {
            return readNr(target)
        }

        return when (target) {
            is CellInfoLte -> readLte(target)
            is CellInfoWcdma -> readWcdma(target)
            is CellInfoGsm -> readGsm(target)
            is CellInfoCdma -> readCdma(target)
            else -> null
        }
    }

    private fun readLte(info: CellInfoLte): CellRead {
        val id = info.cellIdentity
        val ss = info.cellSignalStrength

        val ci = id.ci.takeIf { it != CellInfo.UNAVAILABLE }
        val tac = id.tac.takeIf { it != CellInfo.UNAVAILABLE }
        val pci = id.pci.takeIf { it != CellInfo.UNAVAILABLE }
        val earfcn = id.earfcn.takeIf { it != CellInfo.UNAVAILABLE }
        // CellIdentityLte#getBandwidth only exists since Android 9.
        // CellInfo.UNAVAILABLE == Integer.MAX_VALUE; reject it and absurdly large values.
        val bandwidth = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            id.bandwidth.takeIf { it > 0 && it < 200_000 }
        } else {
            null
        }
        val band = earfcn?.let { LteBands.lookup(it) }

        val rsrp = ss.rsrp.takeIf { it != CellInfo.UNAVAILABLE }?.toFloat()
        val rsrq = ss.rsrq.takeIf { it != CellInfo.UNAVAILABLE }?.toFloat()
        val sinr = ss.rssnr.takeIf { it != CellInfo.UNAVAILABLE }?.toFloat()

        // RSSI is not exposed for LTE: derive it from the 3GPP relation
        // RSRQ = 10*log10(N) + RSRP - RSSI  =>  RSSI = RSRP + 10*log10(N) - RSRQ
        val resourceBlocks = bandwidth?.let { (it / 180).coerceIn(6, 273) } ?: 50
        val rssi = if (rsrp != null && rsrq != null) {
            rsrp + (10.0 * log10(resourceBlocks.toDouble())).toFloat() - rsrq
        } else {
            ss.dbm.takeIf { it != CellInfo.UNAVAILABLE }?.toFloat()
        }

        return CellRead(
            cell = CellUi(
                technology = "LTE",
                cellId = ci?.toString(),
                enb = ci?.let { it / 256 }?.toString(),
                tac = tac?.toString(),
                pci = pci?.toString(),
                channel = earfcn?.let { "EARFCN $it" },
                band = band?.band,
                frequency = band?.let { formatFrequency(it.frequencyMhz) },
                bandwidth = bandwidth?.let { "${it / 1000} MHz" },
                plmn = ltePlmn(id),
            ),
            primaryLabel = "RSRP",
            primaryValue = rsrp,
            primaryMetricLabel = "RSSI",
            rssi = rssi,
            rsrp = rsrp,
            rsrq = rsrq,
            sinr = sinr,
        )
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun readNr(info: CellInfoNr): CellRead {
        val id = info.cellIdentity as CellIdentityNr
        val ss = info.cellSignalStrength as CellSignalStrengthNr

        val nci = id.nci.takeIf { it != CellInfo.UNAVAILABLE_LONG }
        val tac = id.tac.takeIf { it != CellInfo.UNAVAILABLE }
        val pci = id.pci.takeIf { it != CellInfo.UNAVAILABLE }
        val nrarfcn = id.nrarfcn.takeIf { it != CellInfo.UNAVAILABLE }
        val bands = if (Build.VERSION.SDK_INT >= 30) id.bands else null
        val band = nrarfcn?.let { NrBands.lookup(it, bands) }

        val rsrp = ss.ssRsrp.takeIf { it != CellInfo.UNAVAILABLE }?.toFloat()
        val rsrq = ss.ssRsrq.takeIf { it != CellInfo.UNAVAILABLE }?.toFloat()
        val sinr = ss.ssSinr.takeIf { it != CellInfo.UNAVAILABLE }?.toFloat()

        // SS-RSSI is not exposed publicly; derive it the same way as LTE (N ~ 100 RB default).
        val rssi = if (rsrp != null && rsrq != null) rsrp + 20f - rsrq else null

        return CellRead(
            cell = CellUi(
                technology = "NR",
                cellId = nci?.toString(),
                tac = tac?.toString(),
                pci = pci?.toString(),
                channel = nrarfcn?.let { "NR-ARFCN $it" },
                band = band?.band,
                frequency = band?.takeIf { !it.frequencyMhz.isNaN() }
                    ?.let { formatFrequency(it.frequencyMhz) },
                plmn = nrPlmn(id),
            ),
            primaryLabel = "SS-RSRP",
            primaryValue = rsrp,
            primaryMetricLabel = "RSSI",
            rssi = rssi,
            rsrp = rsrp,
            rsrq = rsrq,
            sinr = sinr,
        )
    }

    private fun readWcdma(info: CellInfoWcdma): CellRead {
        val id = info.cellIdentity as CellIdentityWcdma
        val ss = info.cellSignalStrength

        val ci = id.cid.takeIf { it != CellInfo.UNAVAILABLE }
        val lac = id.lac.takeIf { it != CellInfo.UNAVAILABLE }
        val psc = id.psc.takeIf { it != CellInfo.UNAVAILABLE }
        val uarfcn = id.uarfcn.takeIf { it != CellInfo.UNAVAILABLE }
        val band = uarfcn?.let { WcdmaBands.lookup(it) }
        val rscp = ss.dbm.takeIf { it != CellInfo.UNAVAILABLE }?.toFloat()

        return CellRead(
            cell = CellUi(
                technology = "WCDMA",
                cellId = ci?.toString(),
                tac = lac?.toString(),
                pci = psc?.toString(),
                channel = uarfcn?.let { "UARFCN $it" },
                band = band?.band,
                frequency = band?.takeIf { !it.frequencyMhz.isNaN() }
                    ?.let { formatFrequency(it.frequencyMhz) },
                plmn = legacyPlmn(id.mcc, id.mnc),
            ),
            primaryLabel = "RSCP",
            primaryValue = rscp,
            primaryMetricLabel = "RSCP",
            rssi = rscp,
            rsrp = null,
            rsrq = null,
            sinr = null,
        )
    }

    private fun readGsm(info: CellInfoGsm): CellRead {
        val id = info.cellIdentity as CellIdentityGsm
        val ss = info.cellSignalStrength

        val cid = id.cid.takeIf { it != CellInfo.UNAVAILABLE }
        val lac = id.lac.takeIf { it != CellInfo.UNAVAILABLE }
        val arfcn = id.arfcn.takeIf { it != CellInfo.UNAVAILABLE }
        val band = arfcn?.let { GsmBands.lookup(it) }
        val rssi = ss.dbm.takeIf { it != CellInfo.UNAVAILABLE }?.toFloat()

        return CellRead(
            cell = CellUi(
                technology = "GSM",
                cellId = cid?.toString(),
                tac = lac?.toString(),
                channel = arfcn?.let { "ARFCN $it" },
                band = band?.band,
                frequency = band?.takeIf { !it.frequencyMhz.isNaN() }
                    ?.let { formatFrequency(it.frequencyMhz) },
                plmn = legacyPlmn(id.mcc, id.mnc),
            ),
            primaryLabel = "RSSI",
            primaryValue = rssi,
            primaryMetricLabel = "RSSI",
            rssi = rssi,
            rsrp = null,
            rsrq = null,
            sinr = null,
        )
    }

    private fun readCdma(info: CellInfoCdma): CellRead {
        val id = info.cellIdentity as CellIdentityCdma
        val ss = info.cellSignalStrength
        val rssi = ss.dbm.takeIf { it != CellInfo.UNAVAILABLE }?.toFloat()

        return CellRead(
            cell = CellUi(
                technology = "CDMA",
                cellId = id.basestationId.takeIf { it != CellInfo.UNAVAILABLE }?.toString(),
                tac = id.networkId.takeIf { it != CellInfo.UNAVAILABLE }?.toString(),
            ),
            primaryLabel = "RSSI",
            primaryValue = rssi,
            primaryMetricLabel = "RSSI",
            rssi = rssi,
            rsrp = null,
            rsrq = null,
            sinr = null,
        )
    }

    // ---------------------------------------------------------------- network type

    private fun networkTypeLabel(tm: TelephonyManager): String = try {
        when (val type = tm.dataNetworkType) {
            TelephonyManager.NETWORK_TYPE_NR -> "5G"
            TelephonyManager.NETWORK_TYPE_LTE -> if (usesCarrierAggregation(tm)) "4G+" else "4G"
            NETWORK_TYPE_LTE_CA -> if (usesCarrierAggregation(tm)) "4G+" else "4G"
            TelephonyManager.NETWORK_TYPE_HSPAP -> "3G+"
            TelephonyManager.NETWORK_TYPE_HSPA,
            TelephonyManager.NETWORK_TYPE_HSDPA,
            TelephonyManager.NETWORK_TYPE_HSUPA,
            TelephonyManager.NETWORK_TYPE_UMTS,
            TelephonyManager.NETWORK_TYPE_EHRPD,
            TelephonyManager.NETWORK_TYPE_EVDO_B,
            NETWORK_TYPE_TD_SCDMA -> "3G"

            TelephonyManager.NETWORK_TYPE_GSM,
            TelephonyManager.NETWORK_TYPE_GPRS,
            TelephonyManager.NETWORK_TYPE_EDGE,
            TelephonyManager.NETWORK_TYPE_CDMA,
            TelephonyManager.NETWORK_TYPE_1xRTT,
            TelephonyManager.NETWORK_TYPE_EVDO_0,
            TelephonyManager.NETWORK_TYPE_EVDO_A,
            TelephonyManager.NETWORK_TYPE_IDEN -> "2G"

            NETWORK_TYPE_IWLAN -> "WiFi"
            else -> "-"
        }
    } catch (security: SecurityException) {
        "-"
    } catch (t: Throwable) {
        "-"
    }

    /**
     * Carrier aggregation is only reachable through a non-SDK accessor on most builds,
     * so it is probed reflectively and silently degrades to "4G" when unavailable.
     */
    private fun usesCarrierAggregation(tm: TelephonyManager): Boolean = try {
        val serviceState = tm.serviceState ?: return false
        val method = serviceState.javaClass.getMethod("getIsUsingCarrierAggregation")
        method.invoke(serviceState) as? Boolean ?: false
    } catch (security: SecurityException) {
        false
    } catch (t: Throwable) {
        false
    }

    // ---------------------------------------------------------------- helpers

    @Suppress("DEPRECATION")
    private fun ltePlmn(id: android.telephony.CellIdentityLte): String? {
        val mcc = if (Build.VERSION.SDK_INT >= 29) id.mccString else id.mcc.takeIf { it != CellInfo.UNAVAILABLE }?.toString()
        val mnc = if (Build.VERSION.SDK_INT >= 29) id.mncString else id.mnc.takeIf { it != CellInfo.UNAVAILABLE }?.toString()
        return combinePlmn(mcc, mnc)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    @Suppress("DEPRECATION")
    private fun nrPlmn(id: android.telephony.CellIdentityNr): String? =
        combinePlmn(id.mccString, id.mncString)

    @Suppress("DEPRECATION")
    private fun legacyPlmn(mcc: Int, mnc: Int): String? = combinePlmn(
        mcc.takeIf { it != CellInfo.UNAVAILABLE }?.toString(),
        mnc.takeIf { it != CellInfo.UNAVAILABLE }?.toString(),
    )

    private fun combinePlmn(mcc: String?, mnc: String?): String? {
        if (mcc.isNullOrBlank() || mnc.isNullOrBlank()) return null
        if (mcc == "-1" || mnc == "-1") return null
        return mcc + mnc
    }

    private fun firstNotBlank(vararg values: String?): String? =
        values.firstOrNull { !it.isNullOrBlank() && it.trim() != "-" }

    companion object {
        /** Hidden telephony network types, referenced by value to stay compile safe. */
        private const val NETWORK_TYPE_TD_SCDMA = 17
        private const val NETWORK_TYPE_IWLAN = 18
        private const val NETWORK_TYPE_LTE_CA = 19
    }
}
