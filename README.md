# AegisVPN (Android)

A modern dark-obsidian Android VPN app combining a **WireGuard Go client** with a **zero-server Encrypted DNS (DNS-over-HTTPS) shield**.

## Features

- **Dual VPN Engine**
  - **Encrypted DNS (DoH) Mode**: Works immediately with no external VPN server. Routes only virtual DNS traffic (`10.111.222.2/32`) through Android's `VpnService` and forwards RFC 8484 DNS-over-HTTPS queries over TLS 1.3 via OkHttp with protected sockets and bootstrap IP anti-deadlock resolution. Includes an LRU TTL cache and live DNS query/blocked counters.
  - **WireGuard Mode**: Powered by the official `com.wireguard.android:tunnel:1.0.20260102` library (`libwg-go.so` bundled for `arm64-v8a`, `armeabi-v7a`, `x86`, and `x86_64`). Supports full encrypted tunneling with standard `wg-quick` `.conf` profiles.
- **DNS Providers**: Cloudflare (`1.1.1.1`), AdGuard DNS (ad/tracker blocking), Quad9 (malware blocking), and Google Public DNS.
- **Profile Management**:
  - Import & export `.conf` files via Storage Access Framework (SAF) or open `.conf` files directly from other apps.
  - Manual profile builder with built-in Curve25519 keypair generation.
  - Profiles are encrypted at rest with hardware-backed **Android Keystore AES-256-GCM**.
- **Split Tunneling**: `All Apps`, `Exclude Apps`, or `Include Only` modes with search and real installed app icons.
- **Live Telemetry & Controls**:
  - Animated obsidian/emerald/cyan power orb, session timer, download/upload speeds, and real-time Canvas sparkline graph.
  - Persistent foreground notification with live status, uptime chronometer, speed/query count, and one-tap **Disconnect** action.
  - **Quick Settings Tile** (`AegisTileService`) and **Auto-connect on boot** (`BootReceiver`).
  - Direct shortcut to Android system VPN settings for Always-on VPN & Kill Switch.

## Build & Install

```bash
cd /home/antigravity/AegisVPN
gradle assembleDebug testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

- **Package ID**: `com.aegisvpn.app`
- **SDK**: `minSdk 26`, `targetSdk 35`, `compileSdk 35`
- **Built APK**: `app/build/outputs/apk/debug/app-debug.apk`
