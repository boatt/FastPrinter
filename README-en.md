# FastPrinter

[简体中文](README.md)  [繁體中文](README-zh-TW.md)  [English](README-en.md)  [日本語](README-ja.md)  [한국어](README-ko.md)

> **Plug your phone into the printer with an OTG cable and print.** No PC, no server, no cloud account, and no PrintHand / PrinterShare. Custom Canon GDI protocol driver verified on real hardware; release APK is only **1.8 MB** with a **0.22–0.36 s** cold start.

![Kotlin](https://img.shields.io/badge/Kotlin-2.2.20-7F52FF)  ![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material3-4285F4)  ![SDK](https://img.shields.io/badge/minSdk-26%20%7C%20targetSdk%2035-34A853)  ![APK](https://img.shields.io/badge/Release%20APK-1.8%20MB-00BFA5)  ![Version](https://img.shields.io/badge/version-0.2.0-1E88E5)  ![Catalog](https://img.shields.io/badge/Gutenprint%20Catalog-3566%20models-F57C00)  ![License](https://img.shields.io/badge/License-Apache%202.0-1E88E5)

---

## Why this project

Most mobile printing apps have one of three problems: they depend on paid third-party drivers such as PrintHand / PrinterShare, their UI is too complex for children or elderly users, or they treat vendor-private protocols as a black box. Canon PIXMA GDI models have no open standard protocol — sending plain ESC/POS or PCL over USB Bulk only produces blank pages.

FastPrinter implements USB Host transfer and the Canon MG2500 GDI/BJL raster command stream from scratch, verified on real hardware, then abstracts a unified driver layer. Local files, web printing, phone-to-phone transfer, and WeChat sharing all converge on the same protocol decision chain.

**Design goal: plug in, tap once, print. Everything else stays hidden.**

## Screenshots

Real device screenshots (OPPO PKC110, Release 0.2.0):

<table>
<tr><td><img src="docs/screenshots/home.png" alt="Home" data-type="Image"></td><td><img src="docs/screenshots/preview.png" alt="Print preview" data-type="Image"></td></tr>
<tr><td><p>Home: status light, two large cards, wireless address banner and minimal navigation</p></td><td><p>Print preview: white-background fit preview, color/copies and 10-second auto print</p></td></tr>
<tr><td><img src="docs/screenshots/web-print.png" alt="Web printing" data-type="Image"></td><td><img src="docs/screenshots/peer-share.png" alt="Phone-to-phone" data-type="Image"></td></tr>
<tr><td><p>Web printing: LAN address shown after enabling, send files from any browser on the same Wi-Fi</p></td><td><p>Phone-to-phone: nearby devices, background receive switch and one-tap send</p></td></tr>
<tr><td><img src="docs/screenshots/history.png" alt="Print history" data-type="Image"></td><td><img src="docs/screenshots/diagnose.png" alt="Diagnostics" data-type="Image"></td></tr>
<tr><td><p>History: pending / printing / done / failed tabs with reprint</p></td><td><p>Diagnostics: USB info, matched driver and the 3566-model catalog</p></td></tr>
</table>

## Key features

**1. USB OTG direct printing with custom Canon GDI protocol**

- Verified on real hardware: **Canon PIXMA MG2500 series** (VID `0x04A9` / PID `0x176D`).
- Full IVEC XML job description, BJL raster command stream, `ESC(b/q/d/t/c/p/P/T/l/v/I/J/L/F`, CMYK 1-bit and PackBits RLE.
- Automatic USB permission request and Bulk interface claim on plug-in; STALL clearing and packet alignment handled for you.

**2. Minimal UI for everyone**

- Home shows only two 180dp cards — "Print file" and "Print test page" — plus a status light and a one-line hint.
- Status light honestly reflects ready / printing / waiting / fault. No ads, no sign-in, no pop-up nagging.

**3. Abstract driver architecture + 3566-model catalog**

- Layered interfaces: `PrintTransport`, `PageEncoder`, `RasterPage`, `DitherEngine`, `DriverProfile`. Adding a protocol means implementing an encoder and registering match rules.
- 7 protocol encoders: Canon BJL, ESC/POS, PCL 5 (Delta Row), ESC/P2, DPL, PDF/PCLm pass-through.
- Bayer 4×4 / 8×8 and serpentine EvenTone dithering; images are fit on white with transparent PNGs composited onto white.
- 3566 catalog models labeled honestly as verified / same family / open standard / catalog only — catalog inclusion is never presented as "supported".

**4. LAN web printing**

- Starts a local HTTP server on `8080..8089`; any phone, tablet or PC on the same Wi-Fi can open the address and print files.
- `multipart/form-data` upload for PDF / images / text; a compact wireless banner appears under the app title (green dot + state + copy + close).
- Foreground service + CPU/Wi-Fi wake locks with periodic renewal keep web access alive with the screen off.

**5. Phone-to-phone transfer**

- Two phones with FastPrinter on the same Wi-Fi: UDP discovery (port 19876) + HTTP transfer (18080..18089).
- A phone without a printer picks a nearby device and sends a file; the receiver gets an Accept / Reject dialog and **auto-accepts after 10 seconds**; tapping outside rejects.
- Persistent toggle, off by default — no broadcast, no wake lock when disabled.

**6. Direct printing from WeChat / system share**

- Registers `VIEW`, `SEND`, `SEND_MULTIPLE`; open or share an image / PDF / TXT from WeChat into FastPrinter.
- Temporary WeChat Uris are copied immediately into app-private storage; share Intents are consumed once to avoid duplicate imports.

**7. Screen-off keep-alive and print queue**

- `PARTIAL_WAKE_LOCK` + high-performance `WifiLock` + 30 s renewal + `specialUse` foreground service.
- Boot receiver, app upgrade and 5-minute watchdog restore web and peer services; direct shortcuts to ColorOS / vivo battery optimization and background-run settings.
- Room-backed persistent queue with pending / printing / done / failed groups, one-tap cancel and 1000-record cap.

**8. Print preview prevents misprints**

- Every entry point — local file, test page, WeChat share, web printing, phone-to-phone — shows a preview before paper moves: white-background fit preview of page one, color/copies selection.
- **Auto-prints after 10 seconds of inactivity**; "Print now" prints immediately; "Cancel", Back or tapping outside cancels the job.
- The standalone Settings page offers a "Print preview" switch, on by default and persisted.

**9. 17 languages in both the app and the web page**

- Settings → "Interface language" offers Simplified Chinese, Traditional Chinese, English, Japanese, Korean, Indonesian, Vietnamese, Thai, Malay, Spanish, Portuguese, French, German, Russian, Italian, Hindi and Dutch. Changes apply immediately and persist.
- The LAN web page has the same 17-language selector in the top-right, auto-detects the browser language, remembers the choice, and localizes server error messages too.

**10. Ultra-lightweight**

| Metric | FastPrinter Release 0.2.0 | Notes |
| --- | --- | --- |
| APK size | **1.8 MB** (1 dex) | R8 + resource shrinking + ABI filter |
| Cold start TTID | **220–362 ms** | OPPO PKC110 |
| Source size | 780 KB / 8357 lines | excluding build cache |
| Unit tests | 36 passing | encoders, dithering, protocol resolution, peer transfer, import, preview timing |

## Architecture

```mermaid
flowchart LR
  A[Home file / test page] --> B[ProbeViewModel]
  C[LAN web POST /print] --> B
  D[Phone-to-phone POST /offer] --> B
  E[WeChat and system share] --> B
  B --> F[Room print queue]
  F --> G[PrintForegroundService]
  G --> H[DriverRegistry protocol decision]
  H --> I[PrinterCatalog 3566 models]
  H --> J[PageEncoder raster / PDF]
  J --> K[PrintTransport USB Bulk]
  K --> L[Canon MG2500 and other printers]
```

Key directories:

```text
app/src/main/java/com/zoro/mobileprinter/
├── core/
│   ├── driver/
│   │   ├── api/           # PrintTransport / PageEncoder / RasterPage / DitherEngine / DriverProfile
│   │   ├── catalog/       # Gutenprint factual model catalog parser and search
│   │   ├── encoders/      # CanonBjl / EscPos / Pcl / EscP2 / Dpl / PdfPassThrough
│   │   ├── raster/        # Bayer / EvenTone dithering
│   │   ├── transport/     # UsbBulkTransport
│   │   ├── ProtocolResolver.kt / DriverRegistry.kt / ProtocolDriver.kt
│   ├── i18n/              # 17-language enum and Locale switching
│   ├── keepalive/         # wake locks, watchdog, boot restore
│   ├── peer/              # UDP discovery, HTTP transfer, auto-accept
│   ├── render/            # SAF / PdfRenderer / image downsampling and white compositing
│   ├── settings/          # SharedPreferences persistence
│   ├── share/             # WeChat temporary Uri import
│   ├── usb/               # UsbPrinterManager
│   └── web/               # LanPrintServer
├── data/db/               # Room print queue and migrations
├── service/               # foreground service and queue scheduling
└── ui/                    # Compose home, settings page, history, diagnostics, preview and peer dialogs
```

## Driver support matrix

| Driver family | Encoder | Compatible level | Status |
| --- | --- | --- | --- |
| Canon BJL (MG2500 / MG2400 family) | `CanonBjlEncoder` | VERIFIED / FAMILY | MG2500 verified on real hardware; same-capability models nearby |
| ESC/POS | `EscPosEncoder` | STANDARD | Open standard, dithering and raster implemented |
| PCL 5 | `PclEncoder` | STANDARD | Delta Row compression |
| ESC/P2 | `EscP2Encoder` | STANDARD | Implemented |
| DPL | `DplEncoder` | STANDARD | Implemented |
| PDF / PCLm direct | `PdfPassThroughEncoder` | STANDARD | Implemented |
| Dye-sub / Lexmark / PostScript | — | CATALOG | Catalog only, driver not yet open |

> Compatibility levels: **VERIFIED** = verified on real hardware; **FAMILY** = same driver family; **STANDARD** = implemented from an open standard, not tested on every model; **CATALOG** = listed in the factual model catalog only. PRs with device logs and test reports are welcome.

## Quick start

Requirements: JDK 17, Android SDK 36, Android Studio (AGP 8.12), `minSdk 26`.

```bash
# Debug build
./gradlew assembleDebug

# Build and install via adb on a connected device
./gradlew installDebug
# or use the bundled script (finds adb from ANDROID_HOME / PATH; ADB=/path/to/adb also works)
./install-debug.sh

# Release build (R8 + resource shrinking + signing)
./gradlew assembleRelease

# Produce a package named after the real versionName: release/FastPrinter-v<versionName>.apk
./gradlew releaseApkWithVersion
```

Release signing is configured in `local.properties` (gitignored) or via environment variables:

```properties
KEYSTORE_PASSWORD=...
KEY_PASSWORD=...
KEY_ALIAS=fastprinter
```

Usage:

1. Connect the phone and printer with an OTG adapter and power on the printer.
2. Open FastPrinter and allow the USB permission prompt; the status light turns to "Ready to print".
3. Tap "Print test page" or "Print file" and choose an image / PDF / TXT; check the print preview, then wait 10 seconds for auto-print or tap "Print now" / "Cancel".
4. For web printing, enable the wireless switch and copy the address, then open it in a browser on the same Wi-Fi.
5. For phone-to-phone transfer, enable the switch on both phones and pick the nearby device.

## Compliance

- This project **did not** decompile PrinterShare / PrintHand, nor capture or reuse their private protocols or code.
- Factual catalog fields (model name, manufacturer, driver family, IEEE1284 device description) are extracted from [Gutenprint](https://gutenprint.sourceforge.io/) public model XML (GPL-2.0+); only factual data is used, no GPL source code. Attribution is kept in `NOTICE`.
- The Canon MG2500 command stream was implemented independently from public technical references, for personal use and lawful device interoperability.

## Roadmap

- More real-device verifications and capability tables (device logs and test reports welcome)
- Bluetooth printing, Wi-Fi Direct, IPP Everywhere
- Baseline Profile / Startup Profile tuning for low-end devices
- Multi-page PDF layout and independent monochrome/color control

## Contributing

Issues and PRs are welcome: new device verification records, standard protocol encoders, simpler interactions, and compatibility fixes. When submitting a printer adaptation, include VID/PID, device descriptors and a diagnostics screenshot.

## LEGAL STUFF

FastPrinter is Copyright © 2026 by zhoutao and the FastPrinter contributors.

The factual model catalog data is extracted from [Gutenprint](https://gutenprint.sourceforge.io/) official public model XML (Copyright © Gutenprint contributors, GPL-2.0-or-later), using only factual fields such as model names, manufacturers, driver families and IEEE 1284 device descriptions, without its GPL source code.

License and attribution formatting follow the LEGAL STUFF of [Gutenprint Printer Application](https://github.com/OpenPrinting/gutenprint-printer-app):

> The Gutenprint Printer Application is Copyright © 2020 by Till Kamppeter.
> It is derived from the HP PCL Printer Application, a first working model of a raster Printer Application using PAPPL. It is available here:
> https://github.com/michaelrsweet/hp-printer-app
> The HP PCL Printer Application is Copyright © 2019-2020 by Michael R Sweet.

This software is licensed under the Apache License Version 2.0 with an exception to allow linking against GPL2/LGPL2 software (like older versions of CUPS). See the files `LICENSE` and `NOTICE` for more information.
