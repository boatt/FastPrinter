# 快印 FastPrinter

[简体中文](README.md)  [繁體中文](README-zh-TW.md)  [English](README-en.md)  [日本語](README-ja.md)  [한국어](README-ko.md)

> **OTG ケーブルでスマホとプリンターをつなぐだけですぐ印刷。** PC もサーバーもクラウドアカウントも不要、PrintHand / PrinterShare も使いません。自作 Canon GDI 独自プロトコルドライバーを実機で検証済み。Release APK はわずか **1.8 MB**、コールドスタート **0.22〜0.36 秒**。

![Kotlin](https://img.shields.io/badge/Kotlin-2.2.20-7F52FF)  ![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material3-4285F4)  ![SDK](https://img.shields.io/badge/minSdk-26%20%7C%20targetSdk%2035-34A853)  ![APK](https://img.shields.io/badge/Release%20APK-1.8%20MB-00BFA5)  ![Version](https://img.shields.io/badge/version-0.2.0-1E88E5)  ![Catalog](https://img.shields.io/badge/Gutenprint%20Catalog-3566%20models-F57C00)  ![License](https://img.shields.io/badge/License-Apache%202.0-1E88E5)

---

## このプロジェクトを作った理由

従来のスマホ印刷アプリには次のどれかの問題があります。PrintHand / PrinterShare などの有料サードパーティ製ドライバーに依存している、高齢者や子どもには難しい複雑な UI、あるいはメーカー独自プロトコルをブラックボックス扱いしていることです。Canon PIXMA の GDI 機種には公開標準プロトコルがなく、USB Bulk で ESC/POS や PCL を送っても白紙が出るだけでした。

快印は USB Host 転送と Canon MG2500 の GDI/BJL ラスターコマンド列をゼロから実装し、実機での出紙を確認しました。その上で統一されたドライバー抽象層を切り出し、ローカルファイル・Web 印刷・端末間送信・WeChat 共有の入口をすべて同じプロトコル判定チェーンに集約しています。

**設計目標：つないで、タップして、出紙。それ以外はすべて隠す。**

## アプリのスクリーンショット

実機スクリーンショット（OPPO PKC110、Release 0.2.0）：

<table>
<tr><td><img src="docs/screenshots/home.png" alt="ホーム" data-type="Image"></td><td><img src="docs/screenshots/preview.png" alt="印刷プレビュー" data-type="Image"></td></tr>
<tr><td><p>ホーム：ステータスライト、2 つの大きなカード、無線印刷アドレスバー、最小限のナビゲーション</p></td><td><p>印刷プレビュー：白背景で等比表示、モノクロ/カラーと部数、10 秒無操作で自動印刷</p></td></tr>
<tr><td><img src="docs/screenshots/web-print.png" alt="Web 印刷" data-type="Image"></td><td><img src="docs/screenshots/peer-share.png" alt="端末間送信" data-type="Image"></td></tr>
<tr><td><p>Web 印刷：有効化後に LAN アドレスを表示、同じ Wi-Fi のブラウザから直接送信</p></td><td><p>端末間送信：近くの端末を検出、バックグラウンド受信スイッチ、ワンタップ送信</p></td></tr>
<tr><td><img src="docs/screenshots/history.png" alt="印刷履歴" data-type="Image"></td><td><img src="docs/screenshots/diagnose.png" alt="端末診断" data-type="Image"></td></tr>
<tr><td><p>印刷履歴：待機中 / 印刷中 / 完了 / 失敗のタブと再印刷</p></td><td><p>端末診断：USB 情報、一致ドライバー、3566 機種のカタログ</p></td></tr>
</table>

## 主な機能

**1. USB OTG 直結・自作 Canon GDI 独自プロトコル**

- 実機検証済み：**Canon PIXMA MG2500 series**（VID `0x04A9` / PID `0x176D`）。
- IVEC XML ジョブ記述、BJL ラスターコマンド列、`ESC(b/q/d/t/c/p/P/T/l/v/I/J/L/F`、CMYK 1-bit、PackBits RLE 圧縮を完全実装。
- 挿入時に USB 権限を自動要求し Bulk インターフェースを開設。STALL 解除やパケット境界の調整も自動で行います。

**2. だれでも使えるシンプルな UI**

- ホームには「ファイル印刷」「テストページ」の 180dp カード 2 枚と、ステータスライト、ひと言の案内だけ。
- ステータスライトが準備完了 / 印刷中 / 接続待ち / 故障を正直に示します。広告・ログイン・しつこいポップアップはありません。

**3. 抽象ドライバー構成 + 3566 機種カタログ**

- 階層化インターフェース：`PrintTransport`、`PageEncoder`、`RasterPage`、`DitherEngine`、`DriverProfile`。新しいプロトコルはエンコーダーと認識ルールを追加するだけ。
- 7 種のプロトコルエンコーダー：Canon BJL、ESC/POS、PCL 5（Delta Row 圧縮）、ESC/P2、DPL、PDF/PCLm 直接転送。
- Bayer 4×4 / 8×8 とスネーク型 EvenTone ディザリング。画像は白背景に等比中央配置、透過 PNG も白背景に合成して黒くなりません。
- 3566 機種を「実機検証 / 同ファミリー / 標準プロトコル / カタログ収録」と正直に分類し、「収録」を「対応」とは呼びません。

**4. LAN Web 印刷**

- 端末内で `8080..8089` に HTTP サーバーを起動。同じ Wi-Fi のスマホ・タブレット・PC のブラウザからアドレスを開いて印刷できます。
- `multipart/form-data` で PDF / 画像 / テキストをアップロード。ホームのタイトル下にコンパクトな無線アドレスバー（緑ドット + 状態 + コピー + 閉じる）を表示。
- フォアグラウンドサービス + CPU/Wi-Fi ウェイクロックの定期更新により、画面ロック中も Web アクセスと印刷が継続します。

**5. 端末間送信**

- 同じ Wi-Fi で快印を入れた 2 台のスマホ：UDP ブロードキャスト検出（ポート 19876）+ HTTP 転送（18080..18089）。
- プリンターのない端末から相手を選んで送信すると、受信側に「受け取る / 断る」ダイアログが表示され、**10 秒無操作で自動受け取り＆印刷**。ダイアログの外をタップすると拒否になります。
- 設定は永続化され、既定はオフ。オフ時はブロードキャストもウェイクロックも発生しません。

**6. WeChat / システム共有から直接印刷**

- `VIEW`、`SEND`、`SEND_MULTIPLE` を登録。WeChat で「他のアプリで開く」または「共有」から画像 / PDF / TXT を直接渡せます。
- WeChat の一時 Uri は即座にアプリ専用ディレクトリへコピーし、共有 Intent は一度だけ消費して重複読み込みを防ぎます。

**7. 画面オフ時の常駐と印刷キュー**

- `PARTIAL_WAKE_LOCK` + 高性能 `WifiLock` + 30 秒ごとの更新 + `specialUse` フォアグラウンドサービス。
- 起動時・アプリ更新時・5 分ごとのウォッチドッグで Web 印刷と端末間送信を自動復旧。ColorOS / vivo の電池最適化・バックグラウンド実行設定へ直接移動できます。
- Room 永続キューで待機中 / 印刷中 / 完了 / 失敗をグループ管理、一括キャンセル対応、履歴は最大 1000 件。

**8. 誤印刷を防ぐ印刷プレビュー**

- ファイル選択・テストページ・WeChat 共有・Web 印刷・端末間送信のどの入口でも、出紙前にプレビューを表示：1 ページ目を白背景で等比表示し、モノクロ/カラーと部数を確認できます。
- **10 秒無操作で自動印刷**。「今すぐ印刷」で即座に出紙、「キャンセル」/ 戻る / 外側タップでジョブをキャンセル。
- 独立した設定ページに「印刷プレビュー」スイッチ（既定オン、設定を永続保存）。

**9. 17 言語に対応（アプリと Web ページで同期）**

- 設定ページの「表示言語」で簡体字中国語・繁体字中国語・英語・日本語・韓国語・インドネシア語・ベトナム語・タイ語・マレー語・スペイン語・ポルトガル語・フランス語・ドイツ語・ロシア語・イタリア語・ヒンディー語・オランダ語を即時切替・永続保存。
- LAN Web 印刷ページの右上にも同じ 17 言語のセレクターがあり、ブラウザ言語を自動判定し選択を記憶。サーバー側のエラー文言も言語に合わせて表示されます。

**10. 極めて軽量**

| 指標 | 快印 Release 0.2.0 | 備考 |
| --- | --- | --- |
| APK サイズ | **1.8 MB**（dex 1 個） | R8 + リソース圧縮 + ABI 絞り込み |
| コールドスタート TTID | **220〜362 ms** | OPPO PKC110 で計測 |
| 実ソース規模 | 780 KB / 8357 行 | ビルドキャッシュ除外 |
| 単体テスト | 36 件すべて成功 | エンコーダー、ディザリング、プロトコル判定、端末間送信、取込、プレビュー計時 |

## アーキテクチャ

```mermaid
flowchart LR
  A[ホームのファイル / テストページ] --> B[ProbeViewModel]
  C[LAN Web POST /print] --> B
  D[端末間送信 POST /offer] --> B
  E[WeChat とシステム共有] --> B
  B --> F[Room 印刷キュー]
  F --> G[PrintForegroundService]
  G --> H[DriverRegistry プロトコル判定]
  H --> I[PrinterCatalog 3566 機種]
  H --> J[PageEncoder ラスター / PDF]
  J --> K[PrintTransport USB Bulk]
  K --> L[Canon MG2500 など]
```

主なディレクトリ：

```text
app/src/main/java/com/zoro/mobileprinter/
├── core/
│   ├── driver/
│   │   ├── api/           # PrintTransport / PageEncoder / RasterPage / DitherEngine / DriverProfile
│   │   ├── catalog/       # Gutenprint 機種事実データの解析と検索
│   │   ├── encoders/      # CanonBjl / EscPos / Pcl / EscP2 / Dpl / PdfPassThrough
│   │   ├── raster/        # Bayer / EvenTone ディザリング
│   │   ├── transport/     # UsbBulkTransport
│   │   ├── ProtocolResolver.kt / DriverRegistry.kt / ProtocolDriver.kt
│   ├── i18n/              # 17 言語列挙と Locale 切替
│   ├── keepalive/         # ウェイクロック、ウォッチドッグ、起動時復旧
│   ├── peer/              # UDP 検出、HTTP 転送、自動受取
│   ├── render/            # SAF / PdfRenderer / 画像縮小と白背景合成
│   ├── settings/          # SharedPreferences 永続化
│   ├── share/             # WeChat 一時 Uri の取込
│   ├── usb/               # UsbPrinterManager
│   └── web/               # LanPrintServer
├── data/db/               # Room 印刷キューとマイグレーション
├── service/               # フォアグラウンドサービスとキュー制御
└── ui/                    # Compose ホーム、設定ページ、履歴、診断、プレビュー、端末間ダイアログ
```

## ドライバー対応マトリクス

| ドライバーファミリー | エンコーダー | 互換レベル | 状態 |
| --- | --- | --- | --- |
| Canon BJL（MG2500 / MG2400 ファミリー） | `CanonBjlEncoder` | VERIFIED / FAMILY | MG2500 実機出紙検証、同能力表機種が近い |
| ESC/POS | `EscPosEncoder` | STANDARD | 公開標準、ディザリングとラスター実装済み |
| PCL 5 | `PclEncoder` | STANDARD | Delta Row 圧縮 |
| ESC/P2 | `EscP2Encoder` | STANDARD | 実装済み |
| DPL | `DplEncoder` | STANDARD | 実装済み |
| PDF / PCLm 直接転送 | `PdfPassThroughEncoder` | STANDARD | 実装済み |
| 昇華型 / Lexmark / PostScript | — | CATALOG | カタログ収録のみ、ドライバー未公開 |

> 互換レベル：**VERIFIED** = 実機出紙検証済み、**FAMILY** = 同ファミリー、**STANDARD** = 公開標準に基づく実装（全機種実測ではない）、**CATALOG** = 事実データのカタログ収録のみ。実機ログとテスト報告付きの PR を歓迎します。

## クイックスタート

必要環境：JDK 17、Android SDK 36、Android Studio（AGP 8.12）、`minSdk 26`。

```bash
# Debug ビルド
./gradlew assembleDebug

# ビルドして接続中の端末に adb インストール
./gradlew installDebug
# または同梱スクリプト（ANDROID_HOME / PATH から adb を検出、ADB=/path/to/adb も可）
./install-debug.sh

# Release ビルド（R8 + リソース圧縮 + 署名）
./gradlew assembleRelease

# 実際の versionName を含む名前で出力：release/FastPrinter-v<versionName>.apk
./gradlew releaseApkWithVersion
```

Release 署名は `local.properties`（`.gitignore` 済み）または同名の環境変数で設定します：

```properties
KEYSTORE_PASSWORD=...
KEY_PASSWORD=...
KEY_ALIAS=fastprinter
```

使い方：

1. OTG アダプターでスマホとプリンターを接続し、プリンターの電源を入れます。
2. 快印を開いて USB 権限を許可すると、ステータスライトが「印刷できます」になります。
3. 「テストページ」または「ファイル印刷」で画像 / PDF / TXT を選び、プレビューを確認します。10 秒無操作で自動印刷、または「今すぐ印刷」/「キャンセル」をタップ。
4. Web 印刷はホームの無線スイッチを有効にしてアドレスをコピーし、同じ Wi-Fi のブラウザで開きます。
5. 端末間送信は両方のスマホでスイッチを入れ、近くの端末を選んで送信します。

## コンプライアンス

- 本プロジェクトは PrinterShare / PrintHand を**逆コンパイルしておらず**、その独自プロトコルやコードを取得・再利用してもいません。
- カタログの事実項目（機種名、メーカー、ドライバーファミリー、IEEE1284 デバイス記述）は [Gutenprint](https://gutenprint.sourceforge.io/) の公開機種 XML（GPL-2.0+）から抽出したもので、GPL ソースコードは含みません。出典と謝辞は `NOTICE` に記載しています。
- Canon MG2500 のコマンド列は公開技術資料に基づき独自に実装しており、個人利用および合法的な機器相互運用のみを目的としています。

## Roadmap

- さらなる機種の実機検証と能力表の補充（デバイスログ・テスト報告歓迎）
- Bluetooth 印刷、Wi-Fi Direct、IPP Everywhere
- 低価格端末向け Baseline Profile / Startup Profile のさらなる最適化
- 複数ページ PDF レイアウトとモノクロ/カラーの個別制御

## コントリビュート

Issue と PR を歓迎します：新規機種の検証記録、標準プロトコルエンコーダー、より簡単な操作、互換性修正。プリンター対応を投稿する際は VID/PID、デバイス記述子、診断ページのスクリーンショットを添付してください。

## LEGAL STUFF

快印 FastPrinter は Copyright © 2026 by zhoutao and the FastPrinter contributors。

本プロジェクトの機種カタログ事実データは [Gutenprint](https://gutenprint.sourceforge.io/) 公式公開機種 XML（Copyright © Gutenprint contributors、GPL-2.0-or-later）から抽出しており、機種名・メーカー・ドライバーファミリー・IEEE 1284 デバイス記述などの事実項目のみを使用し、GPL ソースコードは含みません。

ライセンスおよび謝辞の書式は [Gutenprint Printer Application](https://github.com/OpenPrinting/gutenprint-printer-app) の LEGAL STUFF を参考にしています：

> The Gutenprint Printer Application is Copyright © 2020 by Till Kamppeter.
> It is derived from the HP PCL Printer Application, a first working model of a raster Printer Application using PAPPL. It is available here:
> https://github.com/michaelrsweet/hp-printer-app
> The HP PCL Printer Application is Copyright © 2019-2020 by Michael R Sweet.

This software is licensed under the Apache License Version 2.0 with an exception to allow linking against GPL2/LGPL2 software (like older versions of CUPS). See the files `LICENSE` and `NOTICE` for more information.
