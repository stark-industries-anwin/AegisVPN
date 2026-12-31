# ANWIN VPN (Android)

A modern dark-obsidian Android VPN app combining a **WireGuard Go client** with a **zero-server Encrypted DNS (DNS-over-HTTPS) shield**.

## Download

Grab the latest installable APK from **[GitHub Releases](https://github.com/stark-industries-anwin/AegisVPN/releases/latest)**.

## Features

- **Dual VPN Engine**
  - **Encrypted DNS (DoH) Mode**: Works immediately with no external VPN server. Routes only virtual DNS traffic (`10.111.222.2/32`) through Android's `VpnService` and forwards RFC 8484 DNS-over-HTTPS queries over TLS 1.3 via OkHttp with protected sockets and bootstrap IP anti-deadlock resolution. Includes an LRU TTL cache and live DNS query/blocked counters.
  - **WireGuard Mode**: Powered by the official `com.wireguard.android:tunnel:1.0.20260102` library (`libwg-go.so` bundled for `arm64-v8a`, `armeabi-v7a`, `x86`, and `x86_64`). Supports full encrypted tunneling with standard `wg-quick` `.conf` profiles.
- **Country Selector Tool**: 28 curated countries across 5 regions with flags, search, region filters, real TCP latency probing, automatic country detection from WireGuard profile names/endpoints, per-profile country tagging, and one-tap `.conf` import for unconfigured countries.
- **DNS Providers**: Cloudflare (`1.1.1.1`), AdGuard DNS (ad/tracker blocking), Quad9 (malware blocking), and Google Public DNS.
- **Profile Management**:
  - Import & export `.conf` files via Storage Access Framework (SAF) or open `.conf` files directly from other apps.
  - Manual profile builder with built-in Curve25519 keypair generation.
  - Profiles are encrypted at rest with hardware-backed **Android Keystore AES-256-GCM**.
- **Split Tunneling**: `All Apps`, `Exclude Apps`, or `Include Only` modes with search and real installed app icons.
- **Automatic In-App Updates**:
  - Checks [GitHub Releases](https://github.com/stark-industries-anwin/AegisVPN/releases/latest) automatically on launch (throttled to every 6 hours, toggleable in **Settings**).
  - Manual **Check for updates** option with live download progress, SHA-256 verification (when GitHub provides asset digests), and one-tap installation via `FileProvider`.
  - Pushing a `v*` tag triggers [android-release.yml](.github/workflows/android-release.yml) to run tests, build the APK, and publish a new GitHub Release automatically.
- **Live Telemetry & Controls**:
  - Animated obsidian/emerald/cyan power orb, session timer, download/upload speeds, and real-time Canvas sparkline graph.
  - Persistent foreground notification with live status, uptime chronometer, speed/query count, and one-tap **Disconnect** action.
  - **Quick Settings Tile** (`AegisTileService`) and **Auto-connect on boot** (`BootReceiver`).
  - Direct shortcut to Android system VPN settings for Always-on VPN & Kill Switch.

> **Release Signing:** All releases from `v1.4.0` onward are signed with a persistent release keystore stored in GitHub Actions Secrets (`SHA-256: 62:9A:D5:A8:3E:38:77:A2:99:9A:93:F7:98:A4:36:23:0B:7F:9D:CC:7D:E4:5E:E2:33:4F:A0:1B:BA:7C:44:B3`), enabling seamless one-tap in-place auto-updates. If upgrading from `v1.3.0` or earlier (which used ephemeral debug keys), uninstall once and install `v1.4.0`.

## Build & Install

```bash
gradle assembleDebug testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

- **Package ID**: `com.aegisvpn.app`
- **SDK**: `minSdk 26`, `targetSdk 35`, `compileSdk 35`
