<#
.SYNOPSIS
    Interactive offline-keystore Release builder, verifier, and official GitHub Release publisher for PowerFocus.

.DESCRIPTION
    Follows app/build.gradle.kts and docs/RELEASE_VERSIONING.md security rules:
    - Release keystore MUST live outside the git repository (default: %USERPROFILE%\.powerfocus-signing\powerfocus-release.jks).
    - Passwords are requested interactively via Read-Host -AsSecureString (never echoed, never logged, never saved to git).
    - Only the public certificate SHA-256 fingerprint (64 lowercase hex) is pinned in gradle/expected-signing-sha256.txt.
    - Runs unit tests, builds signed Release APK, verifies with apksigner + aapt2, copies APK to Desktop,
      and (with -Publish) pushes main/tag and publishes an official non-prerelease GitHub Release.

.EXAMPLE
    .\tools\release-publish.ps1
    Build, verify, and copy signed Release APK to Desktop without publishing to GitHub.

.EXAMPLE
    .\tools\release-publish.ps1 -Publish
    Build, verify, copy APK to Desktop, push pinned cert/tag, and publish official GitHub Release.

.EXAMPLE
    .\tools\release-publish.ps1 -Publish -PrepareNextDev
    Same as -Publish, then appends published versionCode to gradle/published-versions.txt and bumps gradle/version.properties for next dev cycle.
#>
[CmdletBinding()]
param(
    [string]$KeystorePath = (Join-Path $env:USERPROFILE ".powerfocus-signing\powerfocus-release.jks"),
    [string]$KeyAlias = "powerfocus",
    [string]$DName = "CN=PowerFocus, OU=Release, O=PowerFocus Open Source, L=Unknown, ST=Unknown, C=CN",
    [string]$RepoSlug = "Apel1otes/PowerFocus",
    [switch]$Publish,
    [switch]$PrepareNextDev,
    [switch]$SkipTests,
    [switch]$DryRun
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$Utf8NoBom = New-Object System.Text.UTF8Encoding($false)

function Write-Step([string]$Msg) {
    Write-Host ""
    Write-Host "=== $Msg ===" -ForegroundColor Cyan
}

function Convert-SecureStringToPlain([Security.SecureString]$Sec) {
    $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($Sec)
    try {
        return [Runtime.InteropServices.Marshal]::PtrToStringAuto($bstr)
    } finally {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr)
    }
}

function Read-VersionProperties([string]$FilePath) {
    if (-not (Test-Path $FilePath)) { throw "Missing $FilePath" }
    $props = @{}
    foreach ($raw in [System.IO.File]::ReadAllLines($FilePath, $Utf8NoBom)) {
        $line = $raw.Trim()
        if ($line.Length -eq 0 -or $line.StartsWith("#")) { continue }
        $idx = $line.IndexOf("=")
        if ($idx -gt 0) {
            $k = $line.Substring(0, $idx).Trim()
            $v = $line.Substring($idx + 1).Trim()
            $props[$k] = $v
        }
    }
    if (-not $props.ContainsKey("versionCode") -or -not $props.ContainsKey("versionName")) {
        throw "Invalid ${FilePath}: requires versionCode and versionName."
    }
    return $props
}

function Read-PinnedSha256([string]$FilePath) {
    if (-not (Test-Path $FilePath)) { return "" }
    foreach ($raw in [System.IO.File]::ReadAllLines($FilePath, $Utf8NoBom)) {
        $line = $raw.Trim()
        if ($line.Length -eq 0 -or $line.StartsWith("#")) { continue }
        $norm = $line.Replace(":", "").ToLowerInvariant()
        if ($norm -match "^[0-9a-f]{64}$") { return $norm }
    }
    return ""
}

function Find-Keytool {
    $cmd = Get-Command keytool -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    if ($env:JAVA_HOME) {
        $candidate = Join-Path $env:JAVA_HOME "bin\keytool.exe"
        if (Test-Path $candidate) { return $candidate }
    }
    throw "Cannot locate keytool. Ensure JDK 17+ is installed and on PATH or JAVA_HOME is set."
}

function Find-AndroidSdkDir([string]$Root) {
    $localProps = Join-Path $Root "local.properties"
    if (Test-Path $localProps) {
        foreach ($line in [System.IO.File]::ReadAllLines($localProps, $Utf8NoBom)) {
            if ($line -match "^sdk\.dir\s*=\s*(.+)$") {
                $p = $Matches[1].Trim().Replace("\:", ":").Replace("\\", "\")
                if (Test-Path $p) { return $p }
            }
        }
    }
    foreach ($candidate in @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, (Join-Path $env:LOCALAPPDATA "Android\Sdk"))) {
        if ($candidate -and (Test-Path $candidate)) { return $candidate }
    }
    throw "Cannot locate Android SDK directory."
}

function Find-BuildToolsDir([string]$SdkDir) {
    $btRoot = Join-Path $SdkDir "build-tools"
    if (-not (Test-Path $btRoot)) { throw "Android build-tools not found under $SdkDir" }
    $dirs = Get-ChildItem -Path $btRoot -Directory | Sort-Object Name -Descending
    foreach ($d in $dirs) {
        if ((Test-Path (Join-Path $d.FullName "apksigner.bat")) -and (Test-Path (Join-Path $d.FullName "aapt2.exe"))) {
            return $d.FullName
        }
    }
    throw "No Android build-tools version with apksigner.bat and aapt2.exe found under $btRoot"
}

function Assert-NoKeyMaterialInRepo([string]$Root) {
    $forbidden = Get-ChildItem -Path $Root -Recurse -Force -ErrorAction SilentlyContinue | Where-Object {
        -not $_.PSIsContainer -and
        $_.FullName -notlike "*\.git\*" -and
        $_.FullName -notlike "*\.gradle\*" -and
        ($_.Extension -in @(".jks", ".keystore", ".p12", ".pfx") -or $_.Name -in @("keystore.properties", "signing.properties"))
    }
    if ($forbidden) {
        $list = ($forbidden | ForEach-Object { $_.FullName }) -join ", "
        throw "SECURITY ABORT: Keystore/secret files detected inside repository: $list"
    }
}

function Assert-OutsideRepo([string]$TargetPath, [string]$Root) {
    $fullTarget = [System.IO.Path]::GetFullPath($TargetPath)
    $fullRoot = ([System.IO.Path]::GetFullPath($Root)).TrimEnd("\") + "\"
    if ($fullTarget.StartsWith($fullRoot, [System.StringComparison]::OrdinalIgnoreCase)) {
        throw "SECURITY ABORT: KeystorePath ($fullTarget) MUST be outside the git repository ($fullRoot)."
    }
    return $fullTarget
}

function Export-CertSha256([string]$KeytoolExe, [string]$StorePath, [string]$StorePass, [string]$Alias) {
    $certTemp = [System.IO.Path]::GetTempFileName()
    try {
        $oldErrPref = $ErrorActionPreference
        $ErrorActionPreference = "Continue"
        $out = & $KeytoolExe -exportcert -keystore $StorePath -storepass $StorePass -alias $Alias -file $certTemp 2>&1
        $exitCode = $LASTEXITCODE
        $ErrorActionPreference = $oldErrPref
        if ($exitCode -ne 0) {
            throw "keytool -exportcert failed (exit $exitCode). Verify keystore password and alias '$Alias'. Details: $($out -join ' ')"
        }
        $derBytes = [System.IO.File]::ReadAllBytes($certTemp)
        if ($derBytes.Length -eq 0) { throw "Exported certificate is empty." }
        $sha = [System.Security.Cryptography.SHA256]::Create()
        try {
            $hash = $sha.ComputeHash($derBytes)
        } finally {
            $sha.Dispose()
        }
        return ([System.BitConverter]::ToString($hash)).Replace("-", "").ToLowerInvariant()
    } finally {
        if (Test-Path $certTemp) { Remove-Item -Force $certTemp -ErrorAction SilentlyContinue }
    }
}

# --- Main flow -----------------------------------------------------------------------------------
Write-Step "1/6 Preflight checks"
$ResolvedKeystorePath = Assert-OutsideRepo -TargetPath $KeystorePath -Root $RepoRoot
Assert-NoKeyMaterialInRepo -Root $RepoRoot

$VersionPropsPath = Join-Path $RepoRoot "gradle\version.properties"
$PinnedShaPath = Join-Path $RepoRoot "gradle\expected-signing-sha256.txt"
$PublishedVersionsPath = Join-Path $RepoRoot "gradle\published-versions.txt"

$vProps = Read-VersionProperties -FilePath $VersionPropsPath
$VersionCode = [int]$vProps["versionCode"]
$VersionName = $vProps["versionName"]
$TagName = "v$VersionName"
$ExistingPin = Read-PinnedSha256 -FilePath $PinnedShaPath

$KeytoolExe = Find-Keytool
$SdkDir = Find-AndroidSdkDir -Root $RepoRoot
$BuildToolsDir = Find-BuildToolsDir -SdkDir $SdkDir
$ApkSignerBat = Join-Path $BuildToolsDir "apksigner.bat"
$Aapt2Exe = Join-Path $BuildToolsDir "aapt2.exe"

Write-Host "Repository   : $RepoRoot"
Write-Host "Target Tag   : $TagName (versionCode=$VersionCode, versionName=$VersionName)"
Write-Host "Keystore     : $ResolvedKeystorePath (alias=$KeyAlias)"
Write-Host "Pinned Cert  : $(if ($ExistingPin) { $ExistingPin } else { '<not pinned yet - first official release>' })"
Write-Host "Build Tools  : $BuildToolsDir"

if ($Publish) {
    $ghCmd = Get-Command gh -ErrorAction SilentlyContinue
    if (-not $ghCmd) { throw "GitHub CLI (gh) is required for -Publish." }
    & gh auth status 2>&1 | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "GitHub CLI is not authenticated. Run 'gh auth login' first." }
    $oldPref = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    & gh release view $TagName --repo $RepoSlug 2>&1 | Out-Null
    $existsExit = $LASTEXITCODE
    $ErrorActionPreference = $oldPref
    if ($existsExit -eq 0) {
        throw "GitHub Release '$TagName' already exists on $RepoSlug. Bump gradle/version.properties (and record $VersionCode=$VersionName in gradle/published-versions.txt) before publishing."
    }
}

if ($DryRun) {
    Write-Host ""
    Write-Host "DryRun preflight succeeded. Re-run without -DryRun to sign and build." -ForegroundColor Green
    exit 0
}

# --- Keystore setup / password entry (masked, never echoed or logged) ----------------------------
Write-Step "2/6 Offline Release Keystore (outside repository)"
$storePassPlain = $null
$keyPassPlain = $null

$prevStore = $env:POWERCAL_KEYSTORE
$prevStorePass = $env:POWERCAL_KEYSTORE_PASSWORD
$prevAlias = $env:POWERCAL_KEY_ALIAS
$prevKeyPass = $env:POWERCAL_KEY_PASSWORD

try {
    if (-not (Test-Path $ResolvedKeystorePath)) {
        if ($ExistingPin) {
            throw "SECURITY ABORT: gradle/expected-signing-sha256.txt already pins $ExistingPin, but keystore '$ResolvedKeystorePath' does not exist. Restore your original offline keystore instead of generating a new one!"
        }
        Write-Host "No release keystore found at $ResolvedKeystorePath." -ForegroundColor Yellow
        Write-Host "A new long-term PKCS12 RSA-4096 keystore (valid 10000 days / ~27.4 years) will be created OUTSIDE the repository."
        Write-Host "IMPORTANT: Back up this keystore file and its password offline (e.g., encrypted USB + password manager)." -ForegroundColor Yellow

        $sec1 = Read-Host -Prompt "Enter NEW release keystore password (min 8 chars, input hidden)" -AsSecureString
        $sec2 = Read-Host -Prompt "Confirm NEW release keystore password (input hidden)" -AsSecureString
        $p1 = Convert-SecureStringToPlain $sec1
        $p2 = Convert-SecureStringToPlain $sec2
        if ($p1.Length -lt 8) { throw "Password must be at least 8 characters." }
        if ($p1 -cne $p2) { throw "Passwords did not match." }
        $storePassPlain = $p1
        $keyPassPlain = $p1

        $ksDir = Split-Path -Parent $ResolvedKeystorePath
        if (-not (Test-Path $ksDir)) {
            New-Item -ItemType Directory -Force -Path $ksDir | Out-Null
            try {
                & icacls $ksDir /inheritance:r /grant:r "$($env:USERNAME):(OI)(CI)F" | Out-Null
            } catch {
                Write-Warning "Could not tighten NTFS ACL on $ksDir; please check folder permissions manually."
            }
        }

        $oldErrPref = $ErrorActionPreference
        $ErrorActionPreference = "Continue"
        $genOut = & $KeytoolExe -genkeypair `
            -keystore $ResolvedKeystorePath `
            -storetype PKCS12 `
            -keyalg RSA `
            -keysize 4096 `
            -validity 10000 `
            -alias $KeyAlias `
            -storepass $storePassPlain `
            -keypass $keyPassPlain `
            -dname $DName 2>&1
        $genExit = $LASTEXITCODE
        $ErrorActionPreference = $oldErrPref
        if ($genExit -ne 0) {
            throw "keytool -genkeypair failed (exit $genExit): $($genOut -join ' ')"
        }
        Write-Host "Generated long-term Release Keystore at: $ResolvedKeystorePath" -ForegroundColor Green
    } else {
        Write-Host "Using existing Release Keystore: $ResolvedKeystorePath" -ForegroundColor Green
        if ($env:POWERCAL_KEYSTORE_PASSWORD -and $env:POWERCAL_KEY_PASSWORD) {
            $storePassPlain = $env:POWERCAL_KEYSTORE_PASSWORD
            $keyPassPlain = $env:POWERCAL_KEY_PASSWORD
        } else {
            $sec = Read-Host -Prompt "Enter existing release keystore password (input hidden)" -AsSecureString
            $storePassPlain = Convert-SecureStringToPlain $sec
            $keyPassPlain = $storePassPlain
        }
    }

    # --- Extract & pin public certificate SHA-256 ------------------------------------------------
    Write-Step "3/6 Verify & pin public certificate SHA-256"
    $CertSha256 = Export-CertSha256 -KeytoolExe $KeytoolExe -StorePath $ResolvedKeystorePath -StorePass $storePassPlain -Alias $KeyAlias
    Write-Host "Certificate SHA-256 (public): $CertSha256"

    if (-not $ExistingPin) {
        $pinContent = @(
            "# Release certificate SHA-256 (lowercase hex, colons optional)."
            "# Pinned automatically from the long-term release keystore on $(Get-Date -Format 'yyyy-MM-dd')."
            "# Release builds refuse to run if a different certificate is supplied."
            $CertSha256
        ) -join "`r`n"
        [System.IO.File]::WriteAllText($PinnedShaPath, $pinContent + "`r`n", $Utf8NoBom)
        Write-Host "Pinned public SHA-256 into gradle/expected-signing-sha256.txt." -ForegroundColor Green
    } elseif ($ExistingPin -ne $CertSha256) {
        throw "SECURITY ABORT: Keystore SHA-256 ($CertSha256) != pinned gradle/expected-signing-sha256.txt ($ExistingPin)."
    } else {
        Write-Host "Keystore matches pinned certificate SHA-256." -ForegroundColor Green
    }

    # --- Build & test with Gradle ----------------------------------------------------------------
    Write-Step "4/6 Build official signed Release APK"
    $env:POWERCAL_KEYSTORE = $ResolvedKeystorePath
    $env:POWERCAL_KEYSTORE_PASSWORD = $storePassPlain
    $env:POWERCAL_KEY_ALIAS = $KeyAlias
    $env:POWERCAL_KEY_PASSWORD = $keyPassPlain

    Push-Location $RepoRoot
    try {
        $gradleTasks = @()
        if (-not $SkipTests) { $gradleTasks += ":app:testDebugUnitTest" }
        $gradleTasks += ":app:assembleRelease"
        $gradleArgs = $gradleTasks + @("--no-daemon", "--console=plain")
        Write-Host "Running: .\gradlew.bat $($gradleArgs -join ' ')"
        & .\gradlew.bat @gradleArgs
        if ($LASTEXITCODE -ne 0) {
            throw "Gradle release build failed (exit $LASTEXITCODE)."
        }
    } finally {
        Pop-Location
    }

    $ReleaseApk = Join-Path $RepoRoot "app\build\outputs\apk\release\app-release.apk"
    if (-not (Test-Path $ReleaseApk)) { throw "Expected Release APK not found: $ReleaseApk" }

    # --- Verify signed APK binary with apksigner & aapt2 -----------------------------------------
    Write-Step "5/6 Verify APK signature, package name, and versionCode"
    $oldErrPref = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    $signOut = & $ApkSignerBat verify --verbose --print-certs $ReleaseApk 2>&1
    $signExit = $LASTEXITCODE
    $badgingOut = & $Aapt2Exe dump badging $ReleaseApk 2>&1
    $badgingExit = $LASTEXITCODE
    $ErrorActionPreference = $oldErrPref

    if ($signExit -ne 0) { throw "apksigner verify FAILED: $($signOut -join "`n")" }
    $signText = $signOut -join "`n"
    if ($signText -notmatch $CertSha256) {
        throw "apksigner certificate digest did not match pinned SHA-256 ($CertSha256)!"
    }
    if ($badgingExit -ne 0) { throw "aapt2 dump badging FAILED." }
    $pkgLine = ($badgingOut | Where-Object { $_ -like "package:*" } | Select-Object -First 1)
    if ($pkgLine -notmatch "name='dev\.powerfocus'" -or
        $pkgLine -notmatch "versionCode='$VersionCode'" -or
        $pkgLine -notmatch "versionName='$VersionName'") {
        throw "Unexpected APK metadata: $pkgLine"
    }

    $ApkFileName = "PowerFocus-$TagName-release.apk"
    $StageDir = Join-Path $RepoRoot "build\release-staging"
    New-Item -ItemType Directory -Force -Path $StageDir | Out-Null
    $StagedApk = Join-Path $StageDir $ApkFileName
    Copy-Item -Force $ReleaseApk $StagedApk

    $DesktopDir = [Environment]::GetFolderPath("Desktop")
    $DesktopApk = Join-Path $DesktopDir $ApkFileName
    Copy-Item -Force $ReleaseApk $DesktopApk

    $ApkSha256 = (Get-FileHash -Path $StagedApk -Algorithm SHA256).Hash.ToLowerInvariant()
    $ApkSizeMB = [Math]::Round((Get-Item $StagedApk).Length / 1MB, 2)

    Write-Host "APK Verified : $pkgLine" -ForegroundColor Green
    Write-Host "APK Size     : $ApkSizeMB MB"
    Write-Host "APK SHA-256  : $ApkSha256"
    Write-Host "Signer Cert  : $CertSha256 (verified by apksigner)"
    Write-Host "Desktop Copy : $DesktopApk" -ForegroundColor Green

    # --- Optional GitHub Official Release publish ------------------------------------------------
    if (-not $Publish) {
        Write-Step "6/6 Done (local signed build only)"
        Write-Host "To publish to GitHub Official Releases, re-run with -Publish:"
        Write-Host "  .\tools\release-publish.ps1 -Publish" -ForegroundColor Yellow
        exit 0
    }

    Write-Step "6/6 Commit public fingerprint, tag, and publish official GitHub Release"
    Assert-NoKeyMaterialInRepo -Root $RepoRoot

    Push-Location $RepoRoot
    try {
        $pinDirty = & git status --porcelain -- "gradle/expected-signing-sha256.txt"
        if ($pinDirty) {
            & git add "gradle/expected-signing-sha256.txt"
            & git commit -m "chore(release): pin official release signing certificate SHA-256"
            if ($LASTEXITCODE -ne 0) { throw "git commit for expected-signing-sha256.txt failed." }
        }

        $dirty = & git status --porcelain
        if ($dirty) {
            throw "Working tree has uncommitted changes before tagging:`n$($dirty -join "`n")`nCommit or stash them first, then re-run."
        }

        & git push origin main
        if ($LASTEXITCODE -ne 0) { throw "git push origin main failed." }

        $existingTag = & git tag -l $TagName
        if (-not $existingTag) {
            & git tag -a $TagName -m "PowerFocus $TagName (versionCode $VersionCode)"
            if ($LASTEXITCODE -ne 0) { throw "git tag failed." }
        }
        & git push origin $TagName
        if ($LASTEXITCODE -ne 0) { throw "git push tag $TagName failed." }

        # Build release notes file (UTF-8 without BOM)
        $CustomNotesPath = Join-Path $RepoRoot "docs\release-notes-$TagName.md"
        $BaseNotes = if (Test-Path $CustomNotesPath) {
            [System.IO.File]::ReadAllText($CustomNotesPath, $Utf8NoBom).Trim()
        } else {
            "# PowerFocus $TagName`n`nversionCode: $VersionCode`n`nOfficial signed Android Release."
        }
        if ($BaseNotes -notmatch "(?i)versionCode\s*[:=]\s*$VersionCode") {
            $BaseNotes = "versionCode: $VersionCode`n`n$BaseNotes"
        }
        $IntegrityBlock = @(
            ""
            "---"
            "### Verification / Checksums"
            "- **Package ID**: ``dev.powerfocus``"
            "- **Version**: ``$VersionName`` (``versionCode: $VersionCode``)"
            "- **APK File**: ``$ApkFileName`` ($ApkSizeMB MB)"
            "- **APK SHA-256**: ``$ApkSha256``"
            "- **Signing Certificate SHA-256**: ``$CertSha256``"
        ) -join "`n"
        $NotesTemp = Join-Path $StageDir "release-notes-$TagName.md"
        [System.IO.File]::WriteAllText($NotesTemp, $BaseNotes + "`n" + $IntegrityBlock + "`n", $Utf8NoBom)

        Write-Host "Publishing official (non-prerelease) GitHub Release $TagName to $RepoSlug ..."
        & gh release create $TagName $StagedApk `
            --repo $RepoSlug `
            --title "PowerFocus $TagName" `
            --notes-file $NotesTemp
        if ($LASTEXITCODE -ne 0) { throw "gh release create failed (exit $LASTEXITCODE)." }

        # Verify live /releases/latest endpoint immediately via authenticated gh api
        Write-Host "Verifying live GitHub Releases /latest API ..."
        Start-Sleep -Seconds 2
        $latestJson = & gh api "repos/$RepoSlug/releases/latest"
        if ($LASTEXITCODE -ne 0) { throw "Failed to query live repos/$RepoSlug/releases/latest via gh api." }
        $latest = $latestJson | ConvertFrom-Json
        if ($latest.tag_name -ne $TagName -or $latest.prerelease -eq $true) {
            throw "Unexpected /releases/latest response: tag=$($latest.tag_name), prerelease=$($latest.prerelease)"
        }
        $assetNames = ($latest.assets | ForEach-Object { $_.name }) -join ", "
        Write-Host "LIVE /releases/latest VERIFIED!" -ForegroundColor Green
        Write-Host "  URL        : $($latest.html_url)"
        Write-Host "  Tag        : $($latest.tag_name) (official, prerelease=false)"
        Write-Host "  Assets     : $assetNames"

        if ($PrepareNextDev) {
            $nextCode = $VersionCode + 1
            if ($VersionName -match "^(\d+)\.(\d+)\.(\d+)$") {
                $nextName = "$($Matches[1]).$($Matches[2]).$([int]$Matches[3] + 1)"
            } else {
                $nextName = "$VersionName-next"
            }
            $pubLines = [System.IO.File]::ReadAllText($PublishedVersionsPath, $Utf8NoBom).TrimEnd()
            [System.IO.File]::WriteAllText($PublishedVersionsPath, "$pubLines`r`n$VersionCode=$VersionName`r`n", $Utf8NoBom)
            $nextProps = "# PowerFocus Android package version - single source of truth.`r`nversionCode=$nextCode`r`nversionName=$nextName`r`n"
            [System.IO.File]::WriteAllText($VersionPropsPath, $nextProps, $Utf8NoBom)
            & git add "gradle/published-versions.txt" "gradle/version.properties"
            & git commit -m "chore(release): record $VersionCode=$VersionName and bump next dev to $nextName ($nextCode)"
            & git push origin main
            Write-Host "Recorded $VersionCode=$VersionName in published-versions.txt and bumped next dev version to $nextName ($nextCode)." -ForegroundColor Green
        } else {
            Write-Host ""
            Write-Host "Reminder: Before developing the next version, append '$VersionCode=$VersionName' to gradle/published-versions.txt and bump gradle/version.properties." -ForegroundColor Yellow
        }

        Write-Host ""
        Write-Host "CRITICAL REMINDER: Back up '$ResolvedKeystorePath' and its password to offline storage NOW!" -ForegroundColor Yellow
    } finally {
        Pop-Location
    }
} finally {
    # Always wipe sensitive env vars from the shell process on exit
    $env:POWERCAL_KEYSTORE = $prevStore
    $env:POWERCAL_KEYSTORE_PASSWORD = $prevStorePass
    $env:POWERCAL_KEY_ALIAS = $prevAlias
    $env:POWERCAL_KEY_PASSWORD = $prevKeyPass
    $storePassPlain = $null
    $keyPassPlain = $null
}
