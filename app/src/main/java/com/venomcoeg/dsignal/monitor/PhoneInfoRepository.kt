package com.venomcoeg.dsignal.monitor

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.venomcoeg.dsignal.model.PhoneInfoData

/**
 * Reads the detailed telephony / subscription facts shown on the in-app
 * "Info Telepon" screen.
 *
 * Everything here uses the public Android SDK and is best-effort: carrier
 * restrictions, missing runtime permissions or OEM behaviour can make any
 * individual value unavailable, in which case the field stays null and the UI
 * renders "N/A". This class never throws to its caller.
 */
class PhoneInfoRepository(private val context: Context) {

    private val telephonyManager: TelephonyManager?
        get() = context.getSystemService(TelephonyManager::class.java)

    private val subscriptionManager: SubscriptionManager?
        get() = context.getSystemService(SubscriptionManager::class.java)

    private val hasPhoneStatePermission: Boolean
        get() = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

    /**
     * Reads the phone info for [selectedSubId] (the resolved subscription id used
     * by the dashboard). Pass a non-positive value to let the platform default apply.
     */
    fun read(selectedSubId: Int): PhoneInfoData {
        val manager = telephonyManager
            ?: return PhoneInfoData(hasPhonePermission = hasPhoneStatePermission)

        val permission = hasPhoneStatePermission

        val defaultDataSubId = try {
            SubscriptionManager.getDefaultDataSubscriptionId()
        } catch (t: Throwable) {
            SubscriptionManager.INVALID_SUBSCRIPTION_ID
        }

        val subscriptions = try {
            subscriptionManager?.activeSubscriptionInfoList
        } catch (t: SecurityException) {
            null
        } catch (t: Throwable) {
            null
        }

        val subscription = subscriptions?.firstOrNull { it.subscriptionId == selectedSubId }
            ?: subscriptions?.firstOrNull()

        val resolvedSubId = when {
            selectedSubId > 0 -> selectedSubId
            subscription != null -> subscription.subscriptionId
            defaultDataSubId > 0 -> defaultDataSubId
            else -> SubscriptionManager.INVALID_SUBSCRIPTION_ID
        }

        val tm = if (resolvedSubId > 0) {
            try {
                manager.createForSubscriptionId(resolvedSubId)
            } catch (t: Throwable) {
                manager
            }
        } else {
            manager
        }

        val operatorName = firstNotBlank(
            safe { tm.networkOperatorName },
            safe { tm.simOperatorName },
            subscription?.displayName?.toString(),
        )

        val plmn = firstNotBlank(
            safe { tm.networkOperator },
            safe { tm.simOperator },
            subscription?.let { plmnOf(it) },
        )
        val (mcc, mnc) = splitPlmn(plmn)

        val roaming = if (permission) safe { tm.isNetworkRoaming } else null

        val dataStateCode = if (permission) safe { tm.dataState } else null
        val dataStateLabel = mapDataState(dataStateCode)

        val dataNetworkType = if (permission) {
            networkTypeName(safe { tm.dataNetworkType })
        } else {
            null
        }
        val voiceNetworkType = if (permission) {
            networkTypeName(safe { tm.voiceNetworkType })
        } else {
            null
        }

        val phoneNumber = readPhoneNumber(tm, subscription)
        val systemSignalLevel = readSystemSignalLevel(tm)

        return PhoneInfoData(
            operatorName = operatorName,
            plmn = plmn,
            mcc = mcc,
            mnc = mnc,
            isRoaming = roaming,
            dataStateCode = dataStateCode,
            dataState = dataStateLabel,
            dataNetworkType = dataNetworkType,
            voiceNetworkType = voiceNetworkType,
            signalLevel = systemSignalLevel,
            phoneNumber = phoneNumber,
            selectedSubId = resolvedSubId.takeIf { it > 0 }
                ?: subscription?.subscriptionId,
            defaultDataSubId = defaultDataSubId.takeIf {
                it != SubscriptionManager.INVALID_SUBSCRIPTION_ID
            },
            hasPhonePermission = permission,
        )
    }

    // ---------------------------------------------------------------- number

    private fun readPhoneNumber(tm: TelephonyManager, sub: SubscriptionInfo?): String? {
        // SubscriptionInfo#getNumber often carries the MSISDN when provisioned.
        val fromSubscription = try {
            @Suppress("DEPRECATION")
            sub?.number?.takeIf { it.isNotBlank() }
        } catch (t: Throwable) {
            null
        }
        if (fromSubscription != null) return fromSubscription

        // TelephonyManager#getLine1Number needs READ_PHONE_STATE up to API 29 and
        // the separate READ_PHONE_NUMBERS runtime permission from API 30 onwards.
        return try {
            @Suppress("DEPRECATION")
            tm.line1Number?.takeIf { it.isNotBlank() }
        } catch (t: SecurityException) {
            null
        } catch (t: Throwable) {
            null
        }
    }

    // ---------------------------------------------------------------- signal

    /**
     * Framework signal level (0..4) scaled onto the app's 0..5 bar scale.
     * Only available directly from [TelephonyManager] on API 29+; the ViewModel
     * enriches / overrides this with the dashboard's CellInfo-derived values.
     */
    private fun readSystemSignalLevel(tm: TelephonyManager): Int? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return try {
            val strength = tm.signalStrength ?: return null
            val level = strength.level // 0..4
            if (level < 0) null else (level * 5 / 4).coerceIn(0, 5)
        } catch (t: Throwable) {
            null
        }
    }

    // ---------------------------------------------------------------- PLMN

    @Suppress("DEPRECATION")
    private fun plmnOf(info: SubscriptionInfo): String? {
        val mcc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            info.mccString
        } else {
            info.mcc.toString()
        }
        val mnc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            info.mncString
        } else {
            info.mnc.toString()
        }
        return combinePlmn(mcc, mnc)
    }

    private fun splitPlmn(plmn: String?): Pair<String?, String?> {
        if (plmn.isNullOrBlank()) return null to null
        val digits = plmn.trim()
        if (digits.length < 5 || !digits.all { it.isDigit() }) return null to null
        return digits.substring(0, 3) to digits.substring(3)
    }

    private fun combinePlmn(mcc: String?, mnc: String?): String? {
        if (mcc.isNullOrBlank() || mnc.isNullOrBlank()) return null
        if (mcc == "-1" || mnc == "-1") return null
        return mcc + mnc
    }

    // ---------------------------------------------------------------- mappings

    private fun mapDataState(state: Int?): String? = when (state) {
        null -> null
        TelephonyManager.DATA_DISCONNECTED -> "Terputus"
        TelephonyManager.DATA_CONNECTING -> "Menghubungkan…"
        TelephonyManager.DATA_CONNECTED -> "Terhubung"
        TelephonyManager.DATA_SUSPENDED -> "Ditangguhkan"
        else -> "Tidak diketahui ($state)"
    }

    /** Human readable access technology, keeping the raw token (LTE / NR / ...). */
    private fun networkTypeName(type: Int?): String? = when (type) {
        null -> null
        TelephonyManager.NETWORK_TYPE_NR -> "NR (5G)"
        NETWORK_TYPE_LTE_CA -> "LTE-A (4G+)"
        TelephonyManager.NETWORK_TYPE_LTE -> "LTE (4G)"
        TelephonyManager.NETWORK_TYPE_HSPAP -> "HSPA+ (3G+)"
        TelephonyManager.NETWORK_TYPE_HSPA -> "HSPA (3G)"
        TelephonyManager.NETWORK_TYPE_HSDPA -> "HSDPA (3.5G)"
        TelephonyManager.NETWORK_TYPE_HSUPA -> "HSUPA (3.5G)"
        TelephonyManager.NETWORK_TYPE_UMTS -> "UMTS (3G)"
        TelephonyManager.NETWORK_TYPE_EHRPD -> "EHRPD (3G)"
        NETWORK_TYPE_TD_SCDMA -> "TD-SCDMA (3G)"
        TelephonyManager.NETWORK_TYPE_EDGE -> "EDGE (2.5G)"
        TelephonyManager.NETWORK_TYPE_GPRS -> "GPRS (2.5G)"
        TelephonyManager.NETWORK_TYPE_GSM -> "GSM (2G)"
        TelephonyManager.NETWORK_TYPE_CDMA,
        TelephonyManager.NETWORK_TYPE_1xRTT,
        TelephonyManager.NETWORK_TYPE_EVDO_0,
        TelephonyManager.NETWORK_TYPE_EVDO_A,
        TelephonyManager.NETWORK_TYPE_EVDO_B -> "CDMA / EVDO"
        NETWORK_TYPE_IWLAN -> "IWLAN (WiFi Calling)"
        TelephonyManager.NETWORK_TYPE_UNKNOWN -> "Tidak diketahui"
        else -> "Tipe $type"
    }

    // ---------------------------------------------------------------- helpers

    private inline fun <T> safe(block: () -> T): T? = try {
        block()
    } catch (t: Throwable) {
        null
    }

    private fun firstNotBlank(vararg values: String?): String? =
        values.firstOrNull { !it.isNullOrBlank() && it.trim() != "-" }

    private companion object {
        /** Hidden / vendor telephony network type values referenced by number. */
        const val NETWORK_TYPE_TD_SCDMA = 17
        const val NETWORK_TYPE_IWLAN = 18
        const val NETWORK_TYPE_LTE_CA = 19
    }
}
