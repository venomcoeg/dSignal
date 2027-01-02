package com.venomcoeg.dsignal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomcoeg.dsignal.data.ModemWebIngestResult
import com.venomcoeg.dsignal.model.MetricKind
import com.venomcoeg.dsignal.model.ModemBrand
import com.venomcoeg.dsignal.model.ModemState
import com.venomcoeg.dsignal.model.Quality
import com.venomcoeg.dsignal.model.SignalSnapshot
import com.venomcoeg.dsignal.model.SpeedTestState
import com.venomcoeg.dsignal.model.TrafficState
import com.venomcoeg.dsignal.ui.components.GlassCard
import com.venomcoeg.dsignal.ui.components.InfoTile
import com.venomcoeg.dsignal.ui.components.MetricCard
import com.venomcoeg.dsignal.ui.components.NoticeBanner
import com.venomcoeg.dsignal.ui.components.Pill
import com.venomcoeg.dsignal.ui.components.SignalBars
import com.venomcoeg.dsignal.ui.components.formatMetricValue
import com.venomcoeg.dsignal.ui.components.qualityColor
import com.venomcoeg.dsignal.ui.theme.AccentCardDark
import com.venomcoeg.dsignal.ui.theme.AccentCyan
import com.venomcoeg.dsignal.ui.theme.BorderDark
import com.venomcoeg.dsignal.ui.theme.CardDark
import com.venomcoeg.dsignal.ui.theme.OnAccentDark
import com.venomcoeg.dsignal.ui.theme.SignalGreen
import com.venomcoeg.dsignal.ui.theme.TextPrimary
import com.venomcoeg.dsignal.ui.theme.TextSecondary
import com.venomcoeg.dsignal.ui.theme.TrackDark
import com.venomcoeg.dsignal.ui.theme.WarnAmber
import com.venomcoeg.dsignal.ui.theme.WifiBlue
import com.venomcoeg.dsignal.core.formatBytes
import com.venomcoeg.dsignal.core.formatDuration
import com.venomcoeg.dsignal.core.formatKbps
import com.venomcoeg.dsignal.core.formatMbps
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun DashboardScreen(
    snapshot: SignalSnapshot,
    traffic: TrafficState,
    speedTest: SpeedTestState,
    meterRunning: Boolean,
    modem: ModemState,
    onToggleMeter: (Boolean) -> Unit,
    onSelectSim: (Int) -> Unit,
    onRefresh: () -> Unit,
    onSpeedTest: () -> Unit,
    onStopSpeedTest: () -> Unit,
    onDetectModem: (String) -> Unit,
    onLoginModem: (String, String) -> Unit,
    onClearModemPassword: () -> Unit,
    onConsumeModemLoginEvent: () -> Unit,
    onSyncModemWebCookies: (String?) -> Unit,
    onIngestModemWebRead: (
        ip: String,
        cookieHeader: String?,
        signalJson: String?,
        pageText: String?,
    ) -> ModemWebIngestResult,
    onOpenPhoneInfo: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 0 = Modem (modem -> BTS pointing), 1 = Seluler (SIM cellular radio).
    var selectedTab by remember { mutableIntStateOf(0) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HeaderSection(
            snapshot = snapshot,
            modem = modem,
            selectedTab = selectedTab,
            meterRunning = meterRunning,
            onToggleMeter = onToggleMeter,
        )

        DashboardTabBar(selected = selectedTab, onSelect = { selectedTab = it })

        when (selectedTab) {
            0 -> ModemTab(
                modem = modem,
                wifi = snapshot.wifi,
                traffic = traffic,
                speedTest = speedTest,
                onSpeedTest = onSpeedTest,
                onStopSpeedTest = onStopSpeedTest,
                onDetect = onDetectModem,
                onLogin = onLoginModem,
                onClearPassword = onClearModemPassword,
                onConsumeLoginEvent = onConsumeModemLoginEvent,
                onSyncWebCookies = onSyncModemWebCookies,
                onIngestWebRead = onIngestModemWebRead,
            )

            else -> CellularTab(
                snapshot = snapshot,
                traffic = traffic,
                speedTest = speedTest,
                onSpeedTest = onSpeedTest,
                onStopSpeedTest = onStopSpeedTest,
                onSelectSim = onSelectSim,
                onRefresh = onRefresh,
                onOpenPhoneInfo = onOpenPhoneInfo,
                onOpenLocationSettings = onOpenLocationSettings,
            )
        }

        Spacer(modifier = Modifier.height(6.dp))
    }
}

// ---------------------------------------------------------------- tab bar

@Composable
private fun DashboardTabBar(selected: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(999.dp))
            .background(CardDark)
            .border(1.dp, BorderDark, RoundedCornerShape(999.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        DashboardTabChip(
            text = "Modem",
            icon = Icons.Rounded.Wifi,
            selected = selected == 0,
            modifier = Modifier.weight(1f),
            onClick = { onSelect(0) },
        )
        DashboardTabChip(
            text = "Seluler",
            icon = Icons.Rounded.CellTower,
            selected = selected == 1,
            modifier = Modifier.weight(1f),
            onClick = { onSelect(1) },
        )
    }
}

@Composable
private fun DashboardTabChip(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .then(
                if (selected) {
                    Modifier
                        .background(AccentCyan.copy(alpha = 0.18f))
                        .border(1.dp, AccentCyan, RoundedCornerShape(999.dp))
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) AccentCyan else TextSecondary,
            modifier = Modifier.size(17.dp),
        )
        Spacer(modifier = Modifier.width(7.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) AccentCyan else TextSecondary,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
        )
    }
}

// ---------------------------------------------------------------- cellular tab

@Composable
private fun CellularTab(
    snapshot: SignalSnapshot,
    traffic: TrafficState,
    speedTest: SpeedTestState,
    onSpeedTest: () -> Unit,
    onStopSpeedTest: () -> Unit,
    onSelectSim: (Int) -> Unit,
    onRefresh: () -> Unit,
    onOpenPhoneInfo: () -> Unit,
    onOpenLocationSettings: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CellularSimSelector(snapshot = snapshot, onSelectSim = onSelectSim)

        if (snapshot.wifi != null && snapshot.sims.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Pill(
                    text = "Seluler Standby (data lewat WiFi)",
                    foreground = WifiBlue,
                    background = WifiBlue.copy(alpha = 0.14f),
                )
            }
        }

        if (!snapshot.locationEnabled) {
            NoticeBanner(
                title = "Lokasi belum aktif",
                subtitle = "Android mewajibkan Lokasi (GPS) menyala untuk membaca Cell ID / BTS.",
                actionLabel = "Aktifkan",
                onAction = onOpenLocationSettings,
            )
        } else if (snapshot.message != null) {
            NoticeBanner(
                title = snapshot.message,
                subtitle = "Data akan diperbarui otomatis setiap 1-2 detik.",
                actionLabel = "Refresh",
                onAction = onRefresh,
            )
        }

        HeroCard(snapshot = snapshot)
        MetricGrid(snapshot = snapshot)
        SpeedMonitorSection(
            traffic = traffic,
            speedTest = speedTest,
            onSpeedTest = onSpeedTest,
            onStopSpeedTest = onStopSpeedTest,
        )
        QuickActions(onRefresh = onRefresh, onOpenPhoneInfo = onOpenPhoneInfo)
    }
}

@Composable
private fun CellularSimSelector(
    snapshot: SignalSnapshot,
    onSelectSim: (Int) -> Unit,
) {
    val sims = snapshot.sims
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (sims.isEmpty()) {
            CellularSimChip(
                text = "SIM tidak tersedia",
                selected = false,
                onClick = null,
                modifier = Modifier.weight(1f),
            )
        } else {
            val effectiveSelected = snapshot.selectedSubId
                .takeIf { id -> sims.any { it.subId == id } }
                ?: sims.firstOrNull()?.subId
            sims.forEach { sim ->
                CellularSimChip(
                    text = "SIM ${sim.slotIndex + 1}",
                    selected = sim.subId == effectiveSelected,
                    onClick = { onSelectSim(sim.subId) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun CellularSimChip(
    text: String,
    selected: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var chipModifier: Modifier = modifier
        .clip(RoundedCornerShape(999.dp))
        .background(if (selected) AccentCyan.copy(alpha = 0.16f) else TrackDark)
        .then(
            if (selected) {
                Modifier.border(1.dp, AccentCyan, RoundedCornerShape(999.dp))
            } else {
                Modifier
            },
        )
    if (onClick != null) chipModifier = chipModifier.clickable(onClick = onClick)
    Box(
        modifier = chipModifier.padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) AccentCyan else TextSecondary,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
        )
    }
}

// ---------------------------------------------------------------- header

@Composable
private fun HeaderSection(
    snapshot: SignalSnapshot,
    modem: ModemState,
    selectedTab: Int,
    meterRunning: Boolean,
    onToggleMeter: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f, fill = false),
            horizontalAlignment = Alignment.Start,
        ) {
            if (selectedTab == 0) {
                Text(
                    text = modemHeaderTitle(modem),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Wifi,
                        contentDescription = null,
                        tint = AccentCyan,
                        modifier = Modifier.size(18.dp),
                    )
                    ModemHeaderBrandBadge(brand = modem.brand)
                    val ip = modem.activeIp
                    if (!ip.isNullOrBlank()) {
                        Pill(
                            text = ip,
                            modifier = Modifier.weight(1f, fill = false),
                            foreground = TextSecondary,
                            background = TrackDark,
                            fontSize = 11.sp,
                            horizontalPadding = 8.dp,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                Text(
                    text = snapshot.operatorName,
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CellTower,
                        contentDescription = null,
                        tint = AccentCyan,
                        modifier = Modifier.size(18.dp),
                    )
                    NetworkBadge(networkType = snapshot.networkType)
                    if (snapshot.wifi != null) {
                        Pill(
                            text = "WiFi",
                            foreground = WifiBlue,
                            background = WifiBlue.copy(alpha = 0.14f),
                        )
                    }
                    Pill(
                        text = snapshot.plmn,
                        foreground = TextSecondary,
                        background = TrackDark,
                    )
                }
            }
        }
        Row(
            modifier = Modifier.padding(start = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Speed Bar",
                color = Color(0xFFB0BEC5),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false
            )
            Switch(
                checked = meterRunning,
                onCheckedChange = onToggleMeter
            )
        }
    }
}

private fun modemHeaderTitle(modem: ModemState): String {
    val operator = modem.operator?.trim()?.takeIf { it.isNotBlank() && it != "-" }
    if (!operator.isNullOrBlank()) return operator
    return when (modem.brand) {
        ModemBrand.HUAWEI -> "Modem Huawei"
        ModemBrand.WIFI_ONLY -> "Wi-Fi Standar"
        else -> "Modem ZTE"
    }
}

@Composable
private fun ModemHeaderBrandBadge(brand: ModemBrand) {
    when (brand) {
        ModemBrand.ZTE -> Pill(
            text = "ZTE",
            foreground = AccentCyan,
            background = AccentCyan.copy(alpha = 0.14f),
        )
        ModemBrand.HUAWEI -> Pill(
            text = "Huawei",
            foreground = WarnAmber,
            background = WarnAmber.copy(alpha = 0.14f),
        )
        ModemBrand.WIFI_ONLY -> Pill(
            text = "Wi-Fi",
            foreground = WifiBlue,
            background = WifiBlue.copy(alpha = 0.14f),
        )
        ModemBrand.UNKNOWN -> Pill(
            text = "ZTE",
            foreground = TextSecondary,
            background = TrackDark,
        )
    }
}

@Composable
private fun NetworkBadge(networkType: String) {
    val (foreground, background) = when {
        networkType.startsWith("5") -> SignalGreen to SignalGreen.copy(alpha = 0.14f)
        networkType.startsWith("4") -> AccentCyan to AccentCyan.copy(alpha = 0.14f)
        networkType == "-" -> TextSecondary to TrackDark
        else -> com.venomcoeg.dsignal.ui.theme.WarnAmber to
            com.venomcoeg.dsignal.ui.theme.WarnAmber.copy(alpha = 0.14f)
    }
    Pill(
        text = when (networkType) {
            "4G" -> "4G LTE"
            "4G+" -> "4G LTE+"
            "5G" -> "5G NR"
            else -> networkType
        },
        foreground = foreground,
        background = background,
    )
}

// ---------------------------------------------------------------- hero

@Composable
private fun HeroCard(snapshot: SignalSnapshot) {
    val cell = snapshot.cell
    val heroQuality = when (snapshot.heroLabel) {
        "RSRP" -> MetricKind.RSRP.quality(snapshot.heroValue)
        "RSCP" -> MetricKind.RSSI.quality(snapshot.heroValue)
        else -> MetricKind.RSSI.quality(snapshot.heroValue)
    }
    val barColor = qualityColor(heroQuality)

    GlassCard {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SignalBars(level = snapshot.signalLevel, barColor = barColor)
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = formatMetricValue(MetricKind.RSRP, snapshot.heroValue),
                            style = MaterialTheme.typography.headlineLarge,
                            color = if (snapshot.heroValue == null) TextSecondary else TextPrimary,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "dBm",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            modifier = Modifier.padding(bottom = 5.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Pill(
                        text = "${snapshot.heroLabel} · ${heroQuality.label}",
                        foreground = barColor,
                        background = barColor.copy(alpha = 0.14f),
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = cell?.band ?: "--",
                            style = MaterialTheme.typography.titleMedium,
                            color = AccentCyan,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                        )
                        if (cell != null) {
                            Pill(
                                text = cell.technology,
                                foreground = TextSecondary,
                                background = TrackDark,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = cell?.frequency ?: "Frekuensi --",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = BorderDark)
            Spacer(modifier = Modifier.height(14.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoTile(label = "Cell ID", value = cell?.cellId, weight = 1.35f)
                InfoTile(label = "PCI", value = cell?.pci, weight = 0.7f)
                InfoTile(
                    label = if (snapshot.networkType == "LTE" || snapshot.networkType == "4G" || snapshot.networkType == "4G+") "TAC" else "TAC/LAC",
                    value = cell?.tac,
                    weight = 0.85f,
                )
                InfoTile(label = "eNB", value = cell?.enb, weight = 1.1f)
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Pill(
                    text = cell?.channel ?: "Channel --",
                    foreground = TextSecondary,
                    background = TrackDark,
                )
                cell?.bandwidth?.let {
                    Pill(text = "BW $it", foreground = TextSecondary, background = TrackDark)
                }
                cell?.plmn?.let {
                    Pill(text = "PLMN $it", foreground = TextSecondary, background = TrackDark)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- wifi info card

@Composable
internal fun WifiInfoCard(wifi: com.venomcoeg.dsignal.model.WifiInfo) {
    val rssiQuality = when {
        wifi.rssi == null -> Quality.NA
        wifi.rssi >= -50 -> Quality.EXCELLENT
        wifi.rssi >= -60 -> Quality.GOOD
        wifi.rssi >= -70 -> Quality.FAIR
        else -> Quality.BAD
    }
    val barColor = qualityColor(rssiQuality)

    GlassCard {
        Column(modifier = Modifier.padding(14.dp)) {
            // ---------- Baris atas: ikon + SSID kiri (ellipsis), pill channel kanan ----------
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Wifi,
                    contentDescription = null,
                    tint = WifiBlue,
                    modifier = Modifier.size(26.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = wifi.ssid ?: "<unknown ssid>",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Pill(
                    text = wifi.channel?.let { "Ch $it" } ?: "Ch --",
                    foreground = WifiBlue,
                    background = WifiBlue.copy(alpha = 0.14f),
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // ---------- Baris bawah: simetris seperti HeroSignalCard ----------
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Kiri: badge band di atas 5 bar sinyal, rata kiri
                Column(
                    horizontalAlignment = Alignment.Start,
                ) {
                    Text(
                        text = wifi.band ?: "--",
                        fontSize = 10.sp,
                        color = WifiBlue,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    SignalBars(
                        level = wifiSignalLevel(wifi.rssi),
                        modifier = Modifier.height(32.dp),
                        barColor = barColor,
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                // Tengah: angka dBm besar + pill kualitas dengan warna seperti HeroSignalCard
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = wifi.rssi?.toString() ?: "--",
                            style = MaterialTheme.typography.headlineLarge,
                            color = if (wifi.rssi == null) TextSecondary else TextPrimary,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "dBm",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            modifier = Modifier.padding(bottom = 5.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Pill(
                        text = rssiQuality.label,
                        foreground = barColor,
                        background = barColor.copy(alpha = 0.14f),
                    )
                }
                // Kanan: link speed sejajar dengan dBm / pill kualitas
                Column(horizontalAlignment = Alignment.End) {
                    Pill(
                        text = wifi.linkSpeedMbps?.let { "$it Mbps" } ?: "-- Mbps",
                        foreground = WifiBlue,
                        background = WifiBlue.copy(alpha = 0.14f),
                    )
                }
            }
        }
    }
}

private fun wifiSignalLevel(rssi: Int?): Int = when {
    rssi == null -> 0
    rssi >= -50 -> 5
    rssi >= -60 -> 4
    rssi >= -70 -> 3
    rssi >= -80 -> 2
    rssi >= -90 -> 1
    else -> 0
}

// ---------------------------------------------------------------- metric grid

@Composable
private fun MetricGrid(snapshot: SignalSnapshot) {
    val metrics = snapshot.metrics
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricCard(
                kind = metrics[0].first,
                value = metrics[0].second,
                modifier = Modifier.weight(1f),
                labelOverride = snapshot.primaryMetricLabel.takeIf { metrics[0].first == MetricKind.RSSI },
            )
            MetricCard(
                kind = metrics[1].first,
                value = metrics[1].second,
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricCard(
                kind = metrics[2].first,
                value = metrics[2].second,
                modifier = Modifier.weight(1f),
            )
            MetricCard(
                kind = metrics[3].first,
                value = metrics[3].second,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

// ---------------------------------------------------------------- quick actions

@Composable
private fun QuickActions(onRefresh: () -> Unit, onOpenPhoneInfo: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(
            onClick = onRefresh,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(14.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, BorderDark),
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                tint = AccentCyan,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = "Refresh BTS", color = TextPrimary, style = MaterialTheme.typography.labelMedium)
        }
        OutlinedButton(
            onClick = onOpenPhoneInfo,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(14.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, BorderDark),
        ) {
            Icon(
                imageVector = Icons.Rounded.Dialpad,
                contentDescription = null,
                tint = SignalGreen,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Mode Jaringan",
                color = TextPrimary,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}
