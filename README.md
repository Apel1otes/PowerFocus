<p align="left">
  <img src="docs/assets/powerfocus-icon.png" alt="PowerFocus Icon" width="84" height="84" />
</p>

# PowerFocus

> **本地优先、高人机工效的 Android 时间轴 × 专注 × 记账 × 课表 × 流式多模态 AI 系统**  
> 基于 [Powerful Calendar (PowerCal)](https://github.com/ShakeCrane/Powerful-Calendar)（GPL-2.0）严谨的时间内核与双指缩放时间轴，干净重构并融合双轨专注链、Canvas 作业同步、流式视觉/OCR AI 助手、Wakeup 风格强提醒 TTS 与 Glance 桌面小组件。

[![License: GPL v2](https://img.shields.io/badge/License-GPL%20v2-blue.svg)](LICENSE)

---

## 核心特性

### 1. 缩放时间轴 + 严谨日历内核 + Canvas 课表/作业同步
- **中央双指缩放时间轴**：左侧点状闹钟、右侧活动区间与截止标记，支持重叠稳定分轨折叠与按年/月跳转。
- **确定性时间内核**：永久 `eventSeq` 序号、递增修订、幂等提交、完整 RRULE 重复系列与单次例外 `occurrenceKey`，支持 ICS、系统日历一次性迁移及 DOCX/XLSX/图片解析。
- **Canvas LMS 作业自动同步**（`dev.powerfocus.canvas`）：支持配置校园 Canvas 域名与 Personal Access Token，按课程/作业 ID 幂等去重写入时间轴截止项；内置 **昼间每小时自动同步（08:00–23:00，夜间静默跳过）**。

### 2. 高人机工效双轨专注系统（`dev.powerfocus.focus`）
- **专注链（4 层树状任务）**：最多 4 层树状拆解 + 叶子内嵌步骤清单 + 计时中直接勾选/随手加步 + 隐藏已完成整支联动 + 与时间轴日程/作业 `#N` 双向绑定。
- **每日打卡**：连胜火焰（鼓励式连胜算法）、近 7 天点阵、按 **每 5 分钟拆分的分格进度条**、一键 `+5分` 与 4 秒可撤销回滚。
- **低门槛 5 分钟侦查启动**：底栏拇指热区放置「5 分侦查（可调 3/5/10/15m）」「25 分番茄」「自由正计时」大按钮；侦查完成后支持一句话回想与一键「+ 拆子任务 / + 加步骤」，降低开工阻力。
- **跨模块一键专注**：在时间轴/日历任意事件编辑卡中，点击 `⚡ 5分侦查` 即可直接跳转专注页并绑定该事件。

### 3. 本地记账与账单导入（`dev.powerfocus.bookkeeping`）
- **多账户与月度预算报表**：内置微信钱包 / 支付宝 / 校园卡 / 储蓄卡，精确分整数运算防浮点误差；支持月度净支出（自动扣除退款）、预算进度条（≥ 80% 琥珀提醒）与可折叠分类占比报表。
- **微信 / 支付宝 CSV 账单导入**：自动兼容 UTF-8 / GB18030 编码，基于 SHA-256 哈希自动去重、关键词自动分类，并支持整批导入 **一键原子撤销**（同步恢复账户余额）。
- **支付草稿与票据附件**：支持粘贴支付通知文本或离线中文 OCR 识别校园卡/消费截图生成待确认草稿，每笔流水支持关联最多 9 个本地票据附件与 4 秒撤销。

### 4. 流式多模态 AI 助手 + 集中式「待处理」草稿审核中心（`dev.powerfocus.ai`）
- **SSE 实时流式对话 + Markdown 排版**：支持标题、粗斜体、列表与代码块实时渲染；兼容非流式 OpenAI 接口自动回退。
- **多图识别（最多 3 张）双模切换**：支持自动压缩后的视觉模型直传（`image_url`）与本地离线 **ML Kit 中文 OCR** 双模一键切换。
- **安全提案闭环**：本地日历与专注上下文快照包裹在 `<user_data>` 防注入边界内；所有日程变更均路由至 PowerCal 的集中「待处理」审核中心（`DraftDeck`），支持二次核对、批量授权与幂等提交。

### 4. Wakeup 风格强提醒大卡 + 闹钟流 TTS + Glance 桌面小组件
- **全屏强提醒大卡**（`dev.powerfocus.reminders`）：闹钟级提醒到点展示高对比大卡，拇指热区提供「知道了 · 停止播报」「⚡ 5分侦查」「10分后提醒」。
- **闹钟流 TTS 语音播报**：前台 `mediaPlayback` 服务通过 `USAGE_ALARM` 音频流朗读自定义模板（支持 `{title}` `{location}` `{summary}` 与夜间免打扰），播完自动停止。
- **3 款 Android Glance 桌面小组件**（`dev.powerfocus.widget`）：今日时间轴、快捷 5 分侦查与 `+5m` 打卡、今日摘要，随本地数据变更自动去抖刷新。

### 5. 6 套精选主题皮肤、首次引导与深度人机工效
- **内置 6 套精选主题皮肤一键切换**（`dev.powerfocus.theme`）：**纸白手账 / 冷雾琉璃 / 松烟墨韵 / 落日陶土 / 星夜靛蓝 / 高对比护眼**，均带浅色与深色双套高精度对比配色，并支持 **跟随系统 / 浅色 / 深色** 实时切换；同时完整保留 `.pcskin` v1/v2/v3 外部皮肤包导入与双指 8 击紧急回退原生机制。
- **人机工效增强**：支持 **左手 / 右手单手握持热区镜像**、**三档字号阅读舒适度（紧凑 / 标准 / 大字护眼）**、时间轴「下一项」一眼概览与一键专注、专注页几何环形进度盘、触觉反馈与 4 秒撤销提示条。
- **用户协议与隐私声明、4 步引导式使用指南与完整使用说明手册**（`dev.powerfocus.onboarding`）：首次打开按序完成协议确认与默认专注时长引导，设置页随时可重读与重走引导。
- 内置纯离线单文件交互式 HTML 原型：[docs/demo/powerfocus-demo.html](docs/demo/powerfocus-demo.html)，无需编译即可在浏览器预览 6 套皮肤与完整流程。

---

## 项目结构

```text
app/src/main/java/
├── dev/powerfulcalendar/   # 继承自 Powerful-Calendar (GPL-2.0) 的时间内核、时间轴、草稿中心与皮肤运行时
│   ├── core/               # PowerStore SQLite、重复规则引擎、草稿协议、Envelope 备份
│   ├── ai/                 # 结构化提案解析、批量授权执行
│   ├── interop/            # ICS、系统日历、DOCX/XLSX 文件提取
│   ├── reminders/          # 精确闹钟调度、执行账本、通知分发
│   └── ui/v2/              # 时间轴、月历、草稿中心、AI 对话与皮肤壳层
└── dev/powerfocus/         # PowerFocus 全新 Clean-Room 扩展模块 (GPL-2.0)
    ├── focus/              # 双轨专注链、每日打卡、5分钟侦查计时器、独立 SQLite 存储
    ├── bookkeeping/        # 多账户本地记账、微信/支付宝 CSV 去重导入与批次撤销、支付草稿、月度预算报表
    ├── canvas/             # Canvas LMS REST 客户端、去重同步引擎、昼间 WorkManager 任务
    ├── ai/                 # SSE 流式多模态客户端、图片压缩、Compose Markdown 渲染器
    ├── reminders/          # Wakeup 风格强提醒 Activity、闹钟流 TTS 前台服务
    ├── widget/             # 3 款 Glance 桌面小组件与去抖刷新器
    ├── theme/              # 6 套精选主题皮肤、明暗外观、字号缩放与左右手热区状态管理
    ├── onboarding/         # 首次打开用户协议、4 步引导式指南与使用说明手册
    └── ergonomics/         # 人机工效偏好与设置集成卡片
```

---

## 构建与测试

环境要求：**JDK 17+**、**Android SDK（compileSdk 36）**。将本机 SDK 路径写入未纳入版本控制的 `local.properties`：

```powershell
# 运行全部单元测试（含 PowerCal 内核测试与 PowerFocus 新模块测试）
.\gradlew.bat :app:testDebugUnitTest --no-daemon --console=plain

# 构建 Debug APK
.\gradlew.bat :app:assembleDebug --no-daemon --console=plain
```

构建产物：`app/build/outputs/apk/debug/app-debug.apk`。

---

## 隐私与开源协议

- **本地优先、无自有云端服务器**：日历、专注与打卡数据均存储在设备本地 SQLite 数据库中；仅在用户主动配置并使用 AI 接口或 Canvas 同步时向用户自填地址发起请求。
- **开源协议**：本项目遵循 **GNU General Public License v2.0 (GPL-2.0)** 开源，详见 [LICENSE](LICENSE) 与 [NOTICE](NOTICE)。
  - `dev.powerfulcalendar.*` 源自 [ShakeCrane/Powerful-Calendar](https://github.com/ShakeCrane/Powerful-Calendar)（GPL-2.0）。
  - `dev.powerfocus.*` 为针对 PowerFocus 独立编写的 Clean-Room 实现（GPL-2.0）。
