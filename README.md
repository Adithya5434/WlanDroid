# WlanDroid

**Network diagnostics toolkit for Android — scan devices, trace routes, and inspect your network, all from your phone.**

## Features

### Network scanning
- **LAN Scanner** — Discover reachable devices on a selected local network, with host details and MAC vendor lookup where available.
- **Port Scanner** — Scan a host using built-in port presets or a custom port list.
- **ARP Table** — Inspect and filter neighbor table entries.
- **Scan History** — Review past scan and lookup results.

### Diagnostics & tools
- **Ping** — Test reachability and latency with multiple probe modes.
- **Traceroute** — Trace the route to a host, hop by hop.
- **DNS Lookup** — Query any record type, with support for a custom DNS server.
- **WHOIS / RDAP** — Look up registration details for a domain or IP.
- **Speed Test** — Measure network transfer performance.
- **HTTP Redirects** — Trace 3xx redirect chains (including HTTP ↔ HTTPS) with status codes, `Location` headers, response times, and loop detection.
- **Subnet Calculator** — Calculate and split IPv4 subnets.
- **OUI Lookup** — Identify a vendor from a MAC address, or search the bundled prefix database.
- **Wi-Fi & Network Info** — View active connection, interface, and cellular details, plus Wi-Fi analysis where supported.
- **Wake-on-LAN** — Save devices and send WoL packets to wake them remotely.

> Some features depend on network conditions, device hardware, Android version, and granted permissions. Scans are limited to networks reachable from the device.

## Requirements

| Requirement | Version |
|---|---|
| Android | 8.0 (API 26) or newer |
| Compile SDK | API 36 |
| Target SDK | API 35 |
| JDK | 21 |

Built with Gradle Kotlin DSL and the Gradle wrapper.

## Building

Open the project in Android Studio, let Gradle sync finish, then run the `app` configuration on a device or emulator.

**From the terminal:**

```bash
./gradlew assembleDebug        # macOS/Linux
.\gradlew.bat assembleDebug    # Windows
```

The debug APK is written to `app/build/outputs/apk/debug/`. To build and install in one step:

```bash
./gradlew installDebug
```

## Release signing

To sign release builds, add a `keystore.properties` file to the project root:

```properties
storeFile=path/to/your-keystore.jks
storePassword=your-store-password
keyAlias=your-key-alias
keyPassword=your-key-password
```

Keep this file and the keystore itself private — never commit them. Without `keystore.properties`, Gradle will still produce an unsigned release APK.

## Permissions & privacy

WlanDroid requests core network and Wi-Fi state permissions, and may request nearby-Wi-Fi, location, phone-state, or notification permissions for features that need them. Depending on OS version, device settings, and granted permissions, Android may restrict access to certain Wi-Fi identifiers and scan data.

Network tools send probes or requests only to targets selected by the user. **Only scan or test networks and hosts you own or have explicit permission to assess.** DNS, WHOIS/RDAP, and other public lookups may contact external third-party services.

## Project structure

```text
app/src/main/java/dev/adi/wlandroid/
├── core/        Network engines, models, and OUI lookup
├── data/        Local database and settings repository
├── service/     Foreground scan service
└── ui/          Compose screens, components, and theme
```

## Testing

```bash
./gradlew test
```
> **Note:** This project was built with the help of AI tools throughout development — from writing code to drafting documentation.

## Screenshots

| Scanner | Tools | Network |
|---|---|---|
| <img src="screenshots/scanner.jpg" width="250"> | <img src="screenshots/tools.jpg" width="250"> | <img src="screenshots/network.jpg" width="250"> |

## License

This project is licensed under the [Apache License 2.0](LICENSE).