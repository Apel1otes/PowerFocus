package dev.powerfocus.update

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.powerfulcalendar.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Release update dialog shown only when a newer official GitHub Release (`versionCode` higher
 * than installed) is detected. Downloads, verifies packageName/signature/versionCode, and invokes
 * the Android system installer while preserving local data and settings.
 */
@Composable
fun ReleaseUpdateDialog(
    release: ReleaseInfo,
    currentVersionCode: Int = BuildConfig.VERSION_CODE,
    autoStartDownload: Boolean = false,
    onDismiss: () -> Unit,
    onNotice: (String) -> Unit
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()

    var config by remember { mutableStateOf(UpdatePrefs.load(appContext)) }
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var verifiedApk by remember { mutableStateOf<File?>(null) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }

    fun startDownloadAndVerify() {
        if (downloading) return
        downloading = true
        errorText = null
        statusText = "正在下载官方安装包 ${release.apkFileName}…"
        scope.launch {
            val dest = ApkVerifierAndInstaller.targetApkFile(appContext, release)
            val dl = withContext(Dispatchers.IO) {
                GitHubReleaseUpdateClient.downloadApk(
                    downloadUrl = release.apkDownloadUrl,
                    destFile = dest,
                    onProgress = { p -> progress = p }
                )
            }
            dl.onSuccess { file ->
                statusText = "正在校验包名、数字签名与版本号…"
                val verify = withContext(Dispatchers.IO) {
                    ApkVerifierAndInstaller.verifyDownloadedApk(
                        context = appContext,
                        apkFile = file,
                        currentVersionCode = currentVersionCode.toLong(),
                        pinnedSigningSha256 = config.expectedSigningSha256
                    )
                }
                downloading = false
                when (verify) {
                    is ApkVerificationResult.Valid -> {
                        verifiedApk = file
                        statusText = "校验通过（包名与签名一致，versionCode ${verify.versionCode}），点击即可调起系统升级安装。"
                    }
                    is ApkVerificationResult.Invalid -> {
                        verifiedApk = null
                        statusText = null
                        errorText = verify.reason
                    }
                }
            }.onFailure { err ->
                downloading = false
                statusText = null
                errorText = err.message ?: "下载失败，请检查网络连接"
            }
        }
    }

    LaunchedEffect(release.versionCode, autoStartDownload) {
        if (autoStartDownload && verifiedApk == null) {
            startDownloadAndVerify()
        }
    }

    AlertDialog(
        onDismissRequest = { if (!downloading) onDismiss() },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("发现新版本 v${release.versionName}", fontWeight = FontWeight.Bold)
                Text(
                    "当前 versionCode $currentVersionCode → 新版 ${release.versionCode}（升级保留现有数据与设置）",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp)
                ) {
                    Text(
                        release.releaseNotes,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .padding(12.dp)
                            .verticalScroll(rememberScrollState())
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("发现正式新版时自动下载", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = config.autoDownload,
                        onCheckedChange = { checked ->
                            config = config.copy(autoDownload = checked)
                            UpdatePrefs.save(appContext, config)
                        }
                    )
                }

                if (downloading) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                statusText?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                errorText?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            val readyFile = verifiedApk
            if (readyFile != null) {
                Button(onClick = {
                    when (val launch = ApkVerifierAndInstaller.launchSystemInstaller(context, readyFile)) {
                        InstallLaunchResult.Launched -> {
                            onNotice("已调起 Android 系统安装器，将保留现有数据升级")
                            onDismiss()
                        }
                        InstallLaunchResult.InstallPermissionRequired -> {
                            statusText = "请先在系统设置中允许 PowerFocus 安装未知应用，返回后再次点击「立即安装」。"
                        }
                        is InstallLaunchResult.Failed -> {
                            errorText = launch.reason
                        }
                    }
                }) { Text("立即安装") }
            } else {
                Button(
                    enabled = !downloading,
                    onClick = { startDownloadAndVerify() }
                ) { Text(if (downloading) "下载中…" else "立即更新") }
            }
        },
        dismissButton = {
            TextButton(enabled = !downloading, onClick = onDismiss) { Text("稍后再说") }
        }
    )
}
