<p align="center">
  <img src="assets/banner.svg" alt="QuickBooking — High-Speed 120 Hz Multi-Slot IRCTC Automation &amp; Desktop-Mode QR Checkout Engine with Super Liquid Glass UI" width="100%">
</p>

<h1 align="center">QuickBooking</h1>

<p align="center">
  <strong>High-Speed 120 Hz Multi-Slot IRCTC Automation &amp; Desktop-Mode QR Checkout Engine with Super Liquid Glass UI</strong>
</p>

<p align="center">
  <a href="#"><img src="https://img.shields.io/badge/Android-3DDC84?style=flat&logo=android&logoColor=white" alt="Android"></a>
  <a href="#"><img src="https://img.shields.io/badge/Kotlin-7F52FF?style=flat&logo=kotlin&logoColor=white" alt="Kotlin"></a>
  <a href="#"><img src="https://img.shields.io/badge/Jetpack%20Compose-4285F4?style=flat&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose"></a>
  <img src="https://img.shields.io/badge/120%20Hz-Multi--Process-22d3ee?style=flat" alt="120 Hz Multi-Process">
  <img src="https://img.shields.io/badge/Material%203%20%2F%20Liquid%20Glass-34d399?style=flat" alt="Material 3 / Liquid Glass">
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-yellow?style=flat" alt="License: MIT"></a>
</p>

<p align="center">
  Save a tatkal form once — QuickBooking logs in, searches, fills passengers, picks
  <strong>BHIM/UPI → PhonePe</strong>, renders the scannable QR <em>inside the app</em>, and reports your
  PNR/CNF result. Run up to <strong>4 slots in parallel</strong> at 120 Hz.
  <br>🌐 <a href="https://princevish321.github.io/QuickBooking/">Live showcase page</a>
</p>

---

## 📸 Live UI Showcase

| Super Liquid Glass Dashboard — Night | Super Liquid Glass Dashboard — Day |
| :---: | :---: |
| <img src="docs/screenshots/shot_night.png" width="300" alt="Dashboard Night"> | <img src="docs/screenshots/shot_day4.png" width="300" alt="Dashboard Day"> |
| Translucent glass cards, Next Launch countdown, saved-form chips | Adaptive Day glass theme — same layout, light material |

| 120 Hz 4-Grid (2×2) Multi-Slot Execution | Desktop-Mode Pinned QR Checkout |
| :---: | :---: |
| <img src="docs/screenshots/shot_grid3.png" width="300" alt="4-Grid multi-slot"> | <img src="docs/screenshots/shot_qr.png" width="300" alt="QR checkout"> |
| Isolated `:slot1`–`:slot4` WebViews, bound IRCTC User IDs, live latency HUD, `6/6 Scan QR to Pay` in both tiles | Quiet-zone-safe PhonePe QR (`Scan via any UPI app`), crisp native zoom, cyan card outline |

| 4-Stage Form Editor — Journey + Backup Train |
| :---: |
| <img src="docs/screenshots/shot_form.png" width="300" alt="Form editor"> |
| **Login · Journey + Backup Train · Passengers · Payment** — keyboard-safe fields, backup train/class fallback, 1-Tap QR Pay |

---

## ✨ Key Features & Technical Highlights

### 🧩 Multi-Process 4-Grid (2×2) & Auto Split (`:slot1`–`:slot4`)
Isolated WebView sessions per slot (own process, cookies, IRCTC login) hosted via
**SurfaceControlViewHost at 120 Hz** — live ping/latency HUD, bound IRCTC User ID tile
headers, 1-tap `Expand` / `Fit` / `−` / `+` / `X` slot lifecycle controls, pre-warm with
staggered launch, per-slot proxy or Direct exit, and graceful shared-IP staggering.

### 🚆 6-Stage Smart Booking Pipeline (`1/6` → `6/6`)
1. **INIT** — boot + popup dismissal
2. **LOGIN** — saved credentials autofill, session verified
3. **JOURNEY_SEARCH** — station/date/class/quota setup
4. **TRAIN_LIST + CLASS_AVAILABILITY** — train match, availability, Book Now (backup train fallback)
5. **PASSENGER_FILL + REVIEW** — passengers/berths auto-filled, BHIM/UPI mode, review Continue
6. **PAYMENT_SELECTION → Scan QR** — `BHIM/UPI → PhonePe` desktop checkout, then PNR/CNF watcher

Tatkal-ready: NTP/IRCTC clock-synced countdown windows (GN 08:00, AC 10:00, SL/FC/2S 11:00 IST),
high-load toast recovery with bounded retries, and client-IP issue detection that halts instead
of blind-retrying.

### 📷 Viewport-Pinned Scannable QR Stage (`#qb-qr-fixed-stage`) & PNR Result Parser
- Measures the exact QR `<canvas>/<img>` and fits the full square to ≤72% of both visible
  dimensions — **14%+ white quiet zone on all 4 sides, zero edge clipping**.
- Native WebView zoom (crisp re-rasterization, no blur no CSS-transform cropping),
  `image-rendering: pixelated`, white 14px padding, cyan outline on the outer card only.
- One-shot signature lock: rock-steady while you scan; releases on manual Fit/−/+ or
  gateway exit (including the PNR/CNF confirmation redirect).
- Post-payment watcher extracts **PNR + CNF/RAC/WL + coach/berth**:
  ✅ `BOOKED • PNR xxxxxxxxxx (CNF)` green banner with Copy PNR / Share / Save Screenshot
  ❌ `NOT CONFIRMED • Payment Failed` with 1-tap **Retry Payment**

### 🎨 Super Liquid Glass Design System
Translucent pill controls, adaptive **Day & Night** glass themes, keyboard-safe form
fields (IME padding + bring-into-view on every input), and encrypted local credential
storage (AES-GCM via Android Keystore-backed cipher, passwords never logged).

---

## 🏗 Architecture

```mermaid
flowchart LR
  A[Dashboard / Multi-Slot Grid] --> B[":slot1..:slot4<br/>Isolated Processes"]
  B --> C[AutoFillScript<br/>Stages 1/6 - 6/6]
  B --> D[QrDetectorScript<br/>Quiet-zone QR fit]
  C --> E[Desktop Gateway<br/>BHIM/UPI -> PhonePe]
  D --> E
  E --> F[PNR/CNF Watcher<br/>Ticket Result Banner]
```

| Layer | Tech |
| :--- | :--- |
| UI | Jetpack Compose, Material 3, Super Liquid Glass tokens |
| Slots | 4 processes (`:slot1`–`:slot4`), SurfaceControlViewHost @ 120 Hz |
| Automation | Injected JS engine (`AutoFillScript`) + DOM-driven stage machine |
| QR | Detector snippet + native zoom-to-fit, signature-locked |
| Storage | Encrypted profile store (Keystore-backed), PNR vault |
| Networking | Custom DNS fallback client, per-slot proxy/Direct routing |

---

## 📁 Project Structure

```
QuickBooking/
├── app/src/main/java/com/quickbooking/app/
│   ├── ui/webview/      # AutoFillScript, QrDetectorScript, BookingViewModel, managers
│   ├── ui/slots/        # 4-Grid host, slot activities, slot prefs
│   ├── ui/profile/      # 4-stage Form Editor
│   ├── ui/theme/        # Super Liquid Glass design system
│   ├── data/model/      # Forms, journey, payment models
│   └── data/local/      # Encrypted stores, slot status bus
├── app/src/test/        # 600+ JVM unit tests (zero failures)
├── assets/banner.svg    # Hero banner
├── docs/
│   ├── screenshots/     # Showcase captures (Day/Night, grid, QR, form)
│   └── index.html       # GitHub Pages landing preview
└── build.gradle.kts
```

---

## 🚀 Build & Run

**Requirements:** JDK 17 · Android SDK 34 · Gradle wrapper included

```bash
# Unit tests (offline)
./gradlew testDebugUnitTest --offline

# Release APK
./gradlew assembleRelease --offline
# -> app/build/outputs/apk/release/app-release.apk
```

1. Install the APK, create a form (Login → Journey → Passengers → Payment),
   enable **1-Tap QR Code Pay** (maps to `BHIM/ UPI/ USSD` + `Pay using QR` + `PhonePe UPI`).
2. Tap **Book Now** for single-tab, or **Launch Multi-Slot** for up to 4 parallel slots.
3. At `6/6 Scan QR to Pay`, scan the in-app QR with any UPI app on another phone.
4. Watch the ticket banner: `BOOKED • PNR … (CNF)` or `NOT CONFIRMED • Payment Failed` + Retry.

> **Dry-run tip:** enable Dry-Run/Quick Test in the form to rehearse the full flow
> without triggering a real payment.

---

## ⚠️ Disclaimer

QuickBooking is an independent personal-automation project for educational purposes.
It is **not affiliated with IRCTC, Indian Railways, PhonePe, Paytm, or NPCI**. IRCTC and
related marks belong to their respective owners. Use responsibly and at your own risk;
automation of ticket booking may be subject to IRCTC terms and applicable rules,
especially for tatkal quotas. No credentials, keystores, or payment secrets are stored
in this repository (see `.gitignore`).

## 📄 License

MIT — see [LICENSE](LICENSE).
