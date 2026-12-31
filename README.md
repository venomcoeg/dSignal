<img src="dSignal-logo.png" alt="dSignal icon" width="96" align="right" />

# dSignal

Native Android signal & network dashboard — **Kotlin + Jetpack Compose (Material 3)** with a
dark cyber-tech theme. Package: `com.venomcoeg.dsignal`. Min SDK 26, target/compile SDK 35.

![dSignal Dashboard](docs/screenshot-dashboard.png)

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
  and duration, plus a **Quick Speed Test** (5 MB download / 2 MB upload) against the public
  Cloudflare speed endpoint with progress reporting and DL/UL results.
- **Dual SIM** — selectable SIM/subscription chips with active-data indicator and
  *Seluler Standby (data lewat WiFi)* status when WiFi carries the data connection.
- **Quick actions** — *Refresh BTS* and *Mode Jaringan*, which opens the hidden
  `com.android.phone.settings.RadioInfo` screen and falls back to `*#*#4636#*#*` in the dialer.

## Changelog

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
| `POST_NOTIFICATIONS` | Persistent speed meter notification (Android 13+) |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE` | Status bar speed meter service |
| `INTERNET` / `ACCESS_NETWORK_STATE` | Live traffic counters and speed test |
