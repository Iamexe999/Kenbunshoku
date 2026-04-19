# Kenbunshoku — Hidden Camera Detector

> A fully native Android app that helps you detect hidden cameras in hotel rooms, Airbnbs, changing rooms, and other private spaces. No JavaScript, no WebView — 100% Kotlin with native Android APIs.

---

## Table of Contents

- [Overview](#overview)
- [Detection Modes](#detection-modes)
  - [IR / Lens Scanner](#1-ir--lens-scanner)
  - [Network Scanner](#2-network-scanner)
  - [EMF Detector](#3-emf-detector)
- [How It Works](#how-it-works)
- [Project Structure](#project-structure)
- [Requirements](#requirements)
- [Building & Running](#building--running)
- [Permissions](#permissions)
- [Dependencies](#dependencies)
- [Usage Guide](#usage-guide)
- [Limitations & False Positives](#limitations--false-positives)
- [Architecture](#architecture)
- [Contributing](#contributing)
- [License](#license)

---

## Overview

Kenbunshoku combines three independent detection techniques into a single, dark-themed privacy app. Each mode exploits a different physical or network property of hidden cameras:

| Mode | What it detects | Sensor / API used |
|---|---|---|
| IR / Lens Scanner | IR emitters & lens retroreflection | CameraX `ImageAnalysis` |
| Network Scanner | IP cameras connected to WiFi | `Socket` TCP probe via coroutines |
| EMF Detector | Electromagnetic fields from electronics | `TYPE_MAGNETIC_FIELD` sensor |

The app requires **no internet connection** to operate. All processing happens entirely on-device.

---

## Detection Modes

### 1. IR / Lens Scanner

Hidden cameras — especially those with night-vision capability — emit near-infrared light invisible to the human eye. Phone camera sensors are partially sensitive to near-IR, making this the most direct detection method available.

**Two physical phenomena are exploited:**

**IR Emitter Detection** — Night-vision cameras surround their lens with IR LEDs that produce 850 nm or 940 nm light. This appears as a faint purple or bright white glow through a phone camera, even in total darkness. CamShield processes every camera frame in real time and highlights any clusters of unnaturally bright pixels.

**Retroreflective Lens Glint** — Camera lenses are coated with anti-reflective material, but when a bright torch shines directly into a lens, it reflects a distinctive, intensely bright spot straight back at the observer. This is the same principle used in professional TSCM (Technical Surveillance Countermeasures) sweeps. With the torch enabled, CamShield enhances detection of these glints against a dark background.

**How the analysis works:**

Every video frame's Y (luma) plane is sampled in a 3×3 pixel grid for speed. Any pixel with a luma value above 228/255 is collected as a candidate. Candidate pixels are then grouped using a Breadth-First Search (BFS) clustering algorithm with a proximity radius of 6% of the frame width. Clusters that are too small (noise) or too large (windows, ceiling lights) are discarded. Surviving clusters are rendered as red bounding boxes with corner brackets on the live camera preview, with a label reading `⚠ IR SOURCE`.

---

### 2. Network Scanner

IP cameras that stream footage remotely must be connected to the same WiFi network as their owner. On hotel or Airbnb networks, hidden cameras are often visible to any connected guest device.

CamShield identifies the local subnet from the device's WiFi IP address, then performs a TCP port scan across all 254 possible hosts on the `/24` subnet. For each host, eight ports known to be used by IP camera firmware are probed simultaneously using Kotlin coroutines on `Dispatchers.IO`.

**Scanned ports and their significance:**

| Port | Protocol / Usage | Threat Level |
|---|---|---|
| 554, 8554 | RTSP — Real Time Streaming Protocol. Standard for IP camera video streams. | 🔴 HIGH |
| 37777, 34567 | Dahua / Hikvision proprietary DVR ports. Uniquely identify camera NVR hardware. | 🔴 HIGH |
| 9000, 7000 | Generic IP camera firmware HTTP/control ports. | 🟡 SUSPECT |
| 8080 | Non-standard HTTP. Common on cheap wireless camera modules. | 🟡 SUSPECT |
| 80 | HTTP. Found on many devices; camera web UI if combined with above. | 🟢 DEVICE |

Devices are streamed into the results list as they're found, sorted by threat level. A full 254-host scan typically completes in 3–5 seconds with a connection timeout of 600 ms per port.

---

### 3. EMF Detector

All electronic devices — including hidden cameras, transmitters, and recording modules — generate an electromagnetic field from their circuitry, power supply, and wireless transmission activity. The Android magnetometer (`TYPE_MAGNETIC_FIELD`) can detect these fields when the phone is brought close to the source.

The raw sensor values (µT on X, Y, Z axes) are smoothed using a **low-pass filter** (α = 0.12) to remove jitter, then combined into a scalar magnitude:

```
magnitude = √(x² + y² + z²)
```

**Reference values:**

| Reading | Interpretation |
|---|---|
| 25 – 65 µT | Normal Earth's magnetic field |
| 65 – 100 µT | Elevated — investigate further |
| > 100 µT | High — likely hidden electronics nearby |

When the magnitude crosses the 100 µT threshold, the app fires a short haptic pulse and changes the gauge needle to red. The custom arc gauge animates smoothly with its own interpolation loop, and X/Y/Z components are displayed separately to help identify directionality.

---

## How It Works

```
┌─────────────────────────────────────────────────────────────┐
│                        MainActivity                          │
│              (hosts NavHostFragment, no logic)               │
└──────────────────────────┬──────────────────────────────────┘
                           │ Navigation Component
          ┌────────────────┼────────────────┐
          ▼                ▼                ▼
  ┌──────────────┐ ┌──────────────┐ ┌──────────────┐
  │ IrScanner-   │ │ NetworkScan- │ │  Magnetic-   │
  │ Fragment     │ │ nerFragment  │ │  Fragment    │
  └──────┬───────┘ └──────┬───────┘ └──────┬───────┘
         │                │                │
         ▼                ▼                ▼
  ┌──────────────┐ ┌──────────────┐ ┌──────────────┐
  │ CameraX      │ │ Coroutines   │ │ Sensor-      │
  │ ImageAnalysis│ │ + Socket TCP │ │ Manager      │
  │ (Y-plane BFS)│ │ probe ×254   │ │ magnetometer │
  └──────┬───────┘ └──────┬───────┘ └──────┬───────┘
         │                │                │
         ▼                ▼                ▼
  ┌──────────────┐ ┌──────────────┐ ┌──────────────┐
  │ OverlayView  │ │ RecyclerView │ │ MagneticGauge│
  │ (Canvas bbox)│ │ + Adapter    │ │ View (Canvas)│
  └──────────────┘ └──────────────┘ └──────────────┘
```

---

## Project Structure

```
HiddenCamDetector/
├── build.gradle                          # Root: Kotlin + AGP plugin versions
├── settings.gradle                       # Project name, includes :app
├── gradle/wrapper/
│   └── gradle-wrapper.properties         # Gradle 8.4
└── app/
    ├── build.gradle                      # App deps, CameraX, Navigation, Material
    ├── proguard-rules.pro
    └── src/main/
        ├── AndroidManifest.xml
        ├── java/com/hiddencamdetector/
        │   ├── MainActivity.kt           # Single activity, hosts NavHostFragment
        │   └── ui/
        │       ├── home/
        │       │   └── HomeFragment.kt   # Landing screen, card navigation
        │       ├── ir/
        │       │   ├── IrFrameAnalyzer.kt    # CameraX Analyzer, BFS clustering
        │       │   ├── OverlayView.kt         # Canvas overlay, scan line anim
        │       │   └── IrScannerFragment.kt   # Camera lifecycle + permissions
        │       ├── network/
        │       │   ├── NetworkDevice.kt       # Data class + ThreatClassifier
        │       │   ├── NetworkDeviceAdapter.kt
        │       │   └── NetworkScannerFragment.kt  # Subnet scan, coroutines
        │       └── magnetic/
        │           ├── MagneticGaugeView.kt   # Semicircle arc gauge (Canvas)
        │           └── MagneticFragment.kt    # Sensor listener + haptics
        └── res/
            ├── layout/
            │   ├── activity_main.xml
            │   ├── fragment_home.xml
            │   ├── fragment_ir_scanner.xml
            │   ├── fragment_network_scanner.xml
            │   ├── fragment_magnetic.xml
            │   └── item_network_device.xml
            ├── drawable/                 # Shape drawables, vector launcher icon
            ├── mipmap/                   # Adaptive icon XMLs
            ├── navigation/
            │   └── nav_graph.xml
            └── values/
                ├── colors.xml
                ├── strings.xml
                └── themes.xml
```

---

## Requirements

| Requirement | Detail |
|---|---|
| **Android Studio** | Hedgehog (2023.1.1) or newer |
| **Android SDK** | compileSdk 34, minSdk 26 (Android 8.0 Oreo) |
| **Physical device** | Required — emulators have no real camera, magnetometer, or WiFi hardware |
| **Gradle** | 8.4 (downloaded automatically via wrapper) |
| **JDK** | 8+ (configured in `compileOptions`) |

> ⚠️ **A real Android device is mandatory.** The IR scanner and EMF detector rely on physical hardware sensors that are not emulated by AVD.

---

## Building & Running

**1. Clone or unzip the project**

```bash
unzip HiddenCamDetector.zip
cd HiddenCamDetector
```

**2. Open in Android Studio**

`File → Open` → select the `HiddenCamDetector/` folder. Wait for Gradle sync to complete. All dependencies download automatically from Maven Central.

**3. Connect a device**

Enable **Developer Options** and **USB Debugging** on your Android phone, then connect via USB.

**4. Run**

Press the green **Run ▶** button in Android Studio, or from the terminal:

```bash
./gradlew installDebug
```

**5. Grant permissions**

On first launch, grant Camera permission when prompted. Location permission is not required — WiFi SSID and IP detection work via `WifiManager` without it on API 26+.

---

## Permissions

| Permission | Used by | Why |
|---|---|---|
| `CAMERA` | IR Scanner | Live camera preview and frame analysis |
| `ACCESS_WIFI_STATE` | Network Scanner | Read local IP address and SSID |
| `ACCESS_NETWORK_STATE` | Network Scanner | Check network connectivity before scanning |
| `INTERNET` | Network Scanner | Open TCP sockets to subnet hosts |

No location permission, no contacts, no storage access.

---

## Dependencies

All dependencies are declared in `app/build.gradle`. Versions are pinned for reproducibility.

| Library | Version | Purpose |
|---|---|---|
| `androidx.camera:camera-core` | 1.3.1 | CameraX core API |
| `androidx.camera:camera-camera2` | 1.3.1 | Camera2 backend for CameraX |
| `androidx.camera:camera-lifecycle` | 1.3.1 | Lifecycle-aware camera binding |
| `androidx.camera:camera-view` | 1.3.1 | `PreviewView` for live preview |
| `androidx.navigation:navigation-fragment-ktx` | 2.7.6 | Fragment navigation |
| `androidx.navigation:navigation-ui-ktx` | 2.7.6 | Navigation UI helpers |
| `androidx.lifecycle:lifecycle-viewmodel-ktx` | 2.7.0 | ViewModel + coroutine scope |
| `com.google.android.material:material` | 1.11.0 | `MaterialCardView`, `MaterialButton` |
| `androidx.recyclerview:recyclerview` | 1.3.2 | Network device list |
| `androidx.constraintlayout:constraintlayout` | 2.1.4 | IR scanner layout |

All Kotlin standard library and coroutines features come bundled with the Kotlin plugin at version **1.9.22**.

---

## Usage Guide

### IR / Lens Scanner

1. **Darken the room** as much as possible — close curtains, turn off lights. Near-IR sources and glints are only visible against a dark background.
2. **Enable the torch** using the button at the bottom of the screen. This is critical for lens retroreflection detection.
3. **Slowly pan the phone** in a wide arc around the room, pausing at smoke detectors, clocks, air vents, picture frames, and any object facing the bed or bathroom.
4. **Watch for red bounding boxes** — these indicate a cluster of unusually bright pixels that may be a camera lens or IR LED array.
5. If a detection appears, **move closer and investigate physically** before concluding it is a camera. Reflective surfaces and some indicator LEDs can trigger alerts.

### Network Scanner

1. **Connect to the property's WiFi** (hotel, Airbnb, etc.) before scanning.
2. Tap **Scan Network**. The app detects your IP, derives the `/24` subnet, and probes all 254 hosts.
3. Results appear in real time, sorted by threat level:
   - 🔴 **HIGH RISK** — RTSP or Dahua/Hikvision ports detected. A camera is almost certainly present at this IP.
   - 🟡 **SUSPECT** — Camera-adjacent ports open. Worth investigating.
   - 🟢 **DEVICE** — Only standard HTTP. Likely a phone, laptop, or router.
4. Note the IP address of any HIGH RISK device and attempt to access it in a browser (e.g. `http://192.168.1.105`) to confirm it serves a camera web interface.

### EMF Detector

1. Hold the phone **flat and parallel to surfaces** you want to scan.
2. **Move slowly** — the low-pass filter requires ~1 second to stabilise after a change in field strength.
3. The **gauge needle** sweeps right as field strength increases. Colors: green (safe) → yellow (elevated) → red (danger).
4. A **haptic pulse** fires once when the reading crosses 100 µT, alerting you without requiring you to watch the screen.
5. When a spike is detected, identify the direction by watching which axis (X, Y, Z) is driving the magnitude, then rotate the phone to narrow in on the source.
6. Be aware that **personal items** (laptop chargers, power banks, speakers) will also cause readings. The goal is to find unexpected sources of EM fields in rooms where no such electronics should be present.

---

## Limitations & False Positives

Understanding the limitations of each mode helps avoid both false confidence and unnecessary alarm.

**IR / Lens Scanner**
- Any bright LED, reflective surface, or shiny object can trigger a detection. The scanner is a signal-to-investigate, not a definitive identification.
- Some camera lenses use anti-reflective coatings that significantly reduce retroreflection glint.
- Cameras without IR night-vision LEDs (e.g. cameras designed for well-lit rooms) emit no near-IR and will not be detected by this method.
- Works best in low-light — in a bright room, the entire frame may saturate and produce false detections.

**Network Scanner**
- Only detects cameras that are **currently connected to the same WiFi network**. A camera transmitting on its own cellular data connection or a separate hidden access point will not appear.
- The TCP probe has a 600 ms timeout per port. Very slow networks may cause some live hosts to be missed.
- A device appearing as HIGH RISK could be a legitimate NVR or security camera belonging to the property that is disclosed. Network results tell you a camera is present, not whether it is hidden.
- Some routers use AP isolation, which prevents guest devices from seeing each other. In this case the scan will return no results even if cameras are present.

**EMF Detector**
- The magnetometer is primarily designed to measure Earth's geomagnetic field for compass use. Its sensitivity to man-made EM fields is real but limited — small or well-shielded devices may not produce a detectable signal from more than a few centimetres away.
- Phone cases with magnetic clasps, credit cards with magnetic strips, and any metal objects near the phone will cause elevated readings.
- This mode is most useful for finding devices hidden behind walls or inside objects, where physical inspection is not possible.

---

## Architecture

The app follows a single-activity architecture with Jetpack Navigation handling all screen transitions. There is no ViewModel layer — each Fragment owns its sensor/camera lifecycle directly, which is appropriate given all three modes are tied to the Android hardware lifecycle (camera, sensor manager, coroutine job) and do not need to survive configuration changes with preserved state.

**Threading model:**

- **IR analysis** runs on a dedicated single-thread `ExecutorService` (CameraX requirement), with UI updates posted back via `Activity.runOnUiThread`.
- **Network scanning** uses `lifecycleScope.launch(Dispatchers.IO)` with a `Semaphore(64)` to cap concurrent socket probes, preventing thread exhaustion on the 254×8 port matrix. Results are delivered to `Dispatchers.Main` as they arrive.
- **Sensor callbacks** (`onSensorChanged`) are delivered on the main thread by the Android sensor framework; no additional threading is needed.

**No data leaves the device.** All analysis is local. The network scanner only opens outbound TCP connections to IP addresses on the local subnet; no data is sent and no connections are accepted.

---

## Contributing

Pull requests are welcome. Some areas that would benefit from improvement:

- **RTSP stream verification** — after detecting an open port 554, attempt an RTSP `DESCRIBE` request to confirm an actual camera stream rather than any service on that port.
- **MAC address OUI lookup** — Android does not expose MAC addresses of other devices via `WifiManager` without location permission, but if the device is the DHCP server, ARP table parsing via `/proc/net/arp` may be possible on rooted devices.
- **Saved scan history** — persist scan results to Room database for comparison across visits.
- **IrFrameAnalyzer tuning** — the brightness threshold (228) and cluster radius (6%) are conservative defaults. A settings screen to adjust sensitivity would improve usefulness across different phone camera sensors.
- **Accessibility** — screen reader support and minimum touch target sizing review.

---

> **Disclaimer:** CamShield is a privacy protection aid, not a certified security tool. It is designed to raise awareness and flag suspicious signals that warrant physical investigation. Always report confirmed hidden cameras to local law enforcement and the platform (Airbnb, hotel management, etc.) through official channels.
