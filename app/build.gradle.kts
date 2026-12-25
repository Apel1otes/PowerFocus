import java.security.KeyStore
import java.security.MessageDigest
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// --- Released package version: one source of truth, independent of DB/backup versions ---------
val versionProperties = Properties().apply {
    val file = rootProject.file("gradle/version.properties")
    require(file.exists()) { "缺少 gradle/version.properties（APK 版本号的唯一来源）" }
    file.inputStream().use { load(it) }
}
val appVersionCode = versionProperties.getProperty("versionCode").toIntOrNull()
    ?: error("gradle/version.properties 缺少有效 versionCode")
val appVersionName = versionProperties.getProperty("versionName")
    ?: error("gradle/version.properties 缺少 versionName")
val d05QaApplicationIdSuffix = providers.gradleProperty("powercal.d05QaSuffix")
    .orNull
    ?.also { suffix ->
        require(Regex("""^\.d05qa[a-z0-9]+$""").matches(suffix)) {
            "powercal.d05QaSuffix must be a unique .d05qa suffix"
        }
    }
require(Regex("""^\d+\.\d+\.\d+([-.].+)?$""").matches(appVersionName)) {
    "versionName 必须是 x.y.z 形式：$appVersionName"
}
val publishedVersionsFile = rootProject.file("gradle/published-versions.txt")
if (publishedVersionsFile.exists()) {
    val maxPublished = publishedVersionsFile.readLines()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .mapNotNull { it.substringBefore("=").trim().toIntOrNull() }
        .maxOrNull() ?: 0
    require(appVersionCode > maxPublished) {
        "versionCode=$appVersionCode 必须大于已发布最大值 $maxPublished；" +
            "每个发行版都必须单调增长，见 docs/RELEASE_VERSIONING.md"
    }
}

// --- Release signing: material is supplied by the user from OUTSIDE the repository --------------
fun externalValue(name: String): String? =
    (System.getenv(name) ?: providers.gradleProperty(name).orNull)?.trim()?.takeIf { it.isNotEmpty() }

val releaseStorePath = externalValue("POWERCAL_KEYSTORE")
val releaseStorePassword = externalValue("POWERCAL_KEYSTORE_PASSWORD")
val releaseKeyAlias = externalValue("POWERCAL_KEY_ALIAS")
val releaseKeyPassword = externalValue("POWERCAL_KEY_PASSWORD")
val releaseStoreFile = releaseStorePath?.let { file(it) }
val hasReleaseSigning = releaseStoreFile != null &&
    releaseStoreFile.exists() &&
    releaseStorePassword != null &&
    releaseKeyAlias != null &&
    releaseKeyPassword != null

// Recorded after the user generates the long-term certificate; release builds refuse to run while
// it is empty, so the signing identity cannot silently change between releases.
val expectedCertificateSha256 = rootProject.file("gradle/expected-signing-sha256.txt")
    .takeIf { it.exists() }
    ?.readLines()
    ?.map { it.trim() }
    ?.firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
    ?.replace(":", "")
    ?.lowercase()

android {
    namespace = "dev.powerfulcalendar"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.powerfocus${d05QaApplicationIdSuffix.orEmpty()}"
        minSdk = 26
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
        buildConfigField(
            "String",
            "EXPECTED_SIGNING_SHA256",
            "\"${expectedCertificateSha256.orEmpty()}\""
        )
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = false
        }
    }

    lint { abortOnError = true }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2025.10.00")
    implementation(bom)
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.google.mlkit:text-recognition-chinese:16.0.1")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("androidx.glance:glance-appwidget:1.1.1")
    implementation("androidx.glance:glance-material3:1.1.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation(bom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation(bom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    debugImplementation("androidx.compose.ui:ui-tooling")
}

/**
 * A stable install must never be signed with the debug key, and this repository must never carry a
 * release keystore or its passwords. Without user-supplied material a release build fails with an
 * explicit instruction instead of silently producing a debug-signed or unsigned "release".
 */
if (!hasReleaseSigning) {
    tasks.register("verifyReleaseSigning") {
        group = "verification"
        description = "Fails release builds until a user-managed release keystore is supplied."
        doLast {
            throw GradleException(
                "缺少长期 Release 签名材料。请由用户自行生成并离线保管 keystore，然后通过环境变量 " +
                    "POWERCAL_KEYSTORE / POWERCAL_KEYSTORE_PASSWORD / POWERCAL_KEY_ALIAS / " +
                    "POWERCAL_KEY_PASSWORD 提供；仓库不会生成、读取或提交密钥。" +
                    "具体步骤见 docs/RELEASE_VERSIONING.md。"
            )
        }
    }
    tasks.matching { it.name == "preReleaseBuild" }.configureEach {
        dependsOn("verifyReleaseSigning")
    }
} else {
    tasks.register("verifyReleaseCertificate") {
        group = "verification"
        description = "Compares the release keystore certificate with the recorded SHA-256."
        doLast {
            val expected = expectedCertificateSha256
            if (expected.isNullOrBlank() || !Regex("^[0-9a-f]{64}$").matches(expected)) {
                throw GradleException(
                    "首次发行前请把长期证书的 SHA-256（64 位小写十六进制）写入 " +
                        "gradle/expected-signing-sha256.txt；它用于证明后续版本仍由同一证书签名。"
                )
            }
            val storeFile = releaseStoreFile ?: throw GradleException("缺少 release keystore")
            val storePassword = releaseStorePassword ?: throw GradleException("缺少 keystore 密码")
            val alias = releaseKeyAlias ?: throw GradleException("缺少 key alias")
            val keyStore = KeyStore.getInstance(storeFile, storePassword.toCharArray())
            val certificate = keyStore.getCertificate(alias)
                ?: throw GradleException("keystore 中不存在别名 $alias")
            val actual = MessageDigest.getInstance("SHA-256")
                .digest(certificate.encoded)
                .joinToString("") { "%02x".format(it.toInt() and 0xff) }
            if (!actual.equals(expected, ignoreCase = true)) {
                throw GradleException(
                    "签名证书 SHA-256 与记录不一致：实际 $actual，记录 $expected。" +
                        "禁止在更换证书后覆盖安装；请恢复原证书。"
                )
            }
            logger.lifecycle("Release certificate verified: SHA-256 $actual")
        }
    }
    tasks.matching { it.name == "preReleaseBuild" }.configureEach {
        dependsOn("verifyReleaseCertificate")
    }
}

/**
 * Robolectric downloads its android-all runtime on first use. Some build machines only reach the
 * internet through an HTTP proxy; when one is provided via POWERCAL_TEST_PROXY (host:port) it is
 * forwarded to the test JVM. Nothing machine-specific is committed, and a proxy-free machine or CI
 * simply skips this block.
 */
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    val proxy = System.getenv("POWERCAL_TEST_PROXY")
    if (!proxy.isNullOrBlank()) {
        val parts = proxy.split(":")
        if (parts.size == 2) {
            systemProperty("http.proxyHost", parts[0])
            systemProperty("http.proxyPort", parts[1])
            systemProperty("https.proxyHost", parts[0])
            systemProperty("https.proxyPort", parts[1])
        }
    }
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}


/**
 * Compile-time boundary gate: agent-authored skins may render arbitrary Compose but must not
 * gain direct persistence, AI execution, scheduler or credential API references.
 * This is a review aid, NOT a sandbox for untrusted Kotlin code.
 */
val skinForbiddenApis = listOf(
    "PowerStore", "PowerCalStores", "DeckController", "AiSettingsStore", "AiClient",
    "ReminderScheduler", "getSharedPreferences", "ContentResolver", "SQLiteDatabase",
    "java.io.", "java.net.", "android.database.", "DexClassLoader",
    "Runtime.getRuntime(", "ProcessBuilder(", "System.load", "kotlin.reflect."
)
val verifySkinSourceBoundary = tasks.register("verifySkinSourceBoundary") {
    group = "verification"
    description = "Enforce presentation-only compiled skin source imports and calls."
    doLast {
        fileTree("src/main/java/dev/powerfulcalendar/ui/v2/skins") {
            include("**/*.kt")
        }.forEach { source ->
            val withoutComments = source.readText()
                .replace(Regex("""(?s)/\*.*?\*/"""), "")
                .replace(Regex("""(?m)//[^\n]*"""), "")
            val violation = skinForbiddenApis.firstOrNull { withoutComments.contains(it) }
            if (violation != null) {
                throw GradleException(
                    "Compiled skin " + source.name + " references forbidden service " + violation +
                        "; use only the host-provided action callbacks."
                )
            }
        }
    }
}
tasks.named("preBuild").configure { dependsOn(verifySkinSourceBoundary) }
