# PowerFocus 版本号、正式签名与 GitHub Releases 发版规范

**目的**：让首次正式安装成为之后所有长期无缝自动更新的锚点。包名（`dev.powerfocus`）、长期正式签名证书与单调递增的 `versionCode` 共同决定 Android 是否允许原地覆盖升级并保留所有本地日程、记账与设置数据。

> ⚠️ **从 Debug / Alpha 预览版迁移提示**：若手机上曾安装过 Debug 签名的 `v1.0.0-alpha`～`v1.3.0-alpha`，Android 不允许不同签名直接覆盖安装。请先在「设置 → 数据备份与恢复」导出并校验备份，再卸载 Debug 预览版、安装正式 Release APK 并恢复备份。

## 1. 四个版本轴彼此独立

| 版本 | 当前值 | 位置 | 何时变化 |
| --- | --- | --- | --- |
| `applicationId` | `dev.powerfocus` | `app/build.gradle.kts` | **永不变化**（变化等于另一个应用） |
| APK `versionCode` / `versionName` | 见 `gradle/version.properties` | 唯一来源 | 每次正式对外发行 |
| SQLite schema version | `PowerStore.VERSION = 5` | `core/PowerStore.kt` | 仅当数据库迁移 |
| Backup format version | `BackupEnvelope.FORMAT_VERSION = 1` | `core/BackupEnvelope.kt` | 仅当备份 Envelope 结构变化 |

禁止把 schema 或 backup 版本直接当作 APK 版本号，反之亦然。

## 2. versionCode 规则与自动更新识别

- 唯一来源：`gradle/version.properties`（首版公开正式发行：`versionCode=1300`、`versionName=1.3.0`，与 SemVer 映射 `1*1000 + 3*100 + 0 = 1300` 对齐）。
- 历史记录：`gradle/published-versions.txt` 记录**已经发布**的版本（格式 `code=name`，只追加不修改）。
- 构建时守卫：`app/build.gradle.kts` 要求 `gradle/version.properties` 中的 `versionCode` **严格大于** `gradle/published-versions.txt` 的最大值。
  - 打 `v1.3.0` 标签并构建发布时，`published-versions.txt` 保持为此前最大已发布值，以保证检出 tag 仍可复现构建；
  - 发布完成后开启下一开发周期（例如 `1.3.1` / `1301`）时，再将 `1300=1.3.0` 追加到 `gradle/published-versions.txt` 并同步递增 `gradle/version.properties`（脚本 `-PrepareNextDev` 参数可一键完成）。
- 自动更新（`dev.powerfocus.update.GitHubReleaseUpdateClient`）每次冷启动访问：
  `https://api.github.com/repos/Apel1otes/PowerFocus/releases/latest`
  - 仅识别**正式版**（非 Draft、非 Pre-release）；
  - 优先从 Release 正文读取 `versionCode: <N>`，其次匹配 APK 文件名与 SemVer 标签；
  - 仅下载并安装 `packageName == dev.powerfocus`、`versionCode > 当前版本`、且**签名证书 SHA-256 与当前已安装正式版一致**的 APK。

## 3. Release 签名材料（严禁入库）

**本仓库不包含、也不应包含任何 keystore、别名或密码。** `.gitignore` 已排除
`*.jks`、`*.keystore`、`*.p12`、`*.pfx`、`keystore.properties`、`signing.properties`。

构建从**仓库外**读取以下四个环境变量（或同名 Gradle 属性）：

```text
POWERCAL_KEYSTORE            # 仓库外绝对路径，默认 %USERPROFILE%\.powerfocus-signing\powerfocus-release.jks
POWERCAL_KEYSTORE_PASSWORD
POWERCAL_KEY_ALIAS           # 默认 powerfocus
POWERCAL_KEY_PASSWORD
```

- 四项齐全且 keystore 文件存在时，`assembleRelease` 自动启用正式签名并在 `preReleaseBuild` 运行 `verifyReleaseCertificate`。
- 任何一项缺失时，`assembleRelease` / `bundleRelease` 会明确失败，**绝不静默产出 Debug 签名或未签名 APK 冒充正式版**。
- 长期证书须由维护者本人在本地受控终端生成（RSA 4096，有效期 10000 天 ≈ 27.4 年），并做**至少两份离线加密备份**（如加密 U 盘 / 密码管理器）。密码不得进入仓库、聊天记录或日志。
- **同一把证书用于此后所有正式版本**；一旦丢失或更换，已安装用户将无法原地覆盖升级。

### 证书指纹锁定（`gradle/expected-signing-sha256.txt`）

首次生成长期证书后，将**公钥证书的 SHA-256 指纹**（64 位小写十六进制，非私密信息）写入
`gradle/expected-signing-sha256.txt` 并提交入库：

- 文件为空时，`verifyReleaseCertificate` 拒绝构建正式版；
- 证书指纹与记录不符时，构建立即中止，防止误用其它密钥签名；
- 一致时，Gradle 输出 `Release certificate verified: SHA-256 …` 并将该指纹写入 `BuildConfig.EXPECTED_SIGNING_SHA256` 供设置页展示核验。

## 4. 一键安全签名与发布脚本（推荐）

在仓库根目录用**你本人的 PowerShell 终端**运行（脚本使用 `Read-Host -AsSecureString` 掩码输入密码，不在终端回显、不写入磁盘或聊天记录、退出时清空环境变量）：

```powershell
# 1) 首次使用：交互生成仓库外 Keystore、锁定公钥 SHA-256、测试 + 构建正式 APK + apksigner/aapt2 校验 + 拷贝到桌面 + 发布 GitHub 正式 Release
.\tools\release-publish.ps1 -Publish

# 2) 仅本地构建与校验正式 APK（不提交/不发布到 GitHub）
.\tools\release-publish.ps1

# 3) 发布后同步登记 gradle/published-versions.txt 并为下个开发版递增 version.properties
.\tools\release-publish.ps1 -Publish -PrepareNextDev
```

若偏好手工执行分步命令：

```powershell
# 生成仓库外长期 PKCS12 证书（RSA 4096，有效期 10000 天）
New-Item -ItemType Directory -Force "$env:USERPROFILE\.powerfocus-signing" | Out-Null
keytool -genkeypair -keystore "$env:USERPROFILE\.powerfocus-signing\powerfocus-release.jks" `
  -storetype PKCS12 -keyalg RSA -keysize 4096 -validity 10000 -alias powerfocus

# 查看公钥证书 SHA-256 并写入 gradle/expected-signing-sha256.txt
keytool -list -v -keystore "$env:USERPROFILE\.powerfocus-signing\powerfocus-release.jks" -alias powerfocus

# 在当前会话临时注入环境变量并构建正式版
$env:POWERCAL_KEYSTORE="$env:USERPROFILE\.powerfocus-signing\powerfocus-release.jks"
$env:POWERCAL_KEYSTORE_PASSWORD="<your-password>"
$env:POWERCAL_KEY_ALIAS="powerfocus"
$env:POWERCAL_KEY_PASSWORD="<your-password>"
.\gradlew.bat :app:testDebugUnitTest :app:assembleRelease --no-daemon --console=plain
```

## 5. 真机升级验收清单

- 从正式签名 Release APK 新装：验证时间轴拖动/并排、记账、课表导入及备份导出。
- 运行 `apksigner verify --print-certs PowerFocus-v1.3.0-release.apk`，核对 SHA-256 与 `gradle/expected-signing-sha256.txt` 一致。
- 验证冷启动自动更新：当前版本等于 GitHub Latest 时静默不打扰；发布更高 `versionCode` 且同证书签名的正式版后，提示更新、下载、校验包名/签名/版本并调起系统原地覆盖安装（保留所有数据）。
- 断网冷启动不阻塞首页、无错误弹窗。
