package com.venomcoeg.dsignal.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.venomcoeg.dsignal.ui.components.GlassCard
import com.venomcoeg.dsignal.ui.theme.AccentCyan
import com.venomcoeg.dsignal.ui.theme.BackgroundDark
import com.venomcoeg.dsignal.ui.theme.OnAccentDark
import com.venomcoeg.dsignal.ui.theme.SignalGreen
import com.venomcoeg.dsignal.ui.theme.TextPrimary
import com.venomcoeg.dsignal.ui.theme.TextSecondary
import com.venomcoeg.dsignal.ui.theme.WarnAmber
import com.venomcoeg.dsignal.ui.theme.WifiBlue

private val REQUIRED_PERMISSIONS = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.READ_PHONE_STATE,
    Manifest.permission.POST_NOTIFICATIONS,
    Manifest.permission.ACCESS_WIFI_STATE,
)

/** Root composable: permission gate first, single dashboard screen afterwards. */
@Composable
fun AppRoot() {
    val context = LocalContext.current
    val viewModel: DashboardViewModel = viewModel()

    val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
    val traffic by viewModel.traffic.collectAsStateWithLifecycle()
    val speedTest by viewModel.speedTest.collectAsStateWithLifecycle()
    val meterRunning by viewModel.speedMeterRunning.collectAsStateWithLifecycle()
    val phoneInfo by viewModel.phoneInfo.collectAsStateWithLifecycle()
    val modem by viewModel.modem.collectAsStateWithLifecycle()

    var permissionEpoch by remember { mutableIntStateOf(0) }
    var autoRequested by remember { mutableStateOf(false) }
    var showPhoneInfo by remember { mutableStateOf(false) }

    // System back returns from the in-app Phone Info screen to the dashboard.
    BackHandler(enabled = showPhoneInfo) { showPhoneInfo = false }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permissionEpoch++
    }

    val allGranted = remember(permissionEpoch) {
        REQUIRED_PERMISSIONS.all { permission ->
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        }
    }

    LaunchedEffect(allGranted) {
        if (!allGranted && !autoRequested) {
            autoRequested = true
            permissionLauncher.launch(REQUIRED_PERMISSIONS)
        }
    }

    androidx.compose.material3.Surface(
        modifier = Modifier.fillMaxSize(),
        color = BackgroundDark,
    ) {
        if (!allGranted) {
            PermissionGate(onRequest = { permissionLauncher.launch(REQUIRED_PERMISSIONS) })
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                if (showPhoneInfo) {
                    PhoneInfoScreen(
                        sims = snapshot.sims,
                        selectedSubId = snapshot.selectedSubId,
                        info = phoneInfo,
                        onSelectSim = viewModel::selectSim,
                        onBack = { showPhoneInfo = false },
                        onOpenSystemNetworkInfo = { viewModel.openNetworkInfo(context) },
                    )
                } else {
                    DashboardScreen(
                        snapshot = snapshot,
                        traffic = traffic,
                        speedTest = speedTest,
                        meterRunning = meterRunning,
                        modem = modem,
                        onToggleMeter = viewModel::setSpeedMeterEnabled,
                        onSelectSim = viewModel::selectSim,
                        onRefresh = viewModel::refresh,
                        onSpeedTest = viewModel::runSpeedTest,
                        onStopSpeedTest = viewModel::stopSpeedTest,
                        onDetectModem = viewModel::detectModem,
                        onLoginModem = viewModel::loginModem,
                        onClearModemPassword = viewModel::clearModemPassword,
                        onConsumeModemLoginEvent = viewModel::consumeModemLoginEvent,
                        onSyncModemWebCookies = viewModel::syncModemWebCookies,
                        onIngestModemWebRead = viewModel::ingestModemWebRead,
                        onOpenPhoneInfo = { showPhoneInfo = true },
                        onOpenLocationSettings = { viewModel.openLocationSettings(context) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionGate(onRequest: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .background(AccentCyan.copy(alpha = 0.12f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.CellTower,
                contentDescription = null,
                tint = AccentCyan,
                modifier = Modifier.size(40.dp),
            )
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = "dSignal",
            style = MaterialTheme.typography.headlineMedium,
            color = TextPrimary,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Monitor operator, BTS, dan kecepatan jaringan tanpa root",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(24.dp))

        GlassCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                PermissionRow(
                    icon = Icons.Rounded.LocationOn,
                    tint = SignalGreen,
                    title = "Lokasi",
                    description = "Wajib untuk membaca Cell ID / BTS dan kekuatan sinyal",
                )
                PermissionRow(
                    icon = Icons.Rounded.SignalCellularAlt,
                    tint = AccentCyan,
                    title = "Telephony",
                    description = "Operator, MCC/MNC, tipe jaringan, dan pilihan SIM ganda",
                )
                PermissionRow(
                    icon = Icons.Rounded.Notifications,
                    tint = WarnAmber,
                    title = "Notifikasi",
                    description = "Menampilkan speed meter di sebelah jam status bar",
                )
                PermissionRow(
                    icon = Icons.Rounded.Wifi,
                    tint = WifiBlue,
                    title = "WiFi",
                    description = "Membaca SSID, RSSI, channel, dan kecepatan router",
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = onRequest,
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = ButtonDefaults.buttonColors(
                containerColor = AccentCyan,
                contentColor = OnAccentDark,
            ),
        ) {
            Text(text = "Berikan Izin", style = MaterialTheme.typography.labelLarge)
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Setelah izin diberikan, aktifkan Lokasi (GPS) agar data sel BTS dapat dibaca.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PermissionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    title: String,
    description: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(tint.copy(alpha = 0.14f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
        }
    }
}
