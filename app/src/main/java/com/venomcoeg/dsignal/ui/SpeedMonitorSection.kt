package com.venomcoeg.dsignal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomcoeg.dsignal.core.formatBytes
import com.venomcoeg.dsignal.core.formatDuration
import com.venomcoeg.dsignal.core.formatKbps
import com.venomcoeg.dsignal.model.SpeedTestPhase
import com.venomcoeg.dsignal.model.SpeedTestState
import com.venomcoeg.dsignal.model.TrafficState
import com.venomcoeg.dsignal.ui.components.GlassCard
import com.venomcoeg.dsignal.ui.components.SpeedometerGauge
import com.venomcoeg.dsignal.ui.theme.AccentCardDark
import com.venomcoeg.dsignal.ui.theme.AccentCyan
import com.venomcoeg.dsignal.ui.theme.BadRed
import com.venomcoeg.dsignal.ui.theme.BorderDark
import com.venomcoeg.dsignal.ui.theme.OnAccentDark
import com.venomcoeg.dsignal.ui.theme.SignalGreen
import com.venomcoeg.dsignal.ui.theme.TextPrimary
import com.venomcoeg.dsignal.ui.theme.TextSecondary
import com.venomcoeg.dsignal.ui.theme.TrackDark
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Reusable real-time speed monitor + Quick Speed Test block.
 *
 * Shared by the "Modem" and "Seluler" tabs so the download/upload columns, session
 * totals, test button, progress and the accent result card are never duplicated.
 */
@Composable
fun SpeedMonitorSection(
    traffic: TrafficState,
    speedTest: SpeedTestState,
    onSpeedTest: () -> Unit,
    onStopSpeedTest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Speedtest.net-style neon speedometer gauge on top of the speed card.
            SpeedometerGauge(
                speedMbps = speedTest.currentMbps,
                phase = speedTest.phase,
                pingMs = speedTest.pingMs,
            )

            val downloadMbps = speedTest.downloadMbps
            val uploadMbps = speedTest.uploadMbps
            if (downloadMbps != null || uploadMbps != null) {
                SpeedTestResultCard(
                    downloadMbps = downloadMbps,
                    uploadMbps = uploadMbps,
                    pingMs = speedTest.pingMs,
                )
            }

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

            val running = speedTest.running
            val progressColor = when (speedTest.phase) {
                SpeedTestPhase.DOWNLOAD -> SignalGreen
                SpeedTestPhase.UPLOAD -> Color(0xFF7C4DFF)
                else -> AccentCyan
            }
            Button(
                onClick = { if (running) onStopSpeedTest() else onSpeedTest() },
                enabled = if (running) true else traffic.supported,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (running) BadRed.copy(alpha = 0.2f) else AccentCyan,
                    contentColor = if (running) BadRed else OnAccentDark,
                    disabledContainerColor = TrackDark,
                    disabledContentColor = TextSecondary,
                ),
            ) {
                Icon(
                    imageVector = if (running) Icons.Rounded.Close else Icons.Rounded.Speed,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (running) "Stop / Batal" else "Quick Speed Test",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                )
            }

            if (running) {
                LinearProgressIndicator(
                    progress = { speedTest.progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = progressColor,
                    trackColor = TrackDark,
                )
            }

            speedTest.error?.let { error ->
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = BadRed,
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
 * every text forced to a single non-wrapping line (fixes the old "Hasil" split).
 */
@Composable
private fun SpeedTestResultCard(
    downloadMbps: Double?,
    uploadMbps: Double?,
    pingMs: Double? = null,
) {
    val title = if (pingMs != null) {
        String.format(Locale.US, "Hasil Speed Test · Ping %d ms", pingMs.roundToInt())
    } else {
        "Hasil Speed Test"
    }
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
            text = title,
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
                maxLines = 1,
                softWrap = false,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = String.format(Locale.US, "%.2f Mbps", bytesPerSecond * 8.0 / 1_000_000.0),
                style = MaterialTheme.typography.titleMedium,
                color = color,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = formatKbps(bytesPerSecond),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                softWrap = false,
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
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            maxLines = 1,
            softWrap = false,
        )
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
