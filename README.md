# 快印 FastPrinter

[简体中文](README.md)  [繁體中文](README-zh-TW.md)  [English](README-en.md)  [日本語](README-ja.md)  [한국어](README-ko.md)

> **手机插上 OTG 线就能直接打印。** 不需要电脑、不需要服务器、不需要云账号，也不使用 PrintHand / PrinterShare等。自研 Canon GDI 私有协议驱动，真机出纸验证；Release APK 仅 **1.8 MB**，冷启动 **0.22~0.36 秒**。

![Kotlin](https://img.shields.io/badge/Kotlin-2.2.20-7F52FF)  ![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material3-4285F4)  ![SDK](https://img.shields.io/badge/minSdk-26%20%7C%20targetSdk%2035-34A853)  ![APK](https://img.shields.io/badge/Release%20APK-1.8%20MB-00BFA5)  ![Version](https://img.shields.io/badge/version-0.2.0-1E88E5)  ![Catalog](https://img.shields.io/badge/Gutenprint%20Catalog-3566%20models-F57C00)  ![License](https://img.shields.io/badge/License-Apache%202.0-1E88E5)

---

## 为什么做这个项目

现有的手机打印 App 大多有三个问题：要么使用 PrintHand / PrinterShare 等第三方驱动(收费且UI过时)，要么界面复杂到老人和小孩根本不会用，要么把厂商私有打印协议当成黑盒。而 Canon PIXMA 这类 GDI 机型长期没有开放标准协议，普通 USB Bulk 发送 ESC/POS 或 PCL 只会吐白纸。

快印从零实现 USB Host 传输与 Canon MG2500 的 GDI/BJL 光栅命令流，在真机上完成出纸验证；再向上抽出统一的驱动抽象，把局域网网页打印、手机互传、微信分享、本地文件这几条入口收敛到同一套协议决策链。

**设计目标：插上线、点一下、出纸。其余全部隐藏。**

## 应用截图

真机截图（OPPO PKC110，Release 0.2.0）：

<table>
<tr><td><img src="docs/screenshots/home.png" alt="快印首页" data-type="Image"></td><td><img src="docs/screenshots/preview.png" alt="打印预览弹窗" data-type="Image"></td></tr>
<tr><td><p>首页：状态灯、两个大卡片、无线打印地址条与极简导航</p></td><td><p>打印预览：白底等比预览、黑白/彩色与份数、10 秒无操作自动打印</p></td></tr>
<tr><td><img src="docs/screenshots/web-print.png" alt="网页打印弹窗（已开启）" data-type="Image"></td><td><img src="docs/screenshots/peer-share.png" alt="手机互传弹窗" data-type="Image"></td></tr>
<tr><td><p>网页打印：开启后显示局域网地址，同 Wi-Fi 浏览器直接传文件</p></td><td><p>手机互传：发现附近手机、后台接收开关与一键发送</p></td></tr>
<tr><td><img src="docs/screenshots/history.png" alt="打印记录页" data-type="Image"></td><td><img src="docs/screenshots/diagnose.png" alt="设备诊断与兼容机型目录" data-type="Image"></td></tr>
<tr><td><p>打印记录：待打印 / 打印中 / 已完成 / 失败分组与一键重打</p></td><td><p>设备诊断：USB 连接信息、匹配驱动与 3566 款机型目录</p></td></tr>
</table>

## 核心特性

**1. USB OTG 直连，自研 Canon GDI 私有协议**

- 真机验证机型：**Canon PIXMA MG2500 series**（VID `0x04A9` / PID `0x176D`），真实出纸。
- 完整实现 IVEC XML 作业描述、BJL 光栅命令流、`ESC(b/q/d/t/c/p/P/T/l/v/I/J/L/F`、CMYK 1-bit 与 PackBits RLE 压缩。
- 插入 USB 自动申请权限并打开 Bulk 接口；处理 STALL 清除、端点分包对齐，用户无需任何手动设置。

**2. 面向普通用户和小孩的极简界面**

- 首页只保留「文件打印」「打印测试页」两个 180dp 大卡片，配合状态灯与一句话说明。
- 状态灯如实反映就绪 / 打印中 / 等待连接 / 故障；无广告、无登录、无弹窗骚扰。

**3. 抽象驱动架构 + 3566 款机型目录**

- 分层接口：`PrintTransport`、`PageEncoder`、`RasterPage`、`DitherEngine`、`DriverProfile`，新增协议只需实现编码器并注册识别规则。
- 已实现 7 种协议编码：Canon BJL、ESC/POS、PCL 5（Delta Row 压缩）、ESC/P2、DPL、PDF/PCLm 直发。
- 内置 Bayer 4×4 / 8×8 与蛇形 EvenTone 抖动引擎；图片等比白底居中，透明 PNG 合成白底不变黑。
- 机型目录收录 **3566 款**，按「真机验证 / 同系列相近 / 标准协议 / 目录收录」如实标注兼容等级，不把「收录」冒充「已支持」。

**4. 局域网网页打印**

- 开启后在本机 `8080..8089` 起 HTTP 服务，同一 Wi-Fi 下任意手机/电脑浏览器打开地址即可选文件打印。
- 支持 `multipart/form-data` 上传 PDF / 图片 / 文本；首页标题下显示精简无线地址条（绿点 + 开关状态 + 复制 + 关闭）。
- 前台服务 + CPU/Wi-Fi 唤醒锁 + 定时续锁，锁屏状态下依然可访问网页并发起打印。

**5. 手机互传**

- 局域网内两台都装了快印的手机：UDP 广播发现（端口 19876）+ HTTP 文件传输（18080..18089）。
- 未连打印机的手机选择对方发送，接收方弹窗「接受 / 拒绝」，**10 秒不操作自动接受并打印**；点击弹窗外视为拒绝。
- 持久化开关，默认关闭，不广播、不持锁。

**6. 微信 / 系统分享直接打印**

- 注册 `VIEW`、`SEND`、`SEND_MULTIPLE`，微信里「用其他应用打开」或「分享」图片 / PDF / TXT 直接进入快印。
- 微信临时 Uri 立即复制到应用私有目录，避免后台读取失效；分享 Intent 一次性消费，防止重建重复导入。

**7. 锁屏保活与打印队列**

- `PARTIAL_WAKE_LOCK` + 高性能 `WifiLock` + 30 秒续锁 + `specialUse` 前台服务。
- 开机广播、应用升级、5 分钟看门狗自动恢复网页打印与互传服务；提供 ColorOS / vivo 电池优化与后台运行设置直达入口。
- Room 持久化打印队列，支持待打印、打印中、已完成、失败分组与一键取消，历史记录最多保留 1000 条。

**8. 打印预览，防误打**

- 无论是选文件、点「打印测试页」、微信分享、网页打印还是手机互传，真正出纸前都会先显示打印预览页：白底纸张等比展示第一页内容、黑白/彩色与份数。
- **10 秒无操作自动开始打印**；点「立即打印」马上出纸，点「取消」/ 返回 / 点外部则取消本次任务。
- 独立设置页提供「打印预览」开关，默认开启，关闭后恢复直接打印，偏好持久化保存。

**10. 17 种语言，App 与网页同步切换**

- 设置页「界面语言」支持简体中文、繁体中文、英语、日语、韩语、印尼语、越南语、泰语、马来语、西班牙语、葡萄牙语、法语、德语、俄语、意大利语、印地语、荷兰语，切换后立即生效并持久化。
- 局域网网页打印页右上角提供同样的 17 种语言选择器，自动匹配浏览器语言并记住选择；错误提示也随语言本地化。

**9. 极致轻量**

| 指标       | 快印 Release 0.2.0    | 说明                 |
| -------- | ------------------- | ------------------ |
| APK 体积   | **1.8 MB**（1 个 dex） | R8 + 资源压缩 + ABI 收窄 |
| 冷启动 TTID | **220~362 ms**      | 测试机型OPPO PKC110    |
| 真实源码     | 780 KB / 8357 行     | 不含构建缓存             |
| 单元测试     | 36 个全绿              | 编码器、抖动、协议解析、互传、导入、预览计时 |

## 架构

```mermaid
flowchart LR
  A[首页文件 / 测试页] --> B[ProbeViewModel]
  C[局域网网页 POST /print] --> B
  D[手机互传 POST /offer] --> B
  E[微信与系统分享] --> B
  B --> F[Room 打印队列]
  F --> G[PrintForegroundService]
  G --> H[DriverRegistry 协议决策]
  H --> I[PrinterCatalog 3566 款]
  H --> J[PageEncoder 光栅 / PDF]
  J --> K[PrintTransport USB Bulk]
  K --> L[Canon MG2500 等打印机]
```

关键目录：

```text
app/src/main/java/com/zoro/mobileprinter/
├── core/
│   ├── driver/
│   │   ├── api/           # PrintTransport / PageEncoder / RasterPage / DitherEngine / DriverProfile
│   │   ├── catalog/       # Gutenprint 机型事实库解析与检索
│   │   ├── encoders/      # CanonBjl / EscPos / Pcl / EscP2 / Dpl / PdfPassThrough
│   │   ├── raster/        # Bayer / EvenTone 抖动
│   │   ├── transport/     # UsbBulkTransport
│   │   ├── ProtocolResolver.kt / DriverRegistry.kt / ProtocolDriver.kt
│   ├── i18n/              # 17 种语言枚举与 Locale 切换
│   ├── keepalive/         # 唤醒锁、看门狗、开机恢复
│   ├── peer/              # UDP 发现、HTTP 传输、自动接受
│   ├── render/            # SAF / PdfRenderer / 图片降采样与白底合成
│   ├── settings/          # SharedPreferences 持久化设置
│   ├── share/             # 微信临时 Uri 导入
│   ├── usb/               # UsbPrinterManager
│   └── web/               # LanPrintServer
├── data/db/               # Room 打印队列与迁移
├── service/               # 前台服务与队列调度
└── ui/                    # Compose 首页、设置页、历史、诊断、预览与互传弹窗
```

## 驱动支持矩阵

| 驱动家族                          | 编码器                     | 兼容等级              | 状态                     |
| ----------------------------- | ----------------------- | ----------------- | ---------------------- |
| Canon BJL（MG2500 / MG2400 家族） | `CanonBjlEncoder`       | VERIFIED / FAMILY | MG2500 真机出纸验证；同能力表机型相近 |
| ESC/POS                       | `EscPosEncoder`         | STANDARD          | 公开标准协议，已实现抖动与光栅        |
| PCL 5                         | `PclEncoder`            | STANDARD          | Delta Row 压缩           |
| ESC/P2                        | `EscP2Encoder`          | STANDARD          | 已实现                    |
| DPL                           | `DplEncoder`            | STANDARD          | 已实现                    |
| PDF / PCLm 直发                 | `PdfPassThroughEncoder` | STANDARD          | 已实现                    |
| 热升华 / Lexmark / PostScript    | —                       | CATALOG           | 目录收录，驱动尚未开放            |

> 兼容等级说明：**VERIFIED** 为真机验证；**FAMILY** 为同系列相近；**STANDARD** 为公开标准协议实现，尚未逐机型真机验证；**CATALOG** 仅表示机型事实库收录。欢迎带设备来提 PR 验证更多型号。

## 快速开始

环境要求：JDK 17、Android SDK 36、Android Studio（AGP 8.12）、`minSdk 26`。

```bash
# Debug 构建
./gradlew assembleDebug

# 构建并通过 adb 安装到已连接设备
./gradlew installDebug
# 或使用项目自带脚本（自动从 ANDROID_HOME / PATH 查找 adb；也可 ADB=/path/to/adb 指定）
./install-debug.sh

# Release 构建（R8 + 资源压缩 + 签名）
./gradlew assembleRelease

# 产出按真实 versionName 命名的包：release/FastPrinter-v<versionName>.apk
./gradlew releaseApkWithVersion
```

Release 签名需在 `local.properties` 配置（该文件已被 `.gitignore` 忽略），或使用同名环境变量：

```properties
KEYSTORE_PASSWORD=...
KEY_PASSWORD=...
KEY_ALIAS=fastprinter
```

使用步骤：

1. 用 OTG 转接头连接手机与打印机，打开打印机电源。
2. 打开快印，权限弹窗点允许；首页状态灯变为「打印就绪」。
3. 点「打印测试页」或「文件打印」选择图片 / PDF / TXT，先看一下打印预览页；10 秒不操作自动开始打印，也可点「立即打印」或「取消」。
4. 需要网页打印时，点首页「无线打印」开关并复制地址，同一 Wi-Fi 下用浏览器打开。
5. 两台手机互传时，双方都打开「手机互传」开关，选择附近设备发送即可。

## 合规声明

- 本项目**没有**反编译 PrinterShare / PrintHand，**没有**抓取或复用其私有协议与代码。
- 机型目录的事实性字段（型号名称、厂商、驱动家族、IEEE1284 设备描述）提取自 [Gutenprint](https://gutenprint.sourceforge.io/) 官方公开机型 XML（GPL-2.0+），仅使用事实数据，不含其 GPL 源代码；出处与致谢已保留在 `NOTICE` 中。
- Canon MG2500 的命令流基于公开技术资料独立实现，仅用于个人与合法设备互操作场景。

## Roadmap

- 更多机型真机验证与能力表补充（欢迎提交设备日志与测试报告）
- 蓝牙打印、Wi-Fi Direct、IPP Everywhere
- Baseline Profile / Startup Profile 进一步优化中低端机冷启动
- 多页 PDF 排版与黑白/彩色独立控制

## 贡献

欢迎 Issue 与 PR：新增机型验证记录、补充标准协议编码器、改进极简交互、修复兼容性问题。提交打印机适配时请附上 VID/PID、设备描述符与诊断页截图。

## LEGAL STUFF

快印 FastPrinter 是 Copyright © 2026 by zhoutao and the FastPrinter contributors。

本项目的机型目录事实数据提取自 [Gutenprint](https://gutenprint.sourceforge.io/) 官方公开机型 XML（Copyright © Gutenprint contributors，GPL-2.0-or-later），仅使用型号名称、厂商、驱动家族与 IEEE 1284 设备描述等事实字段，不含其 GPL 源代码。

许可与致谢格式参考 [Gutenprint Printer Application](https://github.com/OpenPrinting/gutenprint-printer-app) 的 LEGAL STUFF：

> The Gutenprint Printer Application is Copyright © 2020 by Till Kamppeter.
> It is derived from the HP PCL Printer Application, a first working model of a raster Printer Application using PAPPL. It is available here:
> https://github.com/michaelrsweet/hp-printer-app
> The HP PCL Printer Application is Copyright © 2019-2020 by Michael R Sweet.

This software is licensed under the Apache License Version 2.0 with an exception to allow linking against GPL2/LGPL2 software (like older versions of CUPS). See the files `LICENSE` and `NOTICE` for more information.
