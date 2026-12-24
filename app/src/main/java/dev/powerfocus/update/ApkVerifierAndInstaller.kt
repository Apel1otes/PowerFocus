package dev.powerfocus.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.security.MessageDigest

sealed interface ApkVerificationResult {
    data class Valid(
        val packageName: String,
        val versionCode: Long,
        val signerSha256s: Set<String>
    ) : ApkVerificationResult

    data class Invalid(val reason: String) : ApkVerificationResult
}

sealed interface InstallLaunchResult {
    data object Launched : InstallLaunchResult
    data object InstallPermissionRequired : InstallLaunchResult
    data class Failed(val reason: String) : InstallLaunchResult
}

/**
 * Verifies downloaded APK package name, signing certificate SHA-256, and monotonic versionCode
 * before invoking Android's system package installer for an in-place upgrade that preserves all
 * user databases and preferences.
 */
object ApkVerifierAndInstaller {

    fun updateCacheDir(context: Context): File =
        File(context.applicationContext.cacheDir, "updates").apply { mkdirs() }

    fun targetApkFile(context: Context, release: ReleaseInfo): File {
        val safeName = release.apkFileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "powerfocus-${release.versionCode}.apk" }
        return File(updateCacheDir(context), safeName)
    }

    /**
     * Pure verification rule tested directly in JUnit:
     * - Package name MUST match the installed app (`dev.powerfocus`).
     * - Archive versionCode MUST be strictly greater than installed `currentVersionCode`.
     * - Archive MUST be signed and share an official signing certificate SHA-256 with the
     *   currently installed app (or explicitly pinned official certificate).
     */
    fun verifyApkMetadata(
        expectedPackageName: String,
        currentVersionCode: Long,
        trustedSignerSha256s: Set<String>,
        archivePackageName: String?,
        archiveVersionCode: Long?,
        archiveSignerSha256s: Set<String>
    ): ApkVerificationResult {
        if (archivePackageName.isNullOrBlank()) {
            return ApkVerificationResult.Invalid("无法解析 APK 包名，安装包可能已损坏")
        }
        if (archivePackageName != expectedPackageName) {
            return ApkVerificationResult.Invalid(
                "APK 包名不匹配（预期 $expectedPackageName，实际 $archivePackageName），已拒绝安装"
            )
        }
        if (archiveVersionCode == null || archiveVersionCode <= currentVersionCode) {
            return ApkVerificationResult.Invalid(
                "APK 版本号（${archiveVersionCode ?: "未知"}）未高于当前版本（$currentVersionCode），已拒绝降级或重复安装"
            )
        }
        if (archiveSignerSha256s.isEmpty()) {
            return ApkVerificationResult.Invalid("APK 缺少有效数字签名，已拒绝安装")
        }
        if (trustedSignerSha256s.isEmpty()) {
            return ApkVerificationResult.Invalid("无法读取当前应用签名证书，无法校验安装包可信度")
        }
        val normTrusted = trustedSignerSha256s.map { it.replace(":", "").lowercase() }.toSet()
        val normArchive = archiveSignerSha256s.map { it.replace(":", "").lowercase() }.toSet()
        if (normArchive.none { it in normTrusted }) {
            return ApkVerificationResult.Invalid("APK 签名证书与当前官方应用签名不一致，已删除安装包")
        }
        return ApkVerificationResult.Valid(
            packageName = archivePackageName,
            versionCode = archiveVersionCode,
            signerSha256s = normArchive
        )
    }

    fun verifyDownloadedApk(
        context: Context,
        apkFile: File,
        currentVersionCode: Long,
        pinnedSigningSha256: String = ""
    ): ApkVerificationResult {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            return ApkVerificationResult.Invalid("安装包不存在或为空")
        }
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }

        val archiveInfo = runCatching {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
        }.getOrNull()

        val trustedCerts = if (pinnedSigningSha256.isNotBlank()) {
            setOf(pinnedSigningSha256.replace(":", "").lowercase())
        } else {
            installedAppSignerSha256s(context)
        }

        val archiveVersionCode = archiveInfo?.let { extractVersionCode(it) }
        val archiveCerts = archiveInfo?.let { extractSignerSha256s(it) }.orEmpty()

        val result = verifyApkMetadata(
            expectedPackageName = context.packageName,
            currentVersionCode = currentVersionCode,
            trustedSignerSha256s = trustedCerts,
            archivePackageName = archiveInfo?.packageName,
            archiveVersionCode = archiveVersionCode,
            archiveSignerSha256s = archiveCerts
        )
        if (result is ApkVerificationResult.Invalid) {
            apkFile.delete()
        }
        return result
    }

    fun installedAppSignerSha256s(context: Context): Set<String> {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val pkgInfo = runCatching {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, flags)
        }.getOrNull() ?: return emptySet()
        return extractSignerSha256s(pkgInfo)
    }

    private fun extractVersionCode(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }

    private fun extractSignerSha256s(info: PackageInfo): Set<String> {
        val sigBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo
            val signers = if (signingInfo == null) emptyArray()
            else if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners
            else signingInfo.signingCertificateHistory
            signers?.map { it.toByteArray() }.orEmpty()
        } else {
            @Suppress("DEPRECATION")
            info.signatures?.map { it.toByteArray() }.orEmpty()
        }
        return sigBytes.mapTo(linkedSetOf()) { sha256Hex(it) }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    fun launchSystemInstaller(context: Context, apkFile: File): InstallLaunchResult {
        if (!apkFile.exists()) return InstallLaunchResult.Failed("安装包已被清理，请重新下载")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching {
                context.startActivity(permIntent)
                InstallLaunchResult.InstallPermissionRequired
            }.getOrElse {
                InstallLaunchResult.Failed("无法打开「安装未知应用」权限页面：${it.message}")
            }
        }

        return runCatching {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            InstallLaunchResult.Launched
        }.getOrElse { err ->
            InstallLaunchResult.Failed("无法调起系统安装器：${err.message}")
        }
    }
}
