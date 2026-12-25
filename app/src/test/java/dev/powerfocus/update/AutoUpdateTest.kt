package dev.powerfocus.update

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import dev.powerfulcalendar.core.PowerStore
import dev.powerfulcalendar.ui.v2.PowerCalApp
import dev.powerfulcalendar.ui.v2.PowerCalTheme
import dev.powerfocus.onboarding.OnboardingPrefs
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class AutoUpdateTest {
    @get:Rule val ui = createComposeRule()

    @Test
    fun updateSourceDefaultsToPowerFocusAndNeverUsesUpstreamPowerCal() {
        assertEquals("Apel1otes/PowerFocus", UpdateConfig.DEFAULT_REPO)
        assertEquals(
            "https://api.github.com/repos/Apel1otes/PowerFocus/releases/latest",
            UpdateConfig.resolveLatestReleaseUrl(UpdateConfig.DEFAULT_REPO)
        )
        assertEquals(
            "Apel1otes/PowerFocus",
            UpdateConfig.sanitizeRepoSpec("ShakeCrane/Powerful-Calendar")
        )
        assertEquals(
            "https://api.github.com/repos/my-org/PowerFocus-Fork/releases/latest",
            UpdateConfig.resolveLatestReleaseUrl("my-org/PowerFocus-Fork")
        )
    }

    @Test
    fun checkLatestOfficialReleaseCoversNewVersionUpToDatePrereleaseAndOffline() {
        val currentPayload = AtomicReference(
            """
            {
              "tag_name": "v1.3.0",
              "draft": false,
              "prerelease": false,
              "body": "versionCode: 1300\n- 时间轴并排与课表专栏\n- 支付通知自动记账",
              "html_url": "https://github.com/Apel1otes/PowerFocus/releases/tag/v1.3.0",
              "assets": [
                {
                  "name": "PowerFocus-v1.3.0-release.apk",
                  "browser_download_url": "http://127.0.0.1:0/apk",
                  "size": 23
                }
              ]
            }
        """.trimIndent()
        )

        val apkBytes = "MOCK_SIGNED_APK_PAYLOAD".toByteArray()
        val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        val running = AtomicBoolean(true)
        val serverThread = thread(isDaemon = true) {
            while (running.get()) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                try {
                    socket.use { s ->
                        val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                        val requestLine = reader.readLine().orEmpty()
                        while (true) {
                            val h = reader.readLine() ?: break
                            if (h.isEmpty()) break
                        }
                        val out = s.getOutputStream()
                        if (requestLine.contains("/download-redirect.apk")) {
                            val header = "HTTP/1.1 302 Found\r\nLocation: http://127.0.0.1:$port/download.apk\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                            out.write(header.toByteArray(Charsets.US_ASCII))
                        } else if (requestLine.contains("/download.apk")) {
                            val header = "HTTP/1.1 200 OK\r\nContent-Length: ${apkBytes.size}\r\nConnection: close\r\n\r\n"
                            out.write(header.toByteArray(Charsets.US_ASCII))
                            out.write(apkBytes)
                        } else {
                            val body = currentPayload.get()
                                .replace("http://127.0.0.1:0/apk", "http://127.0.0.1:$port/download-redirect.apk")
                                .toByteArray(Charsets.UTF_8)
                            val header = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                            out.write(header.toByteArray(Charsets.US_ASCII))
                            out.write(body)
                        }
                        out.flush()
                    }
                } catch (_: Exception) {
                }
            }
        }

        try {
            val cfg = UpdateConfig(repoSpec = "http://127.0.0.1:$port/releases/latest")

            // 1. Newer official version available (1300 > 1000)
            val available = GitHubReleaseUpdateClient.checkLatestOfficialRelease(cfg, currentVersionCode = 1000)
            assertTrue(available is UpdateCheckResult.UpdateAvailable)
            val rel = (available as UpdateCheckResult.UpdateAvailable).release
            assertEquals("1.3.0", rel.versionName)
            assertEquals(1300, rel.versionCode)
            assertTrue(rel.releaseNotes.contains("课表专栏"))

            // Download flow works atomically with progress callback
            val tmpFile = File(RuntimeEnvironment.getApplication().cacheDir, "updates/test-download.apk")
            var lastProgress = 0f
            val dl = GitHubReleaseUpdateClient.downloadApk(rel.apkDownloadUrl, tmpFile, onProgress = { lastProgress = it })
            assertTrue(dl.isSuccess)
            assertEquals(1f, lastProgress, 0.01f)
            assertArrayEquals(apkBytes, tmpFile.readBytes())
            tmpFile.delete()

            // 2. Already on latest version (1300 <= 1300)
            val upToDate = GitHubReleaseUpdateClient.checkLatestOfficialRelease(cfg, currentVersionCode = 1300)
            assertTrue(upToDate is UpdateCheckResult.UpToDate)

            // 3. Prerelease must NOT be treated as an official release update
            currentPayload.set(currentPayload.get().replace("\"prerelease\": false", "\"prerelease\": true"))
            val prereleaseIgnored = GitHubReleaseUpdateClient.checkLatestOfficialRelease(cfg, currentVersionCode = 1000)
            assertTrue(prereleaseIgnored is UpdateCheckResult.UpToDate)
        } finally {
            running.set(false)
            runCatching { server.close() }
            serverThread.join(1000)
        }

        // 4. Offline / unreachable server fails gracefully without throwing or blocking
        val closedPort = ServerSocket(0).use { it.localPort }
        val offlineCfg = UpdateConfig(repoSpec = "http://127.0.0.1:$closedPort/releases/latest")
        val offline = GitHubReleaseUpdateClient.checkLatestOfficialRelease(
            offlineCfg,
            currentVersionCode = 1000,
            connectTimeoutMs = 1_500,
            readTimeoutMs = 1_500
        )
        assertTrue(offline is UpdateCheckResult.OfflineOrFailed)
        assertTrue((offline as UpdateCheckResult.OfflineOrFailed).isNetworkError)
    }

    @Test
    fun apkVerificationEnforcesPackageNameMonotonicVersionCodeAndSigningCertificate() {
        val officialCert = "03306eec216c17744267d1f180efc931e46d6ca39be3966b700709523baf5474"
        val attackerCert = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"

        // Valid upgrade
        val ok = ApkVerifierAndInstaller.verifyApkMetadata(
            expectedPackageName = "dev.powerfocus",
            currentVersionCode = 1000L,
            trustedSignerSha256s = setOf(officialCert),
            archivePackageName = "dev.powerfocus",
            archiveVersionCode = 1200L,
            archiveSignerSha256s = setOf(officialCert)
        )
        assertTrue(ok is ApkVerificationResult.Valid)

        // Wrong package name
        val badPkg = ApkVerifierAndInstaller.verifyApkMetadata(
            expectedPackageName = "dev.powerfocus",
            currentVersionCode = 1000L,
            trustedSignerSha256s = setOf(officialCert),
            archivePackageName = "com.evil.spoof",
            archiveVersionCode = 1200L,
            archiveSignerSha256s = setOf(officialCert)
        )
        assertTrue(badPkg is ApkVerificationResult.Invalid)

        // Same or older versionCode (downgrade rejected)
        val downgrade = ApkVerifierAndInstaller.verifyApkMetadata(
            expectedPackageName = "dev.powerfocus",
            currentVersionCode = 1000L,
            trustedSignerSha256s = setOf(officialCert),
            archivePackageName = "dev.powerfocus",
            archiveVersionCode = 1000L,
            archiveSignerSha256s = setOf(officialCert)
        )
        assertTrue(downgrade is ApkVerificationResult.Invalid)

        // Mismatched signing certificate rejected
        val badSig = ApkVerifierAndInstaller.verifyApkMetadata(
            expectedPackageName = "dev.powerfocus",
            currentVersionCode = 1000L,
            trustedSignerSha256s = setOf(officialCert),
            archivePackageName = "dev.powerfocus",
            archiveVersionCode = 1200L,
            archiveSignerSha256s = setOf(attackerCert)
        )
        assertTrue(badSig is ApkVerificationResult.Invalid)
    }

    @Test
    fun offlineColdStartEntersHomeTimelineWithoutBlockingOrPopups() {
        val ctx = RuntimeEnvironment.getApplication()
        val closedPort = ServerSocket(0).use { it.localPort }
        OnboardingPrefs.acceptAgreement(ctx)
        OnboardingPrefs.completeOnboarding(ctx)
        ctx.getSharedPreferences("powercal-onboarding", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("system-calendar-import-asked", true).apply()
        UpdatePrefs.save(
            ctx,
            UpdateConfig(
                repoSpec = "http://127.0.0.1:$closedPort/releases/latest",
                autoCheckOnLaunch = true,
                autoDownload = false
            )
        )
        val store = PowerStore(ctx, "offline-cold-start-${System.nanoTime()}.db")
        try {
            ui.setContent {
                PowerCalTheme {
                    PowerCalApp(store = store)
                }
            }
            ui.waitForIdle()
            ui.onNodeWithTag("timeline-viewport").assertIsDisplayed()
        } finally {
            store.close()
        }
    }
}
