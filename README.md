<p align="center">
  <img src="docs/assets/powerfocus-icon.png" alt="PowerFocus Icon" width="96" height="96" />
</p>

<h1 align="center">PowerFocus</h1>

<p align="center">
  <strong>本地优先、安静易读的 Android 时间轴 × 课表 × 双轨专注 × 本地记账 × 流式 AI 日程本</strong>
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
  <a href="#下载与安装">下载与安装</a> ·
  <a href="#核心功能">核心功能</a> ·
  <a href="#权限与隐私">权限与隐私</a> ·
  <a href="#项目架构">项目架构</a> ·
  <a href="#构建与发版">构建与发版</a> ·
  <a href="docs/demo/powerfocus-demo.html">离线 HTML 演示</a>
</p>

---

**PowerFocus** 是一款基于 [GPL-2.0](LICENSE) 开源的 Android 个人时间与生活管理系统。它继承了 [Powerful Calendar (PowerCal)](https://github.com/ShakeCrane/Powerful-Calendar) 严谨的确定性时间内核与中央时间轴架构，并以 Clean-Room 方式构建了 **独立成框并排时间轴、五格式课表专栏、支付通知自动记账、双轨专注系统、流式多模态 AI 助手、闹钟强提醒大卡与官方签名自动更新** 等完整模块。

所有核心数据默认保存在设备本地 SQLite 数据库中，**无自有云端服务器、无广告、无行为追踪**。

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

### 1. 中央时间轴与最左侧课表专栏
- **真实时间对齐与并排分列**：每条日程独立成框，严格按真实起止时间定位，绝不为避让而上下错移；同一时段多条日程自动并排分列并支持横向浏览，不叠放、不隐藏、不折叠为 `+N`。
- **跟手拖动与清晰阅读**：支持从空白区、刻度尺或任意事件框起手上下拖动浏览，轻点才打开详情；日程名称支持两行排版，窄卡仍清晰展示完整主标题；短事件保持真实区间高度并在框旁展示标题。
- **高效缩放与一键归位**：底部工具栏使用简洁 `− / +` 步进按钮在 **`6h / 8h / 12h / 24h`** 四档视野间平滑切换，并支持双指缩放与一键**「回到当前」**（滚离当前时刻后自动在单手拇指热区浮现归位胶囊）。
- **确定性时间内核**：永久 `eventSeq` 序号、递增修订、幂等提交、完整 RRULE 重复系列与单次例外 `occurrenceKey`，支持 Envelope 完整备份与恢复。

### 2. 五格式课表导入（`dev.powerfocus.course`）
- **支持 `ICS` / `DOCX` / `XLSX` / `PNG` / `JPG`**：ICS 直接保留日期、时区与重复规则；Word/Excel 优先解析原始表格结构并支持 AI 辅助提取；图片支持离线 ML Kit 中文 OCR 或视觉模型识别。
- **先预览、后入库、不瞎猜**：导入前在单窗可编辑预览中核对课程名、星期、时间/节次、教室与教学周；若课表只写「第 3–4 节」或「第 1–16 周」，会主动要求补充节次时间表或学期首周日期，绝不凭空推算。
- **单双周精确展开与独立专栏**：支持单周、双周及自定义教学周，重复导入同一课表自动去重；确认导入后的课程独立显示在时间轴最左侧**课表专栏**，与中央时间尺严格对齐且支持重叠分列。

### 3. 本地优先记账与支付通知自动记账（`dev.powerfocus.bookkeeping`）
- **多账户与月度预算**：内置微信钱包 / 支付宝 / 校园卡 / 储蓄卡，全程分整数运算避免浮点误差；自动计算月度净支出（扣除退款）、预算进度条与分类占比。
- **从支付通知自动记账（可选）**：在「记账设置」中主动开启并授予 Android 通知访问权限后，本地 `NotificationListenerService` 仅解析用户勾选的支付渠道（微信支付、支付宝、云闪付、银行短信）：
  - 默认生成可编辑待确认草稿，用户可另行开启「明确交易自动入账」；
  - 退款单独标记，金额或收支方向不明确时不猜测；
  - 同笔交易的重复推送或通知更新自动去重，只记一次；
  - 自动过滤营销、验证码与普通聊天通知，**不保存无关通知正文**；撤销权限后立即停止监听，手动记账不受影响。
- **账单导入与票据附件**：支持微信 / 支付宝 CSV 账单（兼容 UTF-8 / GB18030）基于 SHA-256 去重导入与一键原子撤销；支持每笔流水关联最多 9 张本地票据照片与 4 秒撤销。

### 4. 双轨专注系统（`dev.powerfocus.focus`）
- **低门槛侦查启动**：底栏拇指热区提供可调 **3 / 5 / 10 / 15 分钟侦查启动**，外加「25 分钟番茄」与「自由正计时」，按下即刻开始，按实际起止时间扣除暂停精确计入耗时。
- **4 层树状专注链 + 每日打卡**：支持最多 4 层任务拆解、计时中随手勾选/追加步骤、与时间轴事件 `#N` 双向联动；每日打卡提供按每 5 分钟拆分的分格进度条、鼓励式连胜与 4 秒撤销。

### 5. 流式多模态 AI 助手 + 待处理审核中心（`dev.powerfocus.ai`）
- **SSE 流式 Markdown 对话**：兼容 OpenAI 格式接口，支持流式排版与非流式自动回退。
- **多图视觉 / 离线中文 OCR 双模**：单次最多附带 3 张自动压缩图片，可一键切换视觉模型直传或本地离线 ML Kit 中文 OCR。
- **安全提案隔离层（DraftDeck）**：本地上下文以 `<user_data>` 边界包裹防注入；AI 生成的所有日程改动均先进入集中式「待处理」队列，经用户人工核对确认后才写入正式日历。

### 6. 强提醒大卡、Canvas 同步、桌面小组件与主题皮肤
- **Wakeup 风格闹钟强提醒大卡 & 闹钟流 TTS**（`dev.powerfocus.reminders`）：闹钟级提醒到点弹出高对比全屏大卡，支持一键「5 分侦查」或延后；通过系统 `USAGE_ALARM` 音频流按自定义模板朗读标题与地点（支持夜间免打扰）。
- **Canvas LMS 作业自动同步**（`dev.powerfocus.canvas`）：配置校园 Canvas 域名与 Token 后按课程/作业 ID 去重写入截止项，支持昼间每小时自动同步（08:00–23:00）。
- **3 款 Glance 桌面小组件**（`dev.powerfocus.widget`）：今日时间轴、快捷专注/打卡、今日概览，随本地数据变更自动刷新。
- **6 套精选主题皮肤 & 人机工效**（`dev.powerfocus.theme`、`dev.powerfocus.ergonomics`、`dev.powerfocus.onboarding`）：内置**纸白手账 / 冷雾琉璃 / 松烟墨韵 / 落日陶土 / 星夜靛蓝 / 高对比护眼**（全套浅/深色双配色），支持 `.pcskin` 外部皮肤包、左右手单手热区镜像、三档字号、首次用户协议与 4 步引导式使用指南。

### 7. 官方 GitHub 正式版自动更新（`dev.powerfocus.update`）
- **静默非阻塞冷启动检查**：每次冷启动在后台查询官方 GitHub Releases（`/releases/latest`，可配置更新源，默认 `Apel1otes/PowerFocus`，严格过滤 Draft 与 Pre-release）；已是最新版或断网时静默不打扰，绝不阻塞进入首页。
- **严格校验后原地升级**：按 `versionCode` 判断新版，支持手动「立即更新」或开启「发现新版自动下载」；下载完成后严格校验包名（`dev.powerfocus`）、长期官方签名证书 SHA-256 与单调递增版本号，通过 Android `FileProvider` 调起系统安装器原地升级并保留现有设置与全部本地数据。

---

## 权限与隐私

PowerFocus 采用 **本地优先（Local-First）** 架构，**不收集遥测数据，不设自有云端账号或后台服务器**。

| 权限 / 能力 | 默认状态 | 使用场景 | 数据流向 |
| --- | --- | --- | --- |
| 本地存储（SQLite / 备份文件） | 应用内私有 | 保存日程、课表、专注、记账与设置 | 仅存于设备本地 |
| 网络权限（`INTERNET`） | 按需触发 | 冷启动检查 GitHub 正式版更新；用户主动使用 AI / Canvas 时 | 仅直连 GitHub Releases 或用户自填的 AI / Canvas 地址 |
| 通知与精确闹钟（`POST_NOTIFICATIONS` / `SCHEDULE_EXACT_ALARM`） | 用户授权后启用 | 日程提醒、闹钟强提醒大卡与闹钟流 TTS | 仅本地调度 |
| 通知访问权限（`BIND_NOTIFICATION_LISTENER_SERVICE`） | **默认关闭** | 用户在「记账设置」主动开启后，仅解析所选支付渠道通知 | 仅本地解析，无关通知不留存正文 |
| 安装未知应用（`REQUEST_INSTALL_PACKAGES`） | 升级时请求 | 校验官方签名 APK 通过后，调起系统安装器完成原地升级 | 仅安装校验通过的官方签名包 |
| 系统日历读取（`READ_CALENDAR`） | 仅迁移时请求 | 用户主动选择从系统日历一次性导入已有日程 | 仅本地读取 |

---

## 项目架构

```text
PowerFocus/
├── app/src/main/java/
│   ├── dev/powerfulcalendar/   # 衍生自 Powerful-Calendar (GPL-2.0) 的时间内核、时间轴与皮肤运行时
│   │   ├── core/               # PowerStore SQLite、RRULE 重复引擎、DraftDeck 协议、Envelope 备份
│   │   ├── ai/                 # 结构化日程提案解析与幂等批量提交
│   │   ├── interop/            # ICS、系统日历、DOCX/XLSX 提取
│   │   ├── reminders/          # 精确闹钟调度与执行账本
│   │   └── ui/v2/              # 时间轴、月历、待处理审核中心与皮肤宿主
│   └── dev/powerfocus/         # PowerFocus 独立 Clean-Room 模块 (GPL-2.0)
│       ├── focus/              # 双轨专注链、每日打卡、侦查计时器、独立 SQLite 存储
│       ├── bookkeeping/        # 多账户记账、CSV 导入撤销、支付通知监听与本地解析
│       ├── course/             # 5 格式课表解析器、单窗编辑预览与单双周入库提交
│       ├── update/             # GitHub 正式版检查器、重定向安全下载、APK 验签与系统安装调起
│       ├── canvas/             # Canvas LMS REST 客户端、去重同步与昼间 WorkManager
│       ├── ai/                 # SSE 流式多模态客户端、图片压缩、Markdown 渲染
│       ├── reminders/          # Wakeup 风格强提醒大卡与闹钟流 TTS 前台服务
│       ├── widget/             # 3 款 Glance 桌面小组件与去抖刷新
│       ├── theme/              # 6 套精选皮肤、明暗外观、字号缩放与左右手热区
│       ├── onboarding/         # 首次用户协议、4 步引导与完整使用说明
│       └── ergonomics/         # 人机工效设置与设置页集成面板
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
# 运行全部 605+ 项单元测试（含时间内核、时间轴、支付通知记账、课表导入与自动更新测试）
.\gradlew.bat :app:testDebugUnitTest --no-daemon --console=plain

# 构建 Debug APK（输出至 app/build/outputs/apk/debug/app-debug.apk）
.\gradlew.bat :app:assembleDebug --no-daemon --console=plain
```

### 正式签名与发布官方 Release

本仓库**不包含任何密钥或密码**，且 `app/build.gradle.kts` 在缺少仓库外正式签名材料或证书指纹与 [`gradle/expected-signing-sha256.txt`](gradle/expected-signing-sha256.txt) 不一致时会主动中止构建。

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
- `app/src/main/java/dev/powerfulcalendar/` 衍生自 [**ShakeCrane/Powerful-Calendar**](https://github.com/ShakeCrane/Powerful-Calendar)（GPL-2.0），感谢原作者打造的严谨时间内核与中央缩放时间轴。
- `app/src/main/java/dev/powerfocus/` 为 PowerFocus 独立编写的 Clean-Room 模块，同样以 GPL-2.0 协议开放源码。
