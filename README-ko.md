# 快印 FastPrinter

[简体中文](README.md)  [繁體中文](README-zh-TW.md)  [English](README-en.md)  [日本語](README-ja.md)  [한국어](README-ko.md)

> **OTG 케이블로 휴대폰과 프린터를 연결하면 바로 인쇄됩니다.** PC도, 서버도, 클라우드 계정도 필요 없고 PrintHand / PrinterShare도 사용하지 않습니다. 자체 개발 Canon GDI 전용 프로토콜 드라이버를 실제 기기에서 검증했으며, Release APK는 **1.8 MB**, 콜드 스타트 **0.22~0.36초**입니다.

![Kotlin](https://img.shields.io/badge/Kotlin-2.2.20-7F52FF)  ![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material3-4285F4)  ![SDK](https://img.shields.io/badge/minSdk-26%20%7C%20targetSdk%2035-34A853)  ![APK](https://img.shields.io/badge/Release%20APK-1.8%20MB-00BFA5)  ![Version](https://img.shields.io/badge/version-0.2.0-1E88E5)  ![Catalog](https://img.shields.io/badge/Gutenprint%20Catalog-3566%20models-F57C00)  ![License](https://img.shields.io/badge/License-Apache%202.0-1E88E5)

---

## 이 프로젝트를 만든 이유

기존 모바일 인쇄 앱은대체로 세 가지 문제 중 하나를 갖습니다. PrintHand / PrinterShare 같은 유료 서드파티 드라이버에 의존하거나, 어린이와 노인이 쓰기엔 너무 복잡한 UI를 가지고 있거나, 제조사 전용 프로토콜을 블랙박스로 취급합니다. Canon PIXMA GDI 모델은 공개 표준 프로토콜이 없어 USB Bulk로 ESC/POS나 PCL을 보내면 빈 종이만 나옵니다.

쾌인은 USB Host 전송과 Canon MG2500의 GDI/BJL 래스터 명령 스트림을 처음부터 구현해 실제 기기에서 출지를 검증했고, 그 위에 통합 드라이버 추상층을 두어 로컬 파일·웹 인쇄·휴대폰 간 전송·WeChat 공유 입력을 모두 동일한 프로토콜 결정 체인으로 모았습니다.

**설계 목표: 연결하고, 한 번 누르고, 종이가 나온다. 나머지는 모두 숨긴다.**

## 앱 스크린샷

실제 기기 스크린샷(OPPO PKC110, Release 0.2.0):

<table>
<tr><td><img src="docs/screenshots/home.png" alt="홈" data-type="Image"></td><td><img src="docs/screenshots/preview.png" alt="인쇄 미리보기" data-type="Image"></td></tr>
<tr><td><p>홈: 상태등, 두 개의 큰 카드, 무선 인쇄 주소 바와 최소한의 탐색</p></td><td><p>인쇄 미리보기: 흰 배경 비율 유지 미리보기, 흑백/컬러 및 부수, 10초 무조작 자동 인쇄</p></td></tr>
<tr><td><img src="docs/screenshots/web-print.png" alt="웹 인쇄" data-type="Image"></td><td><img src="docs/screenshots/peer-share.png" alt="휴대폰 간 전송" data-type="Image"></td></tr>
<tr><td><p>웹 인쇄: 켜면 LAN 주소를 표시, 같은 Wi-Fi 브라우저에서 바로 파일 전송</p></td><td><p>휴대폰 간 전송: 주변 기기 검색, 백그라운드 수신 스위치, 원탭 전송</p></td></tr>
<tr><td><img src="docs/screenshots/history.png" alt="인쇄 기록" data-type="Image"></td><td><img src="docs/screenshots/diagnose.png" alt="기기 진단" data-type="Image"></td></tr>
<tr><td><p>인쇄 기록: 대기 중 / 인쇄 중 / 완료 / 실패 탭과 다시 인쇄</p></td><td><p>기기 진단: USB 정보, 일치 드라이버, 3566개 기종 카탈로그</p></td></tr>
</table>

## 핵심 기능

**1. USB OTG 직결 · 자체 개발 Canon GDI 전용 프로토콜**

- 실제 기기 검증: **Canon PIXMA MG2500 series**(VID `0x04A9` / PID `0x176D`).
- IVEC XML 작업 기술, BJL 래스터 명령 스트림, `ESC(b/q/d/t/c/p/P/T/l/v/I/J/L/F`, CMYK 1-bit, PackBits RLE 압축을 완전 구현.
- 연결 시 USB 권한을 자동 요청하고 Bulk 인터페이스를 엽니다. STALL 해제와 패킷 정렬도 자동 처리됩니다.

**2. 누구나 쉽게 쓰는 극단적 단순 UI**

- 홈에는 「파일 인쇄」「테스트 페이지」 180dp 카드 2개와 상태등, 한 줄 안내만 있습니다.
- 상태등이 준비됨 / 인쇄 중 / 연결 대기 / 고장을 정직하게 표시합니다. 광고·로그인·성가신 팝업이 없습니다.

**3. 추상 드라이버 구조 + 3566개 기종 카탈로그**

- 계층화 인터페이스: `PrintTransport`, `PageEncoder`, `RasterPage`, `DitherEngine`, `DriverProfile`. 새 프로토콜은 인코더와 인식 규칙만 추가하면 됩니다.
- 7종 프로토콜 인코더: Canon BJL, ESC/POS, PCL 5(Delta Row 압축), ESC/P2, DPL, PDF/PCLm 직접 전송.
- Bayer 4×4 / 8×8 및 뱀형 EvenTone 디더링. 이미지는 흰 배경에 비율 유지 중앙 배치, 투명 PNG도 흰 배경에 합성되어 검게 변하지 않습니다.
- 3566개 기종을 「실기 검증 / 동일 계열 / 표준 프로토콜 / 카탈로그 수록」으로 정직하게 구분하며, 「수록」을 「지원」으로 표시하지 않습니다.

**4. LAN 웹 인쇄**

- 기기 내부 `8080..8089`에 HTTP 서버를 띄워 같은 Wi-Fi의 휴대폰·태블릿·PC 브라우저에서 주소를 열어 인쇄합니다.
- `multipart/form-data`로 PDF / 이미지 / 텍스트 업로드. 홈 제목 아래에 간결한 무선 주소 바(초록 점 + 상태 + 복사 + 닫기)가 표시됩니다.
- 포그라운드 서비스 + CPU/Wi-Fi 웨이크락 주기적 갱신으로 화면이 꺼져 있어도 웹 접근과 인쇄가 유지됩니다.

**5. 휴대폰 간 전송**

- 같은 Wi-Fi에서 쾌인을 설치한 두 대의 휴대폰: UDP 브로드캐스트 검색(포트 19876) + HTTP 전송(18080..18089).
- 프린터가 없는 휴대폰에서 상대를 골라 보내면 수신 측에 「수락 / 거부」 대화상자가 뜨고 **10초 무조작 시 자동 수락 후 인쇄**됩니다. 대화상자 바깥을 누르면 거부입니다.
- 설정은 영구 저장되며 기본은 꺼짐. 꺼져 있을 때는 브로드캐스트도 웨이크락도 발생하지 않습니다.

**6. WeChat / 시스템 공유에서 바로 인쇄**

- `VIEW`, `SEND`, `SEND_MULTIPLE` 등록. WeChat에서 「다른 앱으로 열기」 또는 「공유」로 이미지 / PDF / TXT를 바로 전달합니다.
- WeChat 임시 Uri는 즉시 앱 전용 디렉터리로 복사하고 공유 Intent는 한 번만 소비해 중복 가져오기를 막습니다.

**7. 화면 꺼짐 유지와 인쇄 큐**

- `PARTIAL_WAKE_LOCK` + 고성능 `WifiLock` + 30초 갱신 + `specialUse` 포그라운드 서비스.
- 부팅·앱 업그레이드·5분 감시자(워치독)가 웹 인쇄와 휴대폰 간 전송을 자동 복구. ColorOS / vivo 배터리 최적화 및 백그라운드 실행 설정으로 바로 이동할 수 있습니다.
- Room 영속 큐로 대기 중 / 인쇄 중 / 완료 / 실패를 분류하고 일괄 취소를 지원하며 기록은 최대 1000건 보관합니다.

**8. 오인쇄를 막는 인쇄 미리보기**

- 파일 선택, 테스트 페이지, WeChat 공유, 웹 인쇄, 휴대폰 간 전송 등 모든 진입점에서 출지 전에 미리보기를 표시합니다. 첫 페이지를 흰 배경에 비율 유지로 보여주고 흑백/컬러와 부수를 확인합니다.
- **10초 무조작 시 자동 인쇄**。「지금 인쇄」로 즉시 출지, 「취소」/ 뒤로 / 바깥 탭으로 작업 취소.
- 독립 설정 페이지에 「인쇄 미리보기」 스위치(기본 켜짐, 설정 영구 저장)가 있습니다.

**9. 17개 언어 지원(앱과 웹 페이지 동기화)**

- 설정 페이지 「인터페이스 언어」에서 간체 중국어, 번체 중국어, 영어, 일본어, 한국어, 인도네시아어, 베트남어, 태국어, 말레이어, 스페인어, 포르투갈어, 프랑스어, 독일어, 러시아어, 이탈리아어, 힌디어, 네덜란드어를 즉시 전환하고 저장합니다.
- LAN 웹 인쇄 페이지 오른쪽 위에도 동일한 17개 언어 선택기가 있어 브라우저 언어를 자동 인식하고 선택을 기억하며, 서버 오류 메시지도 언어에 맞게 표시됩니다.

**10. 극도로 가벼움**

| 지표 | 快印 Release 0.2.0 | 비고 |
| --- | --- | --- |
| APK 크기 | **1.8 MB**(dex 1개) | R8 + 리소스 압축 + ABI 축소 |
| 콜드 스타트 TTID | **220~362 ms** | OPPO PKC110 측정 |
| 실제 소스 규모 | 780 KB / 8357줄 | 빌드 캐시 제외 |
| 단위 테스트 | 36개 전부 통과 | 인코더, 디더링, 프로토콜 판정, 전송, 가져오기, 미리보기 타이밍 |

## 아키텍처

```mermaid
flowchart LR
  A[홈 파일 / 테스트 페이지] --> B[ProbeViewModel]
  C[LAN 웹 POST /print] --> B
  D[휴대폰 간 전송 POST /offer] --> B
  E[WeChat 및 시스템 공유] --> B
  B --> F[Room 인쇄 큐]
  F --> G[PrintForegroundService]
  G --> H[DriverRegistry 프로토콜 결정]
  H --> I[PrinterCatalog 3566개]
  H --> J[PageEncoder 래스터 / PDF]
  J --> K[PrintTransport USB Bulk]
  K --> L[Canon MG2500 등 프린터]
```

주요 디렉터리:

```text
app/src/main/java/com/zoro/mobileprinter/
├── core/
│   ├── driver/
│   │   ├── api/           # PrintTransport / PageEncoder / RasterPage / DitherEngine / DriverProfile
│   │   ├── catalog/       # Gutenprint 기종 사실 데이터 파싱 및 검색
│   │   ├── encoders/      # CanonBjl / EscPos / Pcl / EscP2 / Dpl / PdfPassThrough
│   │   ├── raster/        # Bayer / EvenTone 디더링
│   │   ├── transport/     # UsbBulkTransport
│   │   ├── ProtocolResolver.kt / DriverRegistry.kt / ProtocolDriver.kt
│   ├── i18n/              # 17개 언어 열거 및 Locale 전환
│   ├── keepalive/         # 웨이크락, 워치독, 부팅 복구
│   ├── peer/              # UDP 검색, HTTP 전송, 자동 수락
│   ├── render/            # SAF / PdfRenderer / 이미지 다운샘플링 및 흰 배경 합성
│   ├── settings/          # SharedPreferences 영속 설정
│   ├── share/             # WeChat 임시 Uri 가져오기
│   ├── usb/               # UsbPrinterManager
│   └── web/               # LanPrintServer
├── data/db/               # Room 인쇄 큐 및 마이그레이션
├── service/               # 포그라운드 서비스 및 큐 스케줄링
└── ui/                    # Compose 홈, 설정 페이지, 기록, 진단, 미리보기 및 전송 대화상자
```

## 드라이버 지원 매트릭스

| 드라이버 패밀리 | 인코더 | 호환 수준 | 상태 |
| --- | --- | --- | --- |
| Canon BJL(MG2500 / MG2400 패밀리) | `CanonBjlEncoder` | VERIFIED / FAMILY | MG2500 실기 출지 검증, 동일 능력표 기종 근접 |
| ESC/POS | `EscPosEncoder` | STANDARD | 공개 표준, 디더링 및 래스터 구현 |
| PCL 5 | `PclEncoder` | STANDARD | Delta Row 압축 |
| ESC/P2 | `EscP2Encoder` | STANDARD | 구현 완료 |
| DPL | `DplEncoder` | STANDARD | 구현 완료 |
| PDF / PCLm 직접 전송 | `PdfPassThroughEncoder` | STANDARD | 구현 완료 |
| 승화 전사 / Lexmark / PostScript | — | CATALOG | 카탈로그 수록만, 드라이버 미공개 |

> 호환 수준: **VERIFIED** = 실기 출지 검증, **FAMILY** = 동일 계열, **STANDARD** = 공개 표준 구현(전 기종 실측 아님), **CATALOG** = 사실 데이터 카탈로그 수록만. 기기 로그와 테스트 보고서를 첨부한 PR을 환영합니다.

## 빠른 시작

필요 환경: JDK 17, Android SDK 36, Android Studio(AGP 8.12), `minSdk 26`.

```bash
# Debug 빌드
./gradlew assembleDebug

# 빌드 후 연결된 기기에 adb 설치
./gradlew installDebug
# 또는 포함된 스크립트 사용(ANDROID_HOME / PATH에서 adb 탐색, ADB=/path/to/adb 지정 가능)
./install-debug.sh

# Release 빌드(R8 + 리소스 압축 + 서명)
./gradlew assembleRelease

# 실제 versionName이 포함된 파일명으로 출력: release/FastPrinter-v<versionName>.apk
./gradlew releaseApkWithVersion
```

Release 서명은 `local.properties`(.gitignore 적용) 또는 동일 이름의 환경 변수로 설정합니다:

```properties
KEYSTORE_PASSWORD=...
KEY_PASSWORD=...
KEY_ALIAS=fastprinter
```

사용 순서:

1. OTG 어댑터로 휴대폰과 프린터를 연결하고 프린터 전원을 켭니다.
2. 쾌인을 열고 USB 권한을 허용하면 상태등이 「인쇄 가능」으로 바뀝니다.
3. 「테스트 페이지」 또는 「파일 인쇄」로 이미지 / PDF / TXT를 고르고 미리보기를 확인합니다. 10초 무조작 시 자동 인쇄되며 「지금 인쇄」/「취소」도 누를 수 있습니다.
4. 웹 인쇄는 홈의 무선 스위치를 켜고 주소를 복사한 뒤 같은 Wi-Fi 브라우저에서 엽니다.
5. 휴대폰 간 전송은 두 휴대폰에서 스위치를 켜고 주변 기기를 선택해 보냅니다.

## 컴플라이언스

- 이 프로젝트는 PrinterShare / PrintHand를 **역컴파일하지 않았고**, 해당 전용 프로토콜이나 코드를 획득·재사용하지도 않았습니다.
- 카탈로그의 사실 항목(모델명, 제조사, 드라이버 패밀리, IEEE1284 장치 설명)은 [Gutenprint](https://gutenprint.sourceforge.io/) 공개 모델 XML(GPL-2.0+)에서 추출했으며 GPL 소스 코드는 포함하지 않습니다. 출처와 감사의 글은 `NOTICE`에 보존했습니다.
- Canon MG2500 명령 스트림은 공개 기술 자료를 바탕으로 독립 구현했으며, 개인 사용 및 합법적 기기 상호운용만을 목적으로 합니다.

## Roadmap

- 더 많은 기종 실기 검증 및 능력표 보강(기기 로그와 테스트 보고서 환영)
- 블루투스 인쇄, Wi-Fi Direct, IPP Everywhere
- 저사양 기기 콜드 스타트 추가 최적화(Baseline Profile / Startup Profile)
- 다페이지 PDF 레이아웃 및 흑백/컬러 개별 제어

## 기여

Issue와 PR을 환영합니다: 새 기종 검증 기록, 표준 프로토콜 인코더, 더 단순한 인터랙션, 호환성 수정. 프린터 적합성을 제출할 때는 VID/PID, 장치 디스크립터, 진단 페이지 스크린샷을 함께 첨부해 주세요.

## LEGAL STUFF

쾌인 FastPrinter는 Copyright © 2026 by zhoutao and the FastPrinter contributors.

이 프로젝트의 기종 카탈로그 사실 데이터는 [Gutenprint](https://gutenprint.sourceforge.io/) 공식 공개 모델 XML(Copyright © Gutenprint contributors, GPL-2.0-or-later)에서 추출했으며, 모델명·제조사·드라이버 패밀리·IEEE 1284 장치 설명 등 사실 항목만 사용하고 GPL 소스 코드는 포함하지 않습니다.

라이선스 및 감사 표기는 [Gutenprint Printer Application](https://github.com/OpenPrinting/gutenprint-printer-app)의 LEGAL STUFF를 참고했습니다:

> The Gutenprint Printer Application is Copyright © 2020 by Till Kamppeter.
> It is derived from the HP PCL Printer Application, a first working model of a raster Printer Application using PAPPL. It is available here:
> https://github.com/michaelrsweet/hp-printer-app
> The HP PCL Printer Application is Copyright © 2019-2020 by Michael R Sweet.

This software is licensed under the Apache License Version 2.0 with an exception to allow linking against GPL2/LGPL2 software (like older versions of CUPS). See the files `LICENSE` and `NOTICE` for more information.
