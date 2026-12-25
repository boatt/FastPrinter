# 快印 FastPrinter

[简体中文](README.md)  [繁體中文](README-zh-TW.md)  [English](README-en.md)  [日本語](README-ja.md)  [한국어](README-ko.md)

> **手機插上 OTG 線就能直接列印。** 不需要電腦、不需要伺服器、不需要雲端帳號，也不使用 PrintHand / PrinterShare 等。自研 Canon GDI 私有協定驅動，實機出紙驗證；Release APK 僅 **1.8 MB**，冷啟動 **0.22~0.36 秒**。

![Kotlin](https://img.shields.io/badge/Kotlin-2.2.20-7F52FF)  ![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material3-4285F4)  ![SDK](https://img.shields.io/badge/minSdk-26%20%7C%20targetSdk%2035-34A853)  ![APK](https://img.shields.io/badge/Release%20APK-1.8%20MB-00BFA5)  ![Version](https://img.shields.io/badge/version-0.2.0-1E88E5)  ![Catalog](https://img.shields.io/badge/Gutenprint%20Catalog-3566%20models-F57C00)  ![License](https://img.shields.io/badge/License-Apache%202.0-1E88E5)

---

## 為什麼做這個專案

現有的手機列印 App 大多有三個問題：要嘛使用 PrintHand / PrinterShare 等第三方驅動（收費且介面老舊），要嘛介面複雜到老人和小孩根本不會用，要嘛把廠商私有列印協定當成黑盒。而 Canon PIXMA 這類 GDI 機型長期沒有開放標準協定，普通 USB Bulk 發送 ESC/POS 或 PCL 只會吐白紙。

快印從零實作 USB Host 傳輸與 Canon MG2500 的 GDI/BJL 光柵命令流，在實機上完成出紙驗證；再向上抽出統一的驅動抽象，把區域網路網頁列印、手機互傳、微信分享、本機檔案這幾條入口收斂到同一套協定決策鏈。

**設計目標：插上線、點一下、出紙。其餘全部隱藏。**

## 應用截圖

實機截圖（OPPO PKC110，Release 0.2.0）：

<table>
<tr><td><img src="docs/screenshots/home.png" alt="快印首頁" data-type="Image"></td><td><img src="docs/screenshots/preview.png" alt="列印預覽彈窗" data-type="Image"></td></tr>
<tr><td><p>首頁：狀態燈、兩個大卡片、無線列印位址條與極簡導覽</p></td><td><p>列印預覽：白底等比預覽、黑白/彩色與份數、10 秒無操作自動列印</p></td></tr>
<tr><td><img src="docs/screenshots/web-print.png" alt="網頁列印彈窗（已開啟）" data-type="Image"></td><td><img src="docs/screenshots/peer-share.png" alt="手機互傳彈窗" data-type="Image"></td></tr>
<tr><td><p>網頁列印：開啟後顯示區域網路位址，同 Wi-Fi 瀏覽器直接傳檔案</p></td><td><p>手機互傳：發現附近手機、背景接收開關與一鍵傳送</p></td></tr>
<tr><td><img src="docs/screenshots/history.png" alt="列印記錄頁" data-type="Image"></td><td><img src="docs/screenshots/diagnose.png" alt="裝置診斷與相容機型目錄" data-type="Image"></td></tr>
<tr><td><p>列印記錄：待列印 / 列印中 / 已完成 / 失敗分組與一鍵重印</p></td><td><p>裝置診斷：USB 連線資訊、比對驅動與 3566 款機型目錄</p></td></tr>
</table>

## 核心特性

**1. USB OTG 直連，自研 Canon GDI 私有協定**

- 實機驗證機型：**Canon PIXMA MG2500 series**（VID `0x04A9` / PID `0x176D`），真實出紙。
- 完整實作 IVEC XML 作業描述、BJL 光柵命令流、`ESC(b/q/d/t/c/p/P/T/l/v/I/J/L/F`、CMYK 1-bit 與 PackBits RLE 壓縮。
- 插入 USB 自動申請權限並開啟 Bulk 介面；處理 STALL 清除、端點分包對齊，使用者無需任何手動設定。

**2. 面向普通使用者和小孩的極簡介面**

- 首頁只保留「檔案列印」「列印測試頁」兩個 180dp 大卡片，搭配狀態燈與一句話說明。
- 狀態燈如實反映就緒 / 列印中 / 等待連線 / 故障；無廣告、無登入、無彈窗騷擾。

**3. 抽象驅動架構 + 3566 款機型目錄**

- 分層介面：`PrintTransport`、`PageEncoder`、`RasterPage`、`DitherEngine`、`DriverProfile`，新增協定只需實作編碼器並註冊辨識規則。
- 已實作 7 種協定編碼：Canon BJL、ESC/POS、PCL 5（Delta Row 壓縮）、ESC/P2、DPL、PDF/PCLm 直發。
- 內建 Bayer 4×4 / 8×8 與蛇形 EvenTone 抖動引擎；圖片等比白底置中，透明 PNG 合成白底不變黑。
- 機型目錄收錄 **3566 款**，按「實機驗證 / 同系列相近 / 標準協定 / 目錄收錄」如實標註相容等級，不把「收錄」冒充「已支援」。

**4. 區域網路網頁列印**

- 開啟後在本機 `8080..8089` 起 HTTP 服務，同一 Wi-Fi 下任意手機/電腦瀏覽器開啟位址即可選檔案列印。
- 支援 `multipart/form-data` 上傳 PDF / 圖片 / 文字；首頁標題下顯示精簡無線位址條（綠點 + 開關狀態 + 複製 + 關閉）。
- 前景服務 + CPU/Wi-Fi 喚醒鎖 + 定時續鎖，鎖屏狀態下依然可存取網頁並發起列印。

**5. 手機互傳**

- 區域網路內兩台都裝了快印的手機：UDP 廣播發現（埠 19876）+ HTTP 檔案傳輸（18080..18089）。
- 未連印表機的手機選擇對方傳送，接收方彈窗「接受 / 拒絕」，**10 秒不操作自動接受並列印**；點擊彈窗外視為拒絕。
- 持久化開關，預設關閉，不廣播、不持鎖。

**6. 微信 / 系統分享直接列印**

- 註冊 `VIEW`、`SEND`、`SEND_MULTIPLE`，微信裡「用其他應用程式開啟」或「分享」圖片 / PDF / TXT 直接進入快印。
- 微信暫存 Uri 立即複製到應用程式私有目錄，避免背景讀取失效；分享 Intent 一次性消費，防止重建重複匯入。

**7. 鎖屏保活與列印佇列**

- `PARTIAL_WAKE_LOCK` + 高效能 `WifiLock` + 30 秒續鎖 + `specialUse` 前景服務。
- 開機廣播、應用升級、5 分鐘看門狗自動恢復網頁列印與互傳服務；提供 ColorOS / vivo 電池最佳化與背景執行設定直達入口。
- Room 持久化列印佇列，支援待列印、列印中、已完成、失敗分組與一鍵取消，歷史記錄最多保留 1000 條。

**8. 列印預覽，防誤打**

- 無論是選檔案、點「列印測試頁」、微信分享、網頁列印還是手機互傳，真正出紙前都會先顯示列印預覽頁：白底紙張等比展示第一頁內容、黑白/彩色與份數。
- **10 秒無操作自動開始列印**；點「立即列印」馬上出紙，點「取消」/ 返回 / 點外部則取消本次任務。
- 獨立設定頁提供「列印預覽」開關，預設開啟，關閉後恢復直接列印，偏好持久化保存。

**9. 17 種語言，App 與網頁同步切換**

- 設定頁「介面語言」支援簡體中文、繁體中文、英語、日語、韓語、印尼語、越南語、泰語、馬來語、西班牙語、葡萄牙語、法語、德語、俄語、義大利語、印地語、荷蘭語，切換後立即生效並持久化。
- 區域網路網頁列印頁右上角提供同樣的 17 種語言選擇器，自動比對瀏覽器語言並記住選擇；錯誤提示也隨語言在地化。

**10. 極致輕量**

| 指標 | 快印 Release 0.2.0 | 說明 |
| --- | --- | --- |
| APK 體積 | **1.8 MB**（1 個 dex） | R8 + 資源壓縮 + ABI 收窄 |
| 冷啟動 TTID | **220~362 ms** | 測試機型 OPPO PKC110 |
| 真實原始碼 | 780 KB / 8357 行 | 不含建置快取 |
| 單元測試 | 36 個全綠 | 編碼器、抖動、協定解析、互傳、匯入、預覽計時 |

## 架構

```mermaid
flowchart LR
  A[首頁檔案 / 測試頁] --> B[ProbeViewModel]
  C[區域網路網頁 POST /print] --> B
  D[手機互傳 POST /offer] --> B
  E[微信與系統分享] --> B
  B --> F[Room 列印佇列]
  F --> G[PrintForegroundService]
  G --> H[DriverRegistry 協定決策]
  H --> I[PrinterCatalog 3566 款]
  H --> J[PageEncoder 光柵 / PDF]
  J --> K[PrintTransport USB Bulk]
  K --> L[Canon MG2500 等印表機]
```

關鍵目錄：

```text
app/src/main/java/com/zoro/mobileprinter/
├── core/
│   ├── driver/
│   │   ├── api/           # PrintTransport / PageEncoder / RasterPage / DitherEngine / DriverProfile
│   │   ├── catalog/       # Gutenprint 機型事實庫解析與檢索
│   │   ├── encoders/      # CanonBjl / EscPos / Pcl / EscP2 / Dpl / PdfPassThrough
│   │   ├── raster/        # Bayer / EvenTone 抖動
│   │   ├── transport/     # UsbBulkTransport
│   │   ├── ProtocolResolver.kt / DriverRegistry.kt / ProtocolDriver.kt
│   ├── i18n/              # 17 種語言列舉與 Locale 切換
│   ├── keepalive/         # 喚醒鎖、看門狗、開機恢復
│   ├── peer/              # UDP 發現、HTTP 傳輸、自動接受
│   ├── render/            # SAF / PdfRenderer / 圖片降採樣與白底合成
│   ├── settings/          # SharedPreferences 持久化設定
│   ├── share/             # 微信暫存 Uri 匯入
│   ├── usb/               # UsbPrinterManager
│   └── web/               # LanPrintServer
├── data/db/               # Room 列印佇列與遷移
├── service/               # 前景服務與佇列調度
└── ui/                    # Compose 首頁、設定頁、歷史、診斷、預覽與互傳彈窗
```

## 驅動支援矩陣

| 驅動家族 | 編碼器 | 相容等級 | 狀態 |
| --- | --- | --- | --- |
| Canon BJL（MG2500 / MG2400 家族） | `CanonBjlEncoder` | VERIFIED / FAMILY | MG2500 實機出紙驗證；同能力表機型相近 |
| ESC/POS | `EscPosEncoder` | STANDARD | 公開標準協定，已實作抖動與光柵 |
| PCL 5 | `PclEncoder` | STANDARD | Delta Row 壓縮 |
| ESC/P2 | `EscP2Encoder` | STANDARD | 已實作 |
| DPL | `DplEncoder` | STANDARD | 已實作 |
| PDF / PCLm 直發 | `PdfPassThroughEncoder` | STANDARD | 已實作 |
| 熱昇華 / Lexmark / PostScript | — | CATALOG | 目錄收錄，驅動尚未開放 |

> 相容等級說明：**VERIFIED** 為實機驗證；**FAMILY** 為同系列相近；**STANDARD** 為公開標準協定實作，尚未逐機型實機驗證；**CATALOG** 僅表示機型事實庫收錄。歡迎帶裝置來提 PR 驗證更多型號。

## 快速開始

環境需求：JDK 17、Android SDK 36、Android Studio（AGP 8.12）、`minSdk 26`。

```bash
# Debug 建置
./gradlew assembleDebug

# 建置並透過 adb 安裝到已連接裝置
./gradlew installDebug
# 或使用專案內建腳本（自動從 ANDROID_HOME / PATH 尋找 adb；也可 ADB=/path/to/adb 指定）
./install-debug.sh

# Release 建置（R8 + 資源壓縮 + 簽章）
./gradlew assembleRelease

# 產出按真實 versionName 命名的包：release/FastPrinter-v<versionName>.apk
./gradlew releaseApkWithVersion
```

Release 簽章需在 `local.properties` 設定（該檔已被 `.gitignore` 忽略），或使用同名環境變數：

```properties
KEYSTORE_PASSWORD=...
KEY_PASSWORD=...
KEY_ALIAS=fastprinter
```

使用步驟：

1. 用 OTG 轉接頭連接手機與印表機，打開印表機電源。
2. 打開快印，權限彈窗點允許；首頁狀態燈變為「可以列印」。
3. 點「列印測試頁」或「檔案列印」選擇圖片 / PDF / TXT，先看一下列印預覽頁；10 秒不操作自動開始列印，也可點「立即列印」或「取消」。
4. 需要網頁列印時，點首頁「無線列印」開關並複製位址，同一 Wi-Fi 下用瀏覽器開啟。
5. 兩台手機互傳時，雙方都打開「手機互傳」開關，選擇附近裝置傳送即可。

## 合規聲明

- 本專案**沒有**反編譯 PrinterShare / PrintHand，**沒有**擷取或重用其私有協定與程式碼。
- 機型目錄的事實性欄位（型號名稱、廠商、驅動家族、IEEE1284 裝置描述）取自 [Gutenprint](https://gutenprint.sourceforge.io/) 官方公開機型 XML（GPL-2.0+），僅使用事實資料，不含其 GPL 原始碼；出處與致謝已保留在 `NOTICE` 中。
- Canon MG2500 的命令流基於公開技術資料獨立實作，僅用於個人與合法裝置互通場景。

## Roadmap

- 更多機型實機驗證與能力表補充（歡迎提交裝置日誌與測試報告）
- 藍牙列印、Wi-Fi Direct、IPP Everywhere
- Baseline Profile / Startup Profile 進一步優化中低端機冷啟動
- 多頁 PDF 排版與黑白/彩色獨立控制

## 貢獻

歡迎 Issue 與 PR：新增機型驗證記錄、補充標準協定編碼器、改進極簡互動、修復相容性問題。提交印表機適配時請附上 VID/PID、裝置描述符與診斷頁截圖。

## LEGAL STUFF

快印 FastPrinter 是 Copyright © 2026 by zhoutao and the FastPrinter contributors。

本專案的機型目錄事實資料取自 [Gutenprint](https://gutenprint.sourceforge.io/) 官方公開機型 XML（Copyright © Gutenprint contributors，GPL-2.0-or-later），僅使用型號名稱、廠商、驅動家族與 IEEE 1284 裝置描述等事實欄位，不含其 GPL 原始碼。

許可與致謝格式參考 [Gutenprint Printer Application](https://github.com/OpenPrinting/gutenprint-printer-app) 的 LEGAL STUFF：

> The Gutenprint Printer Application is Copyright © 2020 by Till Kamppeter.
> It is derived from the HP PCL Printer Application, a first working model of a raster Printer Application using PAPPL. It is available here:
> https://github.com/michaelrsweet/hp-printer-app
> The HP PCL Printer Application is Copyright © 2019-2020 by Michael R Sweet.

This software is licensed under the Apache License Version 2.0 with an exception to allow linking against GPL2/LGPL2 software (like older versions of CUPS). See the files `LICENSE` and `NOTICE` for more information.
