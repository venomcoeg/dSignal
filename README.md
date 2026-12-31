# dSignal

Native Android signal & network dashboard — **Kotlin + Jetpack Compose (Material 3)** with a
dark cyber-tech theme. Package: `com.venomcoeg.dsignal`. Min SDK 26, target/compile SDK 35.

## Features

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
- **Live traffic & quick speed test** — live DL/UL (Mbps and KB/s), session totals (D / U / T)
  and duration, plus a 5 MB download / 2 MB upload test against the public Cloudflare speed
  endpoint with progress reporting.
- **Quick actions** — *Refresh BTS* and *Mode Jaringan*, which opens the hidden
  `com.android.phone.settings.RadioInfo` screen and falls back to `*#*#4636#*#*` in the dialer.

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
