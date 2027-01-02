<img src="dSignal-logo.png" alt="dSignal gradient logo" width="96" align="right" />

# dSignal

Native Android signal & network dashboard — **Kotlin + Jetpack Compose (Material 3)** with a
dark cyber-tech theme. Package: `com.venomcoeg.dsignal`. Min SDK 26, target/compile SDK 35.

<table>
  <tr>
    <td><b>Tab Modem (5G NR / ZTE MC8501)</b></td>
    <td><b>Tab Seluler</b></td>
    <td><b>Speedtest v1.0.6</b></td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/modem-5g-v105.png" width="300" alt="dSignal Modem Tab"></td>
    <td><img src="docs/screenshots/seluler-live.png" width="300" alt="dSignal Seluler Tab"></td>
    <td><img src="docs/screenshots/speedtest-v106.png" width="300" alt="dSignal Speedtest Gauge"></td>
  </tr>
</table>

## Features

- **Active WiFi detection** — when WiFi is the data transport, the dashboard shows the connected
  **SSID**, signal strength in **dBm** with quality pill, **band (5 GHz / 2.4 GHz)**, channel
  (**Ch**), and negotiated **link speed (Mbps)**.
- **Operator & BTS detection (non-root)** — `TelephonyManager` + `SubscriptionManager`
  (dual SIM selectable): operator name, MCC+MNC, network type (2G / 3G / 4G / 4G+ / 5G) and the
  serving cell from `getAllCellInfo()`: Cell ID (CI / eNB / NCI), TAC / LAC, PCI, EARFCN / NR-ARFCN
  with automatic **LTE/NR band** and **frequency (MHz)** conversion.
- **Real-time metrics** — RSSI, RSRP, RSRQ, SINR updated every 1.2 s in a 2x2 metric grid with
  adaptive colour progress bars (green = excellent → red = bad) plus an animated signal bar and
  the hero dBm value.
- **Speed meter in the status bar** — `SpeedMonitorService` foreground service
  (`foregroundServiceType="specialUse"`) samples `TrafficStats` every second, renders the compact
  download speed into a monochrome bitmap used as the notification `smallIcon`, and keeps
  `DL | UL` plus session totals in the persistent notification. Toggle it from the header switch.
- **Live traffic & Cloud speed test** — live DL/UL (Mbps and KB/s), session totals (D / U / T)
  and duration, plus a **Quick Speed Test** against the public Cloudflare speed endpoint with
  progress reporting and DL/UL results.
- **Speedtest** — curved **Speedometer Gauge** in a Speedtest.net-inspired dark neon cyber-tech
  style with smooth needle animation. Powered by a multi-connection engine (4 parallel
  connections), **1.5 s warm-up**, **6.5 s active measurement**, **64 KB buffers**, and
  **150 ms EMA smoothing** for accurate, lag-free results. Includes a **Stop / Batal** button
  to cancel a running test immediately, and keeps the final Download / Upload results visible
  below the gauge.
- **Dual SIM** — selectable SIM/subscription chips with active-data indicator and
  *Seluler Standby (data lewat WiFi)* status when WiFi carries the data connection.
- **Modern in-app Info Telepon** — the *Mode Jaringan* action opens a Dark Cyber-Tech
  `PhoneInfoScreen` (same theme as the dashboard) with a SIM 1 / SIM 2 selector, an
  **Identitas & Jaringan** card (operator, MCC/MNC/PLMN, roaming, data service state,
  data & voice network type, signal status) and a **Nomor & Langganan** card (phone
  number when provisioned, active SubId, default-data SubId). Every value degrades to
  `N/A` / `-` when the OS or carrier withholds it. A cyan
  **Buka Mode Jaringan Sistem (4636)** button still launches the hidden
  `com.android.phone.settings.RadioInfo` screen (falling back to the `*#*#4636#*#*`
  dialer code) so changing the preferred network keeps working.
- **Quick actions** — *Refresh BTS* and *Mode Jaringan* (opens the in-app Phone Info
  screen, which in turn opens the system RadioInfo / 4636 network settings).

## Modem Tab — ZTE MC8501 (OpenWrt ubus)

- **Auto ping widget** — real-time ping to **8.8.8.8** (fallback **1.1.1.1**) updated every
  3 seconds with colour-coded quality badge (green < 50 ms, yellow 50–120 ms, red > 120 ms /
  offline). No input field required; runs automatically while the Modem tab is open.
- **OpenWrt JSON-RPC ubus** — reads `zte_nwinfo_api` / `nwinfo_get_netinfo` directly from the
  ZTE MC8501 router via POST `http://192.168.0.1/ubus/?t=<ts>` with `webtoken` session cookie,
  including public-session fallback (`0000...0000`) when the cookie is not yet available.
- **Automatic eNB/gNB ID** — when the modem does not report eNB/gNB directly, it is derived
  from Cell ID (`CellID shr 8` on LTE, `CellID shr 14` on 5G NR) and shown in the **eNB/gNB**
  tile so it never stays `--`.
- **NR-ARFCN label** — the channel tile dynamically shows **EARFCN** on 4G / **NR-ARFCN** on 5G
  networks.
- **Operator name normalization** — fixes truncated `"MyRepubli"` → full `"MyRepublic"`; alignment
  fixes keep **dBm**, **Excellent**, **5G NR**, and **BTS • MyRepublic** fully visible without
  cropping.

## Changelog

### v1.0.6 (versionCode 7)
- Added **SpeedometerGauge** UI (240° dark neon arc gauge with animated needle for Ping,
  Download, Upload and Selesai phases) and a **multi-connection Speedtest engine**
  (4 parallel connections, 1.5 s warm-up, 6.5 s active measurement, 64 KB buffers, 150 ms EMA
  smoothing) with immediate **Stop / Batal** cancellation.
- Modem IP input is easier to use: auto-select all on focus, a one-tap clear **✕** button,
  and a dim `"Contoh: 192.168.0.1"` placeholder when empty.
- Fixed long IP badge clipping in the top header so it stays readable and never overlaps the
  **Speed Bar** label.
- Bumped `versionCode` to **7** and `versionName` to **1.0.6**.

### v1.0.5 (versionCode 6)
- Neon accent colouring on the **Ping** title (cyan) and the Modem hero metric values:
  **Cell ID** (cyan), **PCI** (amber), **Band** (green), **eNB/gNB** (blue), and **TAC** (cyan).
- Header layout polish: operator name (e.g. **MyRepublic**) fully left-aligned, the WiFi icon
  sits directly beside the **ZTE** badge, and the **Speed Bar** label is horizontally aligned
  with its Switch on the right side (single Speed Bar block, no duplicate).
- Bumped `versionCode` to **6** and `versionName` to **1.0.5**.

### v1.0.4 (versionCode 5)
- Added **Auto Ping** widget to the Modem tab (8.8.8.8 / 1.1.1.1 fallback, colour-coded quality).
- Added **OpenWrt ubus JSON-RPC** reader for ZTE MC8501 signal (RSRP/RSRQ/SINR/Cell ID/PCI/Band/
  EARFCN/NR-ARFCN/TAC) with public-session fallback.
- Added automatic **eNB/gNB ID** calculation from Cell ID (LTE shr 8 / 5G shr 14).
- Fixed operator name truncation (**MyRepubli → MyRepublic**) and alignment of
  dBm / Excellent / 5G NR / BTS badges in the Modem tab.
- Bumped `versionCode` to **5** and `versionName` to **1.0.4**.

### v1.0.3 (versionCode 4)
- Redesigned the **Quick Speed Test** result into a compact accent card
  (`#111B24` surface, cyan `0.3` border, `12.dp` corners/padding): a centered
  single-line **Hasil Speed Test** title (`11.sp`, letter-spaced, no wrap) above an
  evenly spaced `↓ DL … Mbps` / vertical divider / `↑ UL … Mbps` row. All result
  texts use `maxLines = 1` + `softWrap = false`, fixing the old **Hasil** label being
  split into `Has` / `il`.
- Added the modern in-app **Info Telepon** screen (`PhoneInfoScreen`) matching the
  dashboard's Dark Cyber-Tech theme: SIM 1 / SIM 2 pill selector, **Identitas &
  Jaringan** card (operator, MCC/MNC/PLMN, roaming, data service status, data/voice
  network type, signal status with dBm) and **Nomor & Langganan** card (MSISDN with an
  optional `READ_PHONE_NUMBERS` grant action, active SubId, default-data SubId).
- The dashboard **Mode Jaringan** button now opens `PhoneInfoScreen`; the system
  RadioInfo / `*#*#4636#*#*` preferred-network screen remains available from the
  cyan **Buka Mode Jaringan Sistem (4636)** button inside it.
- Added the optional `READ_PHONE_NUMBERS` permission for the phone-number field; the
  screen and all other features keep working when it is denied.
- Bumped `versionCode` to **4** and `versionName` to **1.0.3**.

### v1.0.2 (versionCode 3)
- Replaced the launcher icon with the new minimalist **d** logo: cyan `d` with a neon emerald
  accent dot on a dark cyber grid background.
- Regenerated legacy (`ic_launcher`, `ic_launcher_round`) and adaptive foreground icons for
  mdpi / hdpi / xhdpi / xxhdpi / xxxhdpi, with safe-zone padding for adaptive masks.
- Adaptive icon XML now references `@color/ds_icon_background` and
  `@mipmap/ic_launcher_foreground`; monochrome mask updated to the new mark.

### v1.0.1 (versionCode 2)
- Refined `WifiInfoCard`: left-aligned band label (`5 GHz` / `2.4 GHz`) above the signal bars,
  channel pill **Ch** at top-right beside the SSID, link speed (Mbps) aligned bottom-right with
  dBm/quality, and matching quality pill colors.
- Aligned `HeroSignalCard` layout: LTE technology badge beside the band, frequency below, and
  balanced Cell ID / PCI / TAC / eNB tiles.
- Added dashboard screenshot to README.

## Build

```bash
gradle assembleDebug
```

The GitHub Actions workflow in `.github/workflows/build.yml` builds the debug APK on every push
to `main` and uploads it as the `dSignal-debug-apk` artifact.

## Permissions

| Permission | Purpose |
| --- | --- |
| `ACCESS_FINE_LOCATION` | Android requires location to expose Cell ID / BTS data |
| `READ_PHONE_STATE` | Operator, network type, dual SIM subscriptions |
| `READ_PHONE_NUMBERS` | Optional: pre-filled phone number (MSISDN) on the Info Telepon screen (Android 11+) |
| `POST_NOTIFICATIONS` | Persistent speed meter notification (Android 13+) |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE` | Status bar speed meter service |
| `INTERNET` / `ACCESS_NETWORK_STATE` | Live traffic counters and speed test |
