package com.venomcoeg.dsignal.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.venomcoeg.dsignal.model.PhoneInfoData
import com.venomcoeg.dsignal.model.SimSlot
import com.venomcoeg.dsignal.ui.components.GlassCard
import com.venomcoeg.dsignal.ui.components.Pill
import com.venomcoeg.dsignal.ui.theme.AccentCyan
import com.venomcoeg.dsignal.ui.theme.BackgroundDark
import com.venomcoeg.dsignal.ui.theme.BadRed
import com.venomcoeg.dsignal.ui.theme.BorderDark
import com.venomcoeg.dsignal.ui.theme.CardDark
import com.venomcoeg.dsignal.ui.theme.OnAccentDark
import com.venomcoeg.dsignal.ui.theme.SignalGreen
import com.venomcoeg.dsignal.ui.theme.TextPrimary
import com.venomcoeg.dsignal.ui.theme.TextSecondary
import com.venomcoeg.dsignal.ui.theme.TrackDark
import com.venomcoeg.dsignal.ui.theme.WarnAmber

/**
 * Modern in-app "Info Telepon" screen.
 *
 * The system RadioInfo / `*#*#4636#*#*` screen is owned by the OS and cannot be
 * re-themed, so dSignal renders its own Dark Cyber-Tech version here using only
 * public SDK data. The hidden system network-mode screen remains one tap away
 * via [onOpenSystemNetworkInfo].
 */
@Composable
fun PhoneInfoScreen(
    sims: List<SimSlot>,
    selectedSubId: Int,
    info: PhoneInfoData,
    onSelectSim: (Int) -> Unit,
    onBack: () -> Unit,
    onOpenSystemNetworkInfo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    // READ_PHONE_NUMBERS is a separate runtime grant on Android 11+; the MSISDN
    // field simply shows N/A until the user chooses to grant it.
    var numberPermissionTick by remember { mutableIntStateOf(0) }
    val numberPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        numberPermissionTick++
    }
    val hasNumberPermission = remember(numberPermissionTick) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_NUMBERS,
        ) == PackageManager.PERMISSION_GRANTED
    }
    val canRequestNumberPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
        !hasNumberPermission &&
        info.phoneNumber.isNullOrBlank()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BackgroundDark)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PhoneTopBar(onBack = onBack)

        SimSelector(
            sims = sims,
            selectedSubId = selectedSubId,
            onSelectSim = onSelectSim,
        )

        PhoneSectionCard(title = "Identitas & Jaringan", icon = Icons.Rounded.CellTower) {
            PhoneTextRow(label = "Operator", value = info.operatorName)
            PlmnRow(info = info)
            RoamingRow(isRoaming = info.isRoaming)
            DataStateRow(code = info.dataStateCode, label = info.dataState)
            PhoneTextRow(
                label = "Jenis Jaringan Data",
                value = info.dataNetworkType,
                valueColor = AccentCyan,
            )
            PhoneTextRow(label = "Jenis Jaringan Suara", value = info.voiceNetworkType)
            SignalRow(info = info)
        }

        PhoneSectionCard(title = "Nomor & Langganan", icon = Icons.Rounded.SimCard) {
            PhoneNumberRow(
                number = info.phoneNumber,
                showGrant = canRequestNumberPermission,
                onGrant = {
                    numberPermissionLauncher.launch(Manifest.permission.READ_PHONE_NUMBERS)
                },
            )
            PhoneTextRow(label = "SubId Aktif", value = info.selectedSubId?.toString())
            PhoneTextRow(
                label = "SubId Data Default",
                value = info.defaultDataSubId?.toString(),
            )
        }

        SystemNetworkButton(onClick = onOpenSystemNetworkInfo)

        Spacer(modifier = Modifier.height(2.dp))
    }
}

// ---------------------------------------------------------------- top bar

@Composable
private fun PhoneTopBar(onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(CardDark)
                .border(1.dp, BorderDark, RoundedCornerShape(12.dp))
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Kembali",
                tint = AccentCyan,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Info Telepon",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "Identitas radio, SIM & langganan",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                softWrap = false,
            )
        }
        Icon(
            imageVector = Icons.Rounded.PhoneAndroid,
            contentDescription = null,
            tint = AccentCyan,
            modifier = Modifier.size(26.dp),
        )
    }
}

// ---------------------------------------------------------------- SIM chips

@Composable
private fun SimSelector(
    sims: List<SimSlot>,
    selectedSubId: Int,
    onSelectSim: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Slot SIM",
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (sims.isEmpty()) {
                SimChip(
                    text = "SIM tidak terdeteksi",
                    selected = false,
                    onClick = null,
                    modifier = Modifier.weight(1f),
                )
            } else {
                val effectiveSelected = selectedSubId
                    .takeIf { id -> sims.any { it.subId == id } }
                    ?: sims.firstOrNull()?.subId
                sims.forEach { sim ->
                    SimChip(
                        text = "SIM ${sim.slotIndex + 1}",
                        selected = sim.subId == effectiveSelected,
                        onClick = { onSelectSim(sim.subId) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** Pill chip matching the SIM selector on the dashboard header. */
@Composable
private fun SimChip(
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
    if (onClick != null) {
        chipModifier = chipModifier.clickable(onClick = onClick)
    }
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

// ---------------------------------------------------------------- cards / rows

@Composable
private fun PhoneSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassCard {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = AccentCyan,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = BorderDark)
            Spacer(modifier = Modifier.height(12.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(11.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun PhoneTextRow(
    label: String,
    value: String?,
    valueColor: Color = TextPrimary,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value?.takeIf { it.isNotBlank() } ?: "N/A",
            style = MaterialTheme.typography.labelMedium,
            color = if (value.isNullOrBlank()) TextSecondary else valueColor,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.35f),
        )
    }
}

@Composable
private fun PhonePillRow(label: String, text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            modifier = Modifier.weight(1f),
        )
        Pill(
            text = text,
            foreground = color,
            background = color.copy(alpha = 0.14f),
        )
    }
}

@Composable
private fun PlmnRow(info: PhoneInfoData) {
    val hasMccMnc = !info.mcc.isNullOrBlank() && !info.mnc.isNullOrBlank()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "MCC/MNC (PLMN)",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            modifier = Modifier.weight(1f),
        )
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = if (hasMccMnc) "${info.mcc} / ${info.mnc}" else "N/A",
                style = MaterialTheme.typography.labelMedium,
                color = if (hasMccMnc) TextPrimary else TextSecondary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = "PLMN ${info.plmn ?: "--"}",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun RoamingRow(isRoaming: Boolean?) {
    when (isRoaming) {
        true -> PhonePillRow(label = "Status Roaming", text = "Roaming", color = WarnAmber)
        false -> PhonePillRow(label = "Status Roaming", text = "Domestik", color = SignalGreen)
        null -> PhonePillRow(label = "Status Roaming", text = "N/A", color = TextSecondary)
    }
}

@Composable
private fun DataStateRow(code: Int?, label: String?) {
    // TelephonyManager DATA_*: 0 disconnected, 1 connecting, 2 connected, 3 suspended.
    val tone = when (code) {
        2 -> SignalGreen
        1, 3 -> WarnAmber
        0 -> BadRed
        else -> TextSecondary
    }
    PhonePillRow(
        label = "Status Layanan Data",
        text = label ?: "N/A",
        color = if (label == null) TextSecondary else tone,
    )
}

@Composable
private fun SignalRow(info: PhoneInfoData) {
    val (text, color) = signalStatus(info)
    PhonePillRow(label = "Status Sinyal", text = text, color = color)
}

private fun signalStatus(info: PhoneInfoData): Pair<String, Color> {
    val level = info.signalLevel
    val dbm = info.signalDbm
    val word = when {
        level == null || level <= 0 -> "Tidak Ada Sinyal"
        level >= 4 -> "Sangat Baik"
        level == 3 -> "Baik"
        level == 2 -> "Cukup"
        else -> "Lemah"
    }
    val color = when {
        level == null || level <= 0 -> TextSecondary
        level >= 4 -> SignalGreen
        level == 3 -> AccentCyan
        level == 2 -> WarnAmber
        else -> BadRed
    }
    val text = if (dbm != null) "$word · $dbm dBm" else word
    return text to color
}

@Composable
private fun PhoneNumberRow(
    number: String?,
    showGrant: Boolean,
    onGrant: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "Nomor Telepon",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            modifier = Modifier.weight(1f),
        )
        if (!number.isNullOrBlank()) {
            Text(
                text = number,
                style = MaterialTheme.typography.labelMedium,
                color = SignalGreen,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1.35f),
            )
        } else {
            Row(
                modifier = Modifier.weight(1.35f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                Text(
                    text = "N/A",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                )
                if (showGrant) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(AccentCyan.copy(alpha = 0.16f))
                            .clickable(onClick = onGrant)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = "Izinkan",
                            color = AccentCyan,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- system action

@Composable
private fun SystemNetworkButton(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp),
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = AccentCyan,
            contentColor = OnAccentDark,
        ),
    ) {
        Icon(
            imageVector = Icons.Rounded.Dialpad,
            contentDescription = null,
            modifier = Modifier.size(19.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "Buka Mode Jaringan Sistem (4636)",
            style = MaterialTheme.typography.labelLarge,
            fontSize = 13.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
    Spacer(modifier = Modifier.height(2.dp))
    Text(
        text = "Membuka layar RadioInfo / pengaturan jaringan bawaan Android untuk mengubah " +
            "preferred network (LTE / NR / GSM).",
        style = MaterialTheme.typography.bodySmall,
        color = TextSecondary,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}
