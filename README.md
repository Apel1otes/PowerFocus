<p align="center">
  <img src="docs/assets/powerfocus-icon.png" alt="PowerFocus Icon" width="96" height="96" />
</p>

<h1 align="center">PowerFocus</h1>

<p align="center">
  <strong>本地优先、高人机工效的 Android 时间轴 × 课表 × 双轨专注 × 本地记账 × 应用监控 × 全局统计 × 流式 AI</strong>
</p>

<p align="center">
  <a href="https://github.com/Apel1otes/PowerFocus/releases/latest">
    <img src="https://img.shields.io/github/v/release/Apel1otes/PowerFocus?label=Release&color=2563EB" alt="Latest Release" />
  </a>
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-GPL--2.0-14171C.svg" alt="License: GPL-2.0" />
  </a>
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-3DDC84?logo=android&logoColor=white" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin & Jetpack Compose" />
</p>

<p align="center">
  <a href="#项目来源与双原作融合">项目来源</a> ·
  <a href="#下载与安装">下载与安装</a> ·
  <a href="#核心功能">核心功能</a> ·
  <a href="#权限与隐私">权限与隐私</a> ·
  <a href="#项目架构">项目架构</a> ·
  <a href="#构建与发版">构建与发版</a> ·
  <a href="docs/demo/powerfocus-demo.html">离线 HTML 演示</a>
</p>

---

**PowerFocus** 是一个融合两款优秀 Android 个人管理项目之长的开源应用（[GPL-2.0](LICENSE)），目标是**在提升单手人机工效与界面克制感的同时，尽可能完整保留两个原作的核心功能**：

1. [**ShakeCrane/Powerful-Calendar**](https://github.com/ShakeCrane/Powerful-Calendar)（GPL-2.0）—— 贡献了严谨的确定性时间内核、中央缩放时间轴、重复规则与单次例外、集中式草稿审核中心（`DraftDeck`）、`Memo` 待办中心、`.pcskin` 皮肤运行时与 Envelope 备份协议；
2. [**YuanzeCriteriaa/FocusReminder**](https://github.com/YuanzeCriteriaa/FocusReminder)（时账 FocusReminder）—— 贡献了产品蓝图与高人机工效设计灵感，涵盖双轨专注系统、本地多账户记账与支付通知草稿、应用停留监控与课表联动防沉迷、跨模块可折叠统计中心、底栏模块自定义与排序、Wakeup 强提醒大卡与闹钟流 TTS、Canvas 作业同步、多图流式 AI 与 Glance 小组件（`dev.powerfocus.*` 全部模块均以 Clean-Room 方式独立实现，无源码拷贝，确保整仓严格符合 GPL-2.0 协议）。

所有核心数据默认保存在设备本地 SQLite 数据库中，**无自有云端服务器、无广告、无行为追踪**。

---

## 项目来源与双原作融合

| 能力维度 | 源自 [Powerful-Calendar](https://github.com/ShakeCrane/Powerful-Calendar) | 源自 [FocusReminder](https://github.com/YuanzeCriteriaa/FocusReminder)（Clean-Room 实现） | PowerFocus 人机工效融合升级 |
| --- | --- | --- | --- |
| **日程与时间轴** | 中央缩放时间轴、月历、`Memo` 待办中心、确定性 `eventSeq` / RRULE / 例外、`DraftDeck` 审核、ICS/系统日历导入、Envelope 备份 | 日程/截止/待办整合、Outlook ICS 课表、Canvas 作业每小时同步、Wakeup 强提醒大卡 & TTS | 独立成框严格对齐真实时间、重叠自动并排不折叠 `+N`、两行完整标题、`−/+` 四档（`6/8/12/24h`）缩放、一键「回到当前」、五格式课表导入与最左侧独立课表专栏 |
| **专注系统** | — | 4 层专注链（归档查看/叶子步骤/隐藏已完成）、每日打卡（连胜/7 天点阵/5 分钟分格）、5 分钟侦查、番茄/正计时、手动补录、连做切科提示、顶栏速查 | 拇指热区 3/5/10/15 分钟侦查一键开工、时间轴事件直达专注、触觉反馈与 4 秒撤销 |
| **本地记账** | — | 多账户、月度预算与分类报表、微信/支付宝 CSV & XLSX 去重导入与批次撤销、支付通知监听草稿、校园卡截图 OCR、票据附件（≤9） | 默认生成待确认草稿不盲猜、退款独立标记、忽略验证码与营销消息且不留存无关正文 |
| **监控与统计** | — | 应用停留阈值提醒、全屏遮罩、预设切换、每日违规计数、课表联动上课监控、专注离屏自动暂停；专注/记账/监控跨模块可折叠统计中心 | 极简隐私无障碍配置（`canRetrieveWindowContent=false`，仅读包名）、一键切回 5 分钟侦查 |
| **导航与外观** | `.pcskin` v1/v2/v3 外部皮肤包、编译期皮肤 SDK、双指 8 击紧急恢复原生 | 底栏模块三态（显示/收纳/隐藏）与顺序自定义 | 默认保持清爽 6 栏不拥挤；内置 6 套浅/深色皮肤、左右手热区镜像、三档字号、首次协议与 4 步引导 |
| **AI 与更新** | 结构化日程提案、批次范围授权、`<user_data>` 隔离 | SSE 流式 Markdown、3 图视觉 / 本地离线中文 OCR 双模切换 | 保留 DraftDeck 二次确认防误写；新增官方 GitHub 正式版冷启动自动更新（含 403 免限流网页通道与签名校验） |

---

## 下载与安装

### 直接安装正式版 APK
前往 [**GitHub Releases（Latest）**](https://github.com/Apel1otes/PowerFocus/releases/latest) 下载最新官方签名的 `PowerFocus-vX.Y.Z-release.apk`。

- **应用包名（`applicationId`）**：`dev.powerfocus`
- **系统要求**：Android 8.0（API 26）及以上
- **官方长期签名证书 SHA-256**（与 [`gradle/expected-signing-sha256.txt`](gradle/expected-signing-sha256.txt) 一致，可用于 `apksigner verify --print-certs` 独立验签）：
  ```text
  d9c4b9f3f9f1949cec6a98045a908b703431406b9254636484ba348d583dc08c
  ```

> **从早期 Debug / Alpha 预览版（`v1.0.0-alpha`～`v1.3.0-alpha`）升级**：因签名从调试密钥切换为长期正式证书，Android 不允许直接覆盖安装。请先在旧版「设置 → 数据备份与恢复」导出并核验备份文件，卸载旧版后再安装正式版 APK 并恢复备份。安装正式版后，未来所有正式版本均可在应用内无缝原地覆盖升级，完整保留全部数据。

### 免安装浏览器预览
项目内附零依赖单文件交互原型 [`docs/demo/powerfocus-demo.html`](docs/demo/powerfocus-demo.html)，直接用手机或电脑浏览器离线打开即可体验核心时间轴手势、6 套皮肤与完整流程。

---

## 核心功能

### 1. 中央时间轴、月历、备忘与课表专栏
- **真实时间对齐与并排分列**：每条日程独立成框，严格按真实起止时间定位，绝不为避让而上下错移；同一时段多条日程自动并排分列并支持横向浏览，不叠放、不隐藏、不折叠为 `+N`。
- **跟手拖动与清晰阅读**：支持从空白区、刻度尺或任意事件框起手上下拖动浏览，轻点打开详情；日程名称支持两行排版；短事件保持真实区间高度并在框旁展示标题。
- **高效缩放与一键归位**：底部工具栏使用简洁 `− / +` 步进按钮在 **`6h / 8h / 12h / 24h`** 四档视野间切换，支持双指缩放与一键**「回到当前」**（滚离当前时刻后自动在单手拇指热区浮现归位胶囊）。
- **确定性时间内核与 Memo**：完整保留 PowerCal 的永久 `eventSeq` 序号、递增修订、幂等提交、RRULE 重复系列与单次例外 `occurrenceKey`、`Memo` 统一待办中心及 Envelope 备份恢复。

### 2. 五格式课表导入（`dev.powerfocus.course`）
- **支持 `ICS` / `DOCX` / `XLSX` / `PNG` / `JPG`**：ICS 直接保留日期、时区与重复规则；Word/Excel 优先提取表格结构并支持 AI 辅助识别；图片支持离线 ML Kit 中文 OCR 或视觉模型识别。
- **先预览、后入库、不瞎猜**：单窗可编辑预览核对课程名、星期、起止时间/节次、教室与教学周；若文件只写「第 3–4 节」或「第 1–16 周」，主动提示补充节次时间表或学期首周日期，绝不凭空推算。
- **单双周精确展开与最左侧课表专栏**：支持单周、双周及自定义教学周，重复导入同一课表自动去重；确认导入后的课程独立显示在时间轴最左侧**课表专栏**，与中央时间尺严格对齐且支持重叠分列。

### 3. 双轨专注系统（`dev.powerfocus.focus`）
- **低门槛侦查与全模式计时**：底栏拇指热区提供 **3 / 5 / 10 / 15 分钟侦查启动**、「25 分钟番茄」与「自由正计时」，支持时间轴事件一键直达专注。
- **4 层树状专注链 + 每日打卡**：支持 4 层拆解、叶子步骤清单、计时中随手勾选/新增步骤、隐藏已完成整支联动、**已归档专注链只读查看**；每日打卡提供 5 分钟分格进度条、7 天点阵、鼓励式连胜与 4 秒撤销。
- **心流细节补全**：支持**手动补录专注记录**、**连续同主题超 45 分钟切科轻提示**、一句话回想与点击顶栏「专注」打开隐藏用法速查。

### 4. 本地优先记账与支付通知自动记账（`dev.powerfocus.bookkeeping`）
- **多账户与月度预算**：内置微信钱包 / 支付宝 / 校园卡 / 储蓄卡，全程分整数运算避免浮点误差；自动统计月度净支出（扣除退款）、预算进度条与分类占比。
- **微信 / 支付宝 CSV 与 XLSX 账单导入**：自动兼容 UTF-8 / GB18030 编码及 `.xlsx` 工作簿，基于 SHA-256 自动去重、智能分类，并支持整批导入**一键原子撤销**（同步恢复账户余额）。
- **从支付通知自动记账（可选）**：用户主动开启并授予 Android 通知访问权限后，`NotificationListenerService` 仅解析勾选来源（微信支付、支付宝、云闪付、银行短信），默认生成可编辑待确认草稿（可选开启明确交易自动入账），退款单独标记，金额或方向不明确时不猜测，重复推送自动去重，忽略验证码与营销消息且**不保存无关通知正文**。
- **校园卡 OCR 与票据附件**：支持离线中文 OCR 提取消费草稿，每笔流水支持附加最多 9 张本地票据照片与 4 秒撤销。

### 5. 应用监控、课表联动防沉迷与全局统计中心（`dev.powerfocus.monitor`、`dev.powerfocus.stats`）
- **应用停留监控（默认关闭、按需授权）**：支持按应用配置单次/每日停留上限与宽限秒数，内置**日常克制 / 考前冲刺 / 轻松休息**三套预设一键切换；超时先轻提醒，宽限结束弹出高对比全屏守护遮罩（拇指热区一键「回到专注 · 5 分钟侦查」或宽限 3 分钟）。
- **课表联动上课监控与专注自动暂停**：开启后在已导入课程时段自动收紧停留阈值；可选开启专注期切出白名单应用自动暂停提醒。
- **跨模块可折叠统计中心**：支持**近 7 天 / 近 30 天**切换，以可折叠摘要卡片展示专注每日柱状趋势与高频主题、记账收支/预算与分类排行、日程课表完成概览、应用监控提醒次数与切回专注统计。

### 6. 底栏三态自定义、流式多模态 AI、强提醒、皮肤与统一备份
- **底栏模块自定义与人机工效**：在「设置 → 功能模块直达与底栏自定义」支持将各模块设为**底栏显示 / 更多收纳 / 静默隐藏**并上下调序，内置「默认 6 栏 / 自律统计 6 栏 / 清爽 4 栏」一键预设，兼顾全功能与单手舒适度。
- **流式多模态 AI + DraftDeck**（`dev.powerfocus.ai`）：SSE 流式 Markdown 对话、最多 3 张图片视觉/离线中文 OCR 双模切换、`<user_data>` 防注入隔离，所有日程变更经「待处理」中心二次确认。
- **强提醒大卡、Canvas 同步、小组件与皮肤**：Wakeup 风格全屏闹钟大卡 + `USAGE_ALARM` 闹钟流 TTS、Canvas LMS 昼间每小时自动同步、3 款 Glance 桌面小组件、6 套精选浅/深色皮肤 + `.pcskin` 外部皮肤包与双指 8 击紧急回退。
- **统一数据备份 + 官方自动更新**（`dev.powerfocus.backup`、`dev.powerfocus.update`）：除 PowerCal 日程 Envelope 备份外，支持一键导出/合并恢复专注、记账、监控与导航偏好统一 JSON 快照；冷启动后台静默检查 `Apel1otes/PowerFocus` 官方正式 Release（遇 `api.github.com` 403/429 匿名限流自动切换免限流 GitHub 网页 Release 通道），下载后严格校验包名、长期签名证书 SHA-256 与递增 `versionCode` 再调起系统原地升级。

---

## 权限与隐私

PowerFocus 采用 **本地优先（Local-First）** 架构，**不收集遥测数据，不设自有云端账号或后台服务器**。

| 权限 / 能力 | 默认状态 | 使用场景 | 数据流向 |
| --- | --- | --- | --- |
| 本地存储（SQLite / 备份文件） | 应用内私有 | 保存日程、课表、专注、记账、监控规则与偏好 | 仅存于设备本地 |
| 网络权限（`INTERNET`） | 按需触发 | 冷启动检查 GitHub 正式版更新；用户主动使用 AI / Canvas 时 | 仅直连 GitHub Releases 或用户自填的 AI / Canvas 地址 |
| 通知与精确闹钟（`POST_NOTIFICATIONS` / `SCHEDULE_EXACT_ALARM`） | 用户授权后启用 | 日程提醒、闹钟强提醒大卡与闹钟流 TTS | 仅本地调度 |
| 通知访问权限（`BIND_NOTIFICATION_LISTENER_SERVICE`） | **默认关闭** | 用户在「记账设置」主动开启后，仅解析所选支付渠道通知 | 仅本地解析，无关通知不留存正文 |
| 无障碍服务（`BIND_ACCESSIBILITY_SERVICE`） | **默认关闭** | 用户在「应用监控」主动开启后，仅读取前台包名做停留提醒与上课防沉迷（`canRetrieveWindowContent="false"`） | 仅本地统计，绝不读取屏幕内容或输入 |
| 使用情况访问（`PACKAGE_USAGE_STATS`） | **默认关闭** | 配合「应用监控」展示受控应用当日累计停留分钟数 | 仅本地展示 |
| 安装未知应用（`REQUEST_INSTALL_PACKAGES`） | 升级时请求 | 校验官方签名 APK 通过后，调起系统安装器原地升级 | 仅安装校验通过的官方签名包 |
| 系统日历读取（`READ_CALENDAR`） | 仅迁移时请求 | 用户主动选择从系统日历一次性导入已有日程 | 仅本地读取 |

---

## 项目架构

```text
PowerFocus/
├── app/src/main/java/
│   ├── dev/powerfulcalendar/   # 衍生自 ShakeCrane/Powerful-Calendar (GPL-2.0)
│   │   ├── core/               # PowerStore SQLite、RRULE 重复引擎、DraftDeck 协议、Envelope 备份
│   │   ├── ai/                 # 结构化日程提案解析与幂等批量提交
│   │   ├── interop/            # ICS、系统日历、DOCX/XLSX 提取
│   │   ├── reminders/          # 精确闹钟调度与执行账本
│   │   └── ui/v2/              # 时间轴、月历、Memo、待处理审核中心与皮肤宿主
│   └── dev/powerfocus/         # 灵感融合自 YuanzeCriteriaa/FocusReminder 的 Clean-Room 模块 (GPL-2.0)
│       ├── focus/              # 双轨专注链（含归档查看）、每日打卡、侦查计时、手动补录与切科提示
│       ├── bookkeeping/        # 多账户记账、CSV/XLSX 导入撤销、支付通知监听与本地解析
│       ├── course/             # 5 格式课表解析器、单窗编辑预览与单双周入库提交
│       ├── monitor/            # 应用停留监控、课表联动上课监控、全屏守护遮罩与极简隐私无障碍服务
│       ├── stats/              # 跨模块可折叠全局统计中心（专注/记账/日程/监控）
│       ├── backup/             # 全扩展模块统一 JSON 快照导出与去重合并恢复
│       ├── update/             # GitHub 正式版检查器（含 403 免限流网页通道）、APK 验签与系统安装调起
│       ├── canvas/             # Canvas LMS REST 客户端、去重同步与昼间 WorkManager
│       ├── ai/                 # SSE 流式多模态客户端、图片压缩、Markdown 渲染
│       ├── reminders/          # Wakeup 风格强提醒大卡与闹钟流 TTS 前台服务
│       ├── widget/             # 3 款 Glance 桌面小组件与去抖刷新
│       ├── theme/              # 6 套精选皮肤、明暗外观、字号缩放与左右手热区
│       ├── onboarding/         # 首次用户协议、4 步引导与完整使用说明
│       └── ergonomics/         # 底栏模块三态/排序自定义、人机工效偏好与设置集成面板
├── gradle/
│   ├── version.properties          # APK versionCode / versionName 单一来源
│   ├── published-versions.txt      # 已发布版本号单调递增历史（只追加）
│   └── expected-signing-sha256.txt # 官方长期发布证书公钥 SHA-256 锁定文件（不含任何密钥）
├── tools/
│   └── release-publish.ps1         # 交互式离线签名构建、验签与 GitHub 正式发版脚本
└── docs/
    ├── RELEASE_VERSIONING.md       # 版本号、离线签名与正式发版规范
    └── demo/powerfocus-demo.html   # 纯离线单文件交互式 HTML 原型
```

---

## 构建与发版

### 环境要求
- **JDK 17+**
- **Android SDK**（`compileSdk = 36`，`targetSdk = 35`，`minSdk = 26`）
- 在根目录创建未入库的 `local.properties`，写入本机 `sdk.dir`

### 运行测试与构建 Debug APK

```powershell
# 运行全部单元测试（含时间内核、时间轴、记账、课表、监控、统计、备份与自动更新测试）
.\gradlew.bat :app:testDebugUnitTest --no-daemon --console=plain

# 构建 Debug APK（输出至 app/build/outputs/apk/debug/app-debug.apk）
.\gradlew.bat :app:assembleDebug --no-daemon --console=plain
```

### 正式签名与发布官方 Release

本仓库**不包含任何密钥或密码**，`app/build.gradle.kts` 在缺少仓库外正式签名材料或证书指纹与 [`gradle/expected-signing-sha256.txt`](gradle/expected-signing-sha256.txt) 不一致时会主动中止构建。

维护者使用仓库外离线保存的长期 Keystore 执行交互式构建与发布（密码掩码输入，不回显、不入库、退出自动清除环境变量）：

```powershell
# 仅本地测试、正式签名打包并执行 apksigner / aapt2 校验
powershell -NoProfile -ExecutionPolicy Bypass -File ".\tools\release-publish.ps1"

# 完整测试 + 正式签名打包 + 推送 tag + 发布 GitHub 正式 Release 并校验 /releases/latest
powershell -NoProfile -ExecutionPolicy Bypass -File ".\tools\release-publish.ps1" -Publish
```

详细版本递增规则与密钥安全规范请见 [`docs/RELEASE_VERSIONING.md`](docs/RELEASE_VERSIONING.md)。

---

## 开源协议与致谢

- 本项目遵循 **GNU General Public License v2.0（GPL-2.0）** 开源，完整条款见 [LICENSE](LICENSE)，模块归属与修改声明见 [NOTICE](NOTICE)。
- 特别致谢以下两座灵感与基础来源仓库：
  - [**ShakeCrane/Powerful-Calendar**](https://github.com/ShakeCrane/Powerful-Calendar)（GPL-2.0）：本项目 `app/src/main/java/dev/powerfulcalendar/` 直接衍生自该仓库，感谢原作者在确定性时间内核、缩放时间轴与皮肤架构上的扎实工作。
  - [**YuanzeCriteriaa/FocusReminder**](https://github.com/YuanzeCriteriaa/FocusReminder)（时账 FocusReminder）：本项目在双轨专注、本地记账、应用监控、统计中心、课表与 Canvas 同步、强提醒大卡与 TTS、流式多模态 AI 与底栏自定义等产品体验上深受其启发；本项目 `app/src/main/java/dev/powerfocus/` 全部采用 **Clean-Room 独立实现（未复制任何源码）**，以 GPL-2.0 协议开放源码。
