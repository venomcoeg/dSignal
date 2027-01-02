package com.venomcoeg.dsignal.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.NetworkPing
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.venomcoeg.dsignal.data.ModemSignalFetcher
import com.venomcoeg.dsignal.data.ModemWebIngestResult
import com.venomcoeg.dsignal.data.PingMonitor
import com.venomcoeg.dsignal.model.MetricKind
import com.venomcoeg.dsignal.model.ModemBrand
import com.venomcoeg.dsignal.model.ModemConnStatus
import com.venomcoeg.dsignal.model.ModemState
import com.venomcoeg.dsignal.model.SpeedTestState
import com.venomcoeg.dsignal.model.TrafficState
import com.venomcoeg.dsignal.model.WifiInfo
import com.venomcoeg.dsignal.ui.components.GlassCard
import com.venomcoeg.dsignal.ui.components.InfoTile
import com.venomcoeg.dsignal.ui.components.Pill
import com.venomcoeg.dsignal.ui.components.SignalBars
import com.venomcoeg.dsignal.ui.components.formatMetricValue
import com.venomcoeg.dsignal.ui.theme.AccentCyan
import com.venomcoeg.dsignal.ui.theme.EnbBlue
import com.venomcoeg.dsignal.ui.theme.PciAmber
import com.venomcoeg.dsignal.ui.theme.SignalGreen
import com.venomcoeg.dsignal.ui.theme.TacCyan
import com.venomcoeg.dsignal.ui.theme.TextPrimary
import com.venomcoeg.dsignal.ui.theme.TextSecondary
import com.venomcoeg.dsignal.ui.theme.TrackDark
import com.venomcoeg.dsignal.ui.theme.WifiBlue
import com.venomcoeg.dsignal.ui.components.qualityColor
import com.venomcoeg.dsignal.ui.theme.AccentCyan
import com.venomcoeg.dsignal.ui.theme.BadRed
import com.venomcoeg.dsignal.ui.theme.BorderDark
import com.venomcoeg.dsignal.ui.theme.CardDark
import com.venomcoeg.dsignal.ui.theme.OnAccentDark
import com.venomcoeg.dsignal.ui.theme.SignalGreen
import com.venomcoeg.dsignal.ui.theme.TextPrimary
import com.venomcoeg.dsignal.ui.theme.TextSecondary
import com.venomcoeg.dsignal.ui.theme.TrackDark
import com.venomcoeg.dsignal.ui.theme.WarnAmber
import com.venomcoeg.dsignal.ui.theme.WifiBlue

/**
 * Tab 1 — "Modem": modem -> BTS pointing view. Handles gateway IP entry + brand
 * detection, the optional local ZTE admin login, the modem's own radio metrics and
 * the secondary HP -> modem Wi-Fi link, followed by the shared speed section.
 */
@Composable
fun ModemTab(
    modem: ModemState,
    wifi: WifiInfo?,
    traffic: TrafficState,
    speedTest: SpeedTestState,
    onSpeedTest: () -> Unit,
    onStopSpeedTest: () -> Unit,
    onDetect: (String) -> Unit,
    onLogin: (String, String) -> Unit,
    onClearPassword: () -> Unit,
    onConsumeLoginEvent: () -> Unit,
    onSyncWebCookies: (String?) -> Unit,
    onIngestWebRead: (
        ip: String,
        cookieHeader: String?,
        signalJson: String?,
        pageText: String?,
    ) -> ModemWebIngestResult,
    modifier: Modifier = Modifier,
) {
    // Empty on first launch: only a user-saved / manually detected IP pre-fills
    // the field; 192.168.0.1 is shown purely as an auto-hiding placeholder.
    var ipDraft by remember {
        mutableStateOf(modem.savedIp ?: "")
    }
    LaunchedEffect(modem.savedIp) {
        val saved = modem.savedIp
        if (!saved.isNullOrBlank()) ipDraft = saved
    }

    var showLogin by remember { mutableStateOf(false) }
    var loginError by remember { mutableStateOf<String?>(null) }
    var showWebBrowser by remember { mutableStateOf(false) }

    // IP handed to the WebView sheet: the live draft wins, then the active/saved
    // gateway, with the MC8501 default as the final fallback.
    val browserIp = ipDraft.ifBlank {
        modem.activeIp ?: modem.savedIp ?: modem.gatewayIp ?: "192.168.0.1"
    }

    LaunchedEffect(modem.loginEvent?.id) {
        val event = modem.loginEvent
        if (event != null) {
            if (event.success) {
                showLogin = false
                loginError = null
            } else {
                loginError = event.message ?: "Login modem gagal."
            }
            onConsumeLoginEvent()
        }
    }

    Box(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ModemControlCard(
                ip = ipDraft,
                onIpChange = { ipDraft = it },
                modem = modem,
                onDetect = { onDetect(ipDraft) },
                onLoginClick = { showLogin = true },
                onBrowserLogin = { showWebBrowser = true },
            )

            // ------------------------------------------------- Auto Ping Card
            ModemPingCard(modem = modem)

            ModemHeroCard(modem = modem)
            ModemMetricGrid(modem = modem)
            ModemLocalWifi(wifi = wifi, modem = modem)

            SpeedMonitorSection(
                traffic = traffic,
                speedTest = speedTest,
                onSpeedTest = onSpeedTest,
                onStopSpeedTest = onStopSpeedTest,
            )
        }

        // Start / stop ping polling together with this composable's lifetime.
        DisposableEffect(Unit) {
            PingMonitor.start()
            onDispose {
                PingMonitor.stop()
            }
        }

        if (showLogin) {
            ModemLoginDialog(
                gatewayIp = ipDraft.ifBlank { modem.activeIp ?: modem.gatewayIp ?: "192.168.0.1" },
                isLoading = modem.isLoggingIn,
                error = loginError,
                debugInfo = modem.lastHttpInfo,
                onDismiss = {
                    showLogin = false
                    loginError = null
                },
                onSubmit = { password -> onLogin(ipDraft, password) },
                onClear = {
                    onClearPassword()
                    loginError = null
                },
                onBrowserLogin = { showWebBrowser = true },
            )
        }

        // Integrated WebView fallback: real Chromium session for the ZTE 307/LD
        // flow, cookies + BTS metrics are synced straight back into the fetcher.
        if (showWebBrowser) {
            ModemWebAuthSheet(
                initialIp = browserIp,
                onDismiss = { showWebBrowser = false },
                onSyncCookies = onSyncWebCookies,
                onIngest = onIngestWebRead,
            )
        }
    }
}

// ---------------------------------------------------------------- control card

@Composable
private fun ModemControlCard(
    ip: String,
    onIpChange: (String) -> Unit,
    modem: ModemState,
    onDetect: () -> Unit,
    onLoginClick: () -> Unit,
    onBrowserLogin: () -> Unit,
) {
    // TextFieldValue lets us select the whole IP on focus so typing replaces it.
    var fieldValue by remember { mutableStateOf(TextFieldValue(ip)) }
    var wasFocused by remember { mutableStateOf(false) }
    LaunchedEffect(ip) {
        if (ip != fieldValue.text) {
            fieldValue = fieldValue.copy(
                text = ip,
                selection = TextRange(ip.length),
            )
        }
    }
    val loggedIn = modem.status == ModemConnStatus.LOGGED_IN
    val loginFailed = modem.loginFailed && !loggedIn
    val loginBorder = when {
        loggedIn -> SignalGreen
        loginFailed -> BadRed
        else -> AccentCyan.copy(alpha = 0.55f)
    }
    val loginContainer = when {
        loggedIn -> SignalGreen.copy(alpha = 0.16f)
        loginFailed -> BadRed.copy(alpha = 0.16f)
        else -> Color.Transparent
    }
    val loginContent = when {
        loggedIn -> SignalGreen
        loginFailed -> BadRed
        else -> TextPrimary
    }
    val brandBadge: Pair<String, Color>? = when {
        modem.brand == ModemBrand.ZTE -> "ZTE" to AccentCyan
        modem.brand == ModemBrand.HUAWEI -> "HUAWEI" to BadRed
        modem.brand == ModemBrand.WIFI_ONLY -> null
        !modem.brandName.isNullOrBlank() -> modem.brandName to SignalGreen
        else -> null
    }

    GlassCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Row 1: full-width IP input with the auto brand badge inside leadingIcon.
            Text(
                text = "Input IP Modem",
                style = MaterialTheme.typography.labelSmall,
                color = AccentCyan.copy(alpha = 0.7f),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            OutlinedTextField(
                value = fieldValue,
                onValueChange = {
                    fieldValue = it
                    onIpChange(it.text)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { state ->
                        if (state.isFocused && !wasFocused) {
                            fieldValue = fieldValue.copy(
                                selection = TextRange(0, fieldValue.text.length),
                            )
                        }
                        wasFocused = state.isFocused
                    },
                singleLine = true,
                // Dim example stays visible while empty so the format is clear.
                placeholder = if (fieldValue.text.isEmpty()) {
                    {
                        Text(
                            text = "Contoh: 192.168.0.1",
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                } else {
                    null
                },
                trailingIcon = if (fieldValue.text.isNotEmpty()) {
                    {
                        IconButton(
                            onClick = {
                                fieldValue = TextFieldValue("")
                                onIpChange("")
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Hapus IP",
                                tint = TextSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                } else {
                    null
                },
                leadingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(modifier = Modifier.width(10.dp))
                        if (brandBadge != null) {
                            ModemBrandChip(label = brandBadge.first, accent = brandBadge.second)
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Icon(
                            imageVector = Icons.Rounded.Wifi,
                            contentDescription = null,
                            tint = AccentCyan,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    // Neon cyan: decisive on focus, soft alpha glow when idle.
                    focusedBorderColor = AccentCyan,
                    unfocusedBorderColor = AccentCyan.copy(alpha = 0.35f),
                    focusedPlaceholderColor = TextSecondary.copy(alpha = 0.6f),
                    unfocusedPlaceholderColor = TextSecondary.copy(alpha = 0.5f),
                    cursorColor = AccentCyan,
                    focusedContainerColor = AccentCyan.copy(alpha = 0.08f),
                    unfocusedContainerColor = AccentCyan.copy(alpha = 0.035f),
                ),
            )

            // Row 2: two equal-width, equal-height buttons (Deteksi | Login).
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onDetect,
                    enabled = !modem.isDetecting,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentCyan,
                        contentColor = OnAccentDark,
                        disabledContainerColor = TrackDark,
                        disabledContentColor = TextSecondary,
                    ),
                ) {
                    if (modem.isDetecting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = OnAccentDark,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (modem.isDetecting) "..." else "Deteksi",
                        style = MaterialTheme.typography.labelLarge,
                        fontSize = 12.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                OutlinedButton(
                    onClick = onLoginClick,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(width = 1.dp, color = loginBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = loginContainer,
                        contentColor = loginContent,
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) {
                    when {
                        modem.isLoggingIn -> CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = AccentCyan,
                            strokeWidth = 2.dp,
                        )
                        loggedIn -> Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = SignalGreen,
                            modifier = Modifier.size(16.dp),
                        )
                        loginFailed -> Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = BadRed,
                            modifier = Modifier.size(16.dp),
                        )
                        else -> Icon(
                            imageVector = Icons.Rounded.VpnKey,
                            contentDescription = null,
                            tint = AccentCyan,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when {
                            modem.isLoggingIn -> "Proses..."
                            loggedIn -> "Sukses"
                            loginFailed -> "Gagal"
                            else -> "Login"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontSize = 12.sp,
                        color = loginContent,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Direct-login failure path: the compact HTTP/debug line followed by
            // the integrated WebView fallback action (ZTE 307 / LD challenge).
            if (loginFailed) {
                if (!modem.lastHttpInfo.isNullOrBlank()) {
                    Text(
                        text = modem.lastHttpInfo,
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentCyan.copy(alpha = 0.85f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BrowserLoginAction(onClick = onBrowserLogin)
            }
        }
    }
}

/** Compact "Login via Browser" entry shared by the control card and login dialog. */
@Composable
private fun BrowserLoginAction(onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(width = 1.dp, color = AccentCyan.copy(alpha = 0.45f)),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = AccentCyan.copy(alpha = 0.08f),
            contentColor = AccentCyan,
        ),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Language,
            contentDescription = null,
            tint = AccentCyan,
            modifier = Modifier.size(15.dp),
        )
        Spacer(modifier = Modifier.width(7.dp))
        Text(
            text = "Login via Browser",
            style = MaterialTheme.typography.labelMedium,
            fontSize = 12.sp,
            color = AccentCyan,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ModemBrandChip(label: String, accent: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(accent.copy(alpha = 0.16f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            text = label,
            color = accent,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ---------------------------------------------------------------- hero BTS

private data class ModemQuality(val label: String, val color: Color, val level: Int)

/** Pointing-oriented modem signal scale requested for the modem -> BTS number. */
private fun modemQuality(dbm: Int?): ModemQuality = when {
    dbm == null -> ModemQuality("N/A", TextSecondary, 0)
    dbm >= -85 -> ModemQuality("Excellent", SignalGreen, 5)
    dbm >= -95 -> ModemQuality("Good", AccentCyan, 4)
    dbm >= -105 -> ModemQuality("Fair", WarnAmber, 3)
    else -> ModemQuality("Weak", BadRed, 1)
}

@Composable
private fun ModemHeroCard(modem: ModemState) {
    val quality = modemQuality(modem.signalDbm)
    val barLevel = (modem.signalBar ?: quality.level).coerceIn(0, 5)

    GlassCard {
        Column(modifier = Modifier.padding(16.dp)) {
            // Baris 1: ikon bar sinyal + angka dBm (kiri) | badge Excellent + 5G NR (kanan, rata kanan)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    SignalBars(level = barLevel, barColor = quality.color)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = modem.signalDbm?.toString() ?: "--",
                        style = MaterialTheme.typography.headlineLarge,
                        color = modem.signalDbm?.let { quality.color } ?: TextSecondary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "dBm",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        modifier = Modifier.padding(bottom = 5.dp),
                        maxLines = 1,
                        softWrap = false,
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Pill(
                        text = quality.label,
                        foreground = quality.color,
                        background = quality.color.copy(alpha = 0.14f),
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = modem.networkType ?: "Jaringan --",
                        style = MaterialTheme.typography.titleSmall,
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Baris 2: BTS • MyRepublic (kiri)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ModemBtsBadge(provider = modem.operator)
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = BorderDark)
            Spacer(modifier = Modifier.height(14.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoTile(label = "Cell ID", value = modem.displayCellId, weight = 1.35f, valueColor = AccentCyan)
                InfoTile(label = "PCI", value = modem.displayPci, weight = 0.7f, valueColor = PciAmber)
                InfoTile(label = "Band", value = modem.displayBand, weight = 0.85f, valueColor = SignalGreen)
                InfoTile(label = "eNB/gNB", value = modem.enodebId, weight = 1.1f, valueColor = EnbBlue)
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val netType = modem.networkType ?: ""
                val is5G = netType.uppercase().contains("5G")
                Pill(
                    text = "${if (is5G) "NR-ARFCN" else "EARFCN"} ${modem.displayEarfcn ?: "-"}",
                    foreground = TextSecondary,
                    background = TrackDark,
                )
                Pill(
                    text = "TAC ${modem.tac ?: "-"}",
                    foreground = TacCyan,
                    background = TrackDark,
                )
            }
        }
    }
}

@Composable
private fun ModemBtsBadge(provider: String?) {
    val text = "BTS • ${provider?.takeIf { it.isNotBlank() } ?: "-"}"
    Box(
        modifier = Modifier
            // Tidak ada batasan lebar maksimum agar nama operator panjang
            // (mis. "MyRepublic") tidak terpotong di sisi kanan.
            .fillMaxWidth()
            .clip(RoundedCornerShape(999.dp))
            .background(AccentCyan.copy(alpha = 0.14f))
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            color = AccentCyan,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ---------------------------------------------------------------- metric grid

@Composable
private fun ModemMetricGrid(modem: ModemState) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ModemMetricCard(MetricKind.RSRP, modem.rsrp, Modifier.weight(1f))
            ModemMetricCard(MetricKind.RSRQ, modem.rsrq, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ModemMetricCard(MetricKind.SINR, modem.sinr, Modifier.weight(1f))
            ModemMetricCard(MetricKind.RSSI, modem.rssi, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ModemMetricCard(
    kind: MetricKind,
    value: Float?,
    modifier: Modifier = Modifier,
) {
    val quality = kind.quality(value)
    val color = qualityColor(quality)
    val display = value?.let { formatMetricValue(kind, it) } ?: "-"

    GlassCard(modifier = modifier) {
        Column(modifier = Modifier.padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = kind.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    softWrap = false,
                )
                Text(
                    text = quality.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = color,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = display,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (value == null) TextSecondary else TextPrimary,
                    maxLines = 1,
                    softWrap = false,
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = kind.unit,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    modifier = Modifier.padding(bottom = 4.dp),
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { kind.percent(value) / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = color,
                trackColor = TrackDark,
            )
        }
    }
}

// ------------------------------------------------- local Wi-Fi (HP -> modem)

@Composable
private fun ModemLocalWifi(wifi: WifiInfo?, modem: ModemState) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (wifi != null) {
            WifiInfoCard(wifi = wifi)
        } else {
            GlassCard {
                Text(
                    text = "Wi-Fi lokal HP tidak terbaca. Aktifkan Wi-Fi dan sambungkan ke jaringan modem.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    modifier = Modifier.padding(14.dp),
                )
            }
        }

        val hint = when {
            modem.brand == ModemBrand.WIFI_ONLY ->
                "Hubungkan ke Wi-Fi modem (mis. 192.168.0.1) untuk membaca sinyal BTS asli."

            modem.brand == ModemBrand.HUAWEI ->
                modem.message ?: "Adapter Huawei dasar: login ke modem untuk data BTS lengkap."

            modem.brand == ModemBrand.ZTE && modem.signalDbm == null ->
                "Data BTS belum terbaca — coba Login Modem atau tekan Deteksi."

            else -> null
        }
        if (hint != null) ModemHintCard(hint)
    }
}

@Composable
private fun ModemHintCard(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(AccentCyan.copy(alpha = 0.08f))
            .border(1.dp, AccentCyan.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .padding(13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = TextPrimary.copy(alpha = 0.9f),
        )
    }
}

// ---------------------------------------------------------------- Auto Ping Card

@Composable
private fun ModemPingCard(modem: ModemState) {
    val ping by PingMonitor.state.collectAsStateWithLifecycle()

    GlassCard {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "Ping",
                        style = MaterialTheme.typography.titleMedium,
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Text(
                        text = "Auto (${ping.host})",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = ping.label,
                        style = MaterialTheme.typography.headlineMedium,
                        color = ping.color,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Text(
                        text = ping.badgeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = ping.color,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- login dialog

@Composable
private fun ModemLoginDialog(
    gatewayIp: String,
    isLoading: Boolean,
    error: String?,
    debugInfo: String? = null,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
    onClear: () -> Unit,
    onBrowserLogin: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(CardDark)
                .border(1.dp, AccentCyan.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.VpnKey,
                    contentDescription = null,
                    tint = AccentCyan,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Login Modem ZTE",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                )
            }

            Text(
                text = "Gateway $gatewayIp · password admin hanya disimpan di perangkat ini dan " +
                    "hanya dikirim ke jaringan lokal.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Password admin modem", maxLines = 1, softWrap = false) },
                visualTransformation = if (passwordVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            imageVector = if (passwordVisible) {
                                Icons.Rounded.VisibilityOff
                            } else {
                                Icons.Rounded.Visibility
                            },
                            contentDescription = if (passwordVisible) "Sembunyikan" else "Tampilkan",
                            tint = TextSecondary,
                        )
                    }
                },
            )

            if (!error.isNullOrBlank()) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = BadRed,
                    maxLines = 2,
                )
            }

            // Compact temporary debug line for ZTE MC8501 firmware tracing.
            if (!debugInfo.isNullOrBlank()) {
                Text(
                    text = debugInfo,
                    style = MaterialTheme.typography.labelSmall,
                    color = AccentCyan.copy(alpha = 0.85f),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // WebView fallback: opens the real modem web UI so the ZTE 307/LD
            // flow can be completed exactly like in Chrome.
            BrowserLoginAction(onClick = onBrowserLogin)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onClear,
                    enabled = !isLoading,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = BadRed,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Hapus",
                        color = BadRed,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false,
                    )
                }

                Button(
                    onClick = { if (password.isNotBlank()) onSubmit(password) },
                    enabled = !isLoading && password.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentCyan,
                        contentColor = OnAccentDark,
                        disabledContainerColor = TrackDark,
                        disabledContentColor = TextSecondary,
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = OnAccentDark,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(
                            text = "Login",
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}
