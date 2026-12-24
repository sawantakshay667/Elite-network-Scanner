# Elite Network Scanner Pro

An offline-first enterprise Android network discovery, diagnostics, CCTV inventory, security auditing, and Hotel IT management application built with Kotlin, Jetpack Compose, Material 3, Room Database, Coroutines, OkHttp, and WorkManager.

## Key Modules
- **Dashboard**: Live Wi-Fi SSID/BSSID, Local IP, Public IP, Gateway, Subnet Mask, CIDR, DNS, internet validation, device KPIs, animated radar scan control, quick search, and scan history.
- **LAN Scanner**: Real coroutine-based subnet discovery using TCP connect probes, `InetAddress.isReachable`, `/proc/net/arp` neighbor lookup (where permitted), reverse DNS, IEEE OUI vendor lookup, device categorization, custom naming, notes, trust marking, department assignment, and quick actions (Ping, Port Scan, Wake-on-LAN, promote to IT Assets or CCTV).
- **Hotel IT Manager**:
  - **IT Asset Register**: Asset ID, name, brand, model, serial, IP, MAC, device type, department, floor, room, purchase/install/warranty dates, vendor, notes, and maintenance logs.
  - **Departments**: Pre-seeded with all 12 hotel departments (Reception, Front Office, Back Office, Accounts, Restaurant, Kitchen, IT Department, CCTV & Security, Management Office, Guest Wi-Fi, Staff Wi-Fi, Conference Hall) plus custom department support.
  - **CCTV & NVR Inventory**: Authorized IP camera/NVR/DVR tracking by floor and location with live TCP/RTSP/HTTP reachability checks and report exports.
- **Network Tools (13 Real Utilities)**: Ping, TCP Port Scanner (Common/CCTV/Custom), Traceroute, DNS Lookup, Reverse DNS, Public IP Checker, Internet Speed Test (HTTPS transfer), Subnet Calculator, Wake-on-LAN (UDP magic packet), Gateway Check, Network Latency Test (min/avg/max/jitter/loss), Wi-Fi Info, and Hostname Lookup.
- **Security Audit**: Evidence-based checks for unknown/untrusted hosts, exposed TCP ports (Telnet/FTP/RDP/SMB/RTSP), gateway admin hygiene, DNS redundancy, connectivity, and flat-subnet segmentation.
- **Network Topology**: Interactive pinch-to-zoom & pan Canvas graph distinguishing verified/manual edges from inferred hierarchy links, with manual link creation and PNG export.
- **Reports Center**: Generates 8 report types as **PDF** (multi-page landscape A4 with hotel header, author, timestamp, and page numbers), **CSV**, and genuine OOXML **Excel (.xlsx)** archives via `FileProvider` sharing.
- **Offline-First Database & Optional Cloud Queue**: Room SQLite v1 persists all 10 tables locally with zero forced login. Includes local JSON snapshot backup/restore and an optional cloud sync queue.

## Room Database Schema (`elite_network_scanner.db`, v1)
- `discovered_devices` (unique index on `ipAddress`)
- `scan_sessions`
- `departments` (primary key `name`)
- `hotel_assets` (unique index on `assetCode`)
- `maintenance_logs` (FK → `hotel_assets.id`, `ON DELETE CASCADE`)
- `cctv_cameras`
- `security_findings`
- `topology_edges`
- `generated_reports`
- `cloud_sync_queue`

## Android Platform Limitations (Transparently Disclosed)
- **MAC Address Visibility**: Android 10+ SELinux restricts non-system apps from reading `/proc/net/arp`. When blocked, the app uses TCP connect probes, reachability, and reverse DNS, and allows manual MAC entry (with automatic OUI vendor lookup).
- **Wi-Fi SSID/BSSID**: Android 8.1+ requires `ACCESS_FINE_LOCATION` and enabled Location services to return the connected Wi-Fi SSID/BSSID.
- **ICMP Raw Sockets**: Standard unprivileged Android apps cannot open raw ICMP sockets. Ping and Traceroute use `/system/bin/ping` when permitted and transparently fall back to TCP/Java reachability RTT probes.
- **Scheduled Background Scans**: WorkManager enforces a minimum 15-minute interval and respects Doze/battery optimization.

## Optional Cloud Backup Configuration
Core scanning and asset management work 100% offline. To wire the optional cloud queue (`cloud_sync_queue`) to Firebase Firestore / Auth:
1. Enable Firebase dependencies in `app/build.gradle.kts` (`firebase-firestore`, `firebase-auth`, `credentials`, `googleid`).
2. Add your project's `google-services.json` and deploy owner-scoped Firestore rules.
3. Implement a sync worker draining `CloudSyncDao.observeQueue()`.

## Build & Signed Release APK Instructions
- **Debug APK**: `./gradlew :app:assembleDebug`
- **Signed Release APK**: Configure `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` environment variables, then run `./gradlew :app:assembleRelease`.
