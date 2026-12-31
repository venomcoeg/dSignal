package com.venomcoeg.dsignal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomcoeg.dsignal.model.MetricKind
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
import com.venomcoeg.dsignal.ui.theme.OnAccentDark
import com.venomcoeg.dsignal.ui.theme.SignalGreen
import com.venomcoeg.dsignal.ui.theme.TextPrimary
import com.venomcoeg.dsignal.ui.theme.TextSecondary
import com.venomcoeg.dsignal.ui.theme.TrackDark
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
    onToggleMeter: (Boolean) -> Unit,
    onSelectSim: (Int) -> Unit,
    onRefresh: () -> Unit,
    onSpeedTest: () -> Unit,
    onOpenPhoneInfo: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HeaderSection(
            snapshot = snapshot,
            meterRunning = meterRunning,
            onToggleMeter = onToggleMeter,
            onSelectSim = onSelectSim,
        )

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

        snapshot.wifi?.let { wifi ->
            WifiInfoCard(wifi = wifi)
        }

        HeroCard(snapshot = snapshot)
        MetricGrid(snapshot = snapshot)
        TrafficSection(traffic = traffic, speedTest = speedTest, onSpeedTest = onSpeedTest)
        QuickActions(onRefresh = onRefresh, onOpenPhoneInfo = onOpenPhoneInfo)

        Spacer(modifier = Modifier.height(6.dp))
    }
}

// ---------------------------------------------------------------- header

@Composable
private fun HeaderSection(
    snapshot: SignalSnapshot,
    meterRunning: Boolean,
    onToggleMeter: (Boolean) -> Unit,
    onSelectSim: (Int) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = Icons.Rounded.CellTower,
            contentDescription = null,
            tint = AccentCyan,
            modifier = Modifier.size(30.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = snapshot.operatorName,
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = "Speed Bar",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Switch(
                checked = meterRunning,
                onCheckedChange = onToggleMeter,
                colors = SwitchDefaults.colors(
                    checkedTrackColor = AccentCyan,
                    checkedThumbColor = OnAccentDark,
                    checkedBorderColor = AccentCyan,
                    uncheckedTrackColor = TrackDark,
                    uncheckedThumbColor = TextSecondary,
                    uncheckedBorderColor = BorderDark,
                ),
            )
        }
    }

    if (snapshot.sims.size > 1) {
        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            snapshot.sims.forEach { sim ->
                val selected = sim.subId == snapshot.selectedSubId
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (selected) AccentCyan.copy(alpha = 0.16f) else TrackDark)
                        .then(
                            if (selected) {
                                Modifier.border(1.dp, AccentCyan, RoundedCornerShape(999.dp))
                            } else {
                                Modifier
                            }
                        )
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                        .weight(1f),
                ) {
                    Text(
                        text = "SIM ${sim.slotIndex + 1} · ${sim.name}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) AccentCyan else TextSecondary,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }

    // Keterangan "Seluler Standby" hanya ditampilkan saat WiFi aktif, di samping chip SIM.
    if (snapshot.wifi != null && snapshot.sims.isNotEmpty()) {
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.End) {
            Pill(
                text = "Seluler Standby (data lewat WiFi)",
                foreground = WifiBlue,
                background = WifiBlue.copy(alpha = 0.14f),
            )
        }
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
private fun WifiInfoCard(wifi: com.venomcoeg.dsignal.model.WifiInfo) {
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

// ---------------------------------------------------------------- traffic

@Composable
private fun TrafficSection(
    traffic: TrafficState,
    speedTest: SpeedTestState,
    onSpeedTest: () -> Unit,
) {
    GlassCard {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SpeedColumn(
                    title = "Download",
                    bytesPerSecond = traffic.downloadBps,
                    color = SignalGreen,
                    icon = Icons.Rounded.ArrowDownward,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(56.dp)
                        .background(BorderDark),
                )
                SpeedColumn(
                    title = "Upload",
                    bytesPerSecond = traffic.uploadBps,
                    color = AccentCyan,
                    icon = Icons.Rounded.ArrowUpward,
                    modifier = Modifier.weight(1f),
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TotalChip(label = "D", value = formatBytes(traffic.totalDownload), modifier = Modifier.weight(1f))
                TotalChip(label = "U", value = formatBytes(traffic.totalUpload), modifier = Modifier.weight(1f))
                TotalChip(label = "T", value = formatBytes(traffic.totalBytes), modifier = Modifier.weight(1f))
                TotalChip(
                    label = "Waktu",
                    value = formatDuration(traffic.sessionElapsed),
                    modifier = Modifier.weight(1.2f),
                )
            }

            HorizontalDivider(color = BorderDark)

            Button(
                onClick = onSpeedTest,
                enabled = !speedTest.running && traffic.supported,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentCyan,
                    contentColor = OnAccentDark,
                    disabledContainerColor = TrackDark,
                    disabledContentColor = TextSecondary,
                ),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Speed,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (speedTest.running) "Menguji koneksi..." else "Quick Speed Test",
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            if (speedTest.running) {
                LinearProgressIndicator(
                    progress = { speedTest.progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = AccentCyan,
                    trackColor = TrackDark,
                )
            }

            val downloadMbps = speedTest.downloadMbps
            val uploadMbps = speedTest.uploadMbps
            if (downloadMbps != null || uploadMbps != null) {
                SpeedTestResultCard(
                    downloadMbps = downloadMbps,
                    uploadMbps = uploadMbps,
                )
            }

            speedTest.error?.let { error ->
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = com.venomcoeg.dsignal.ui.theme.BadRed,
                )
            }

            if (!traffic.supported) {
                Text(
                    text = "TrafficStats tidak tersedia pada perangkat ini.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }
    }
}

/**
 * Compact accent card for the Quick Speed Test result. The title sits on its own
 * centered line and the DL / UL values share a second line with a thin divider,
 * every text forced to a single non-wrapping line (fixes "Hasil" being split).
 */
@Composable
private fun SpeedTestResultCard(
    downloadMbps: Double?,
    uploadMbps: Double?,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(AccentCardDark)
            .border(1.dp, AccentCyan.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Hasil Speed Test",
            color = AccentCyan,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            SpeedResultValue(
                text = String.format(Locale.US, "↓ DL %.2f Mbps", downloadMbps ?: 0.0),
                color = SignalGreen,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(16.dp)
                    .background(AccentCyan.copy(alpha = 0.35f)),
            )
            SpeedResultValue(
                text = String.format(Locale.US, "↑ UL %.2f Mbps", uploadMbps ?: 0.0),
                color = AccentCyan,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SpeedResultValue(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        color = color,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        softWrap = false,
        textAlign = TextAlign.Center,
        modifier = modifier,
    )
}

@Composable
private fun SpeedColumn(
    title: String,
    bytesPerSecond: Long,
    color: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = color,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column {
            Text(
                text = title.uppercase(Locale.US),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = String.format(Locale.US, "%.2f Mbps", bytesPerSecond * 8.0 / 1_000_000.0),
                style = MaterialTheme.typography.titleMedium,
                color = color,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            Text(
                text = formatKbps(bytesPerSecond),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
        }
    }
}

@Composable
private fun TotalChip(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(TrackDark.copy(alpha = 0.6f))
            .padding(horizontal = 8.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary,
            maxLines = 1,
            softWrap = false,
        )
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
