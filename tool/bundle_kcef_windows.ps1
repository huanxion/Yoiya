param(
    [Parameter(Mandatory = $false)]
    [string]$TargetDir = "",

    [Parameter(Mandatory = $false)]
    [string]$CacheDir = "",

    [Parameter(Mandatory = $false)]
    [string]$JbrReleaseTag = "",

    [switch]$PrintTagOnly
)

$ErrorActionPreference = "Stop"

$FallbackTag = "jbr-release-21.0.13.1b1163.136"
$FallbackUrl = "https://cache-redirector.jetbrains.com/intellij-jbr/jbr_jcef-21.0.13.1-windows-x64-b1163.136.tar.gz"

function Resolve-JbrRelease {
    param([string]$RequestedTag)

    $headers = @{
        "User-Agent" = "Yoiya-Release-Builder"
        "Accept"     = "application/vnd.github+json"
    }
    if (-not [string]::IsNullOrWhiteSpace($env:GITHUB_TOKEN)) {
        $headers["Authorization"] = "Bearer $($env:GITHUB_TOKEN)"
    }

    $apiUrl = if (-not [string]::IsNullOrWhiteSpace($RequestedTag)) {
        "https://api.github.com/repos/JetBrains/JetBrainsRuntime/releases/tags/$RequestedTag"
    } else {
        "https://api.github.com/repos/JetBrains/JetBrainsRuntime/releases/latest"
    }

    try {
        $rel = Invoke-RestMethod -Uri $apiUrl -Headers $headers -TimeoutSec 30
        $tag = [string]$rel.tag_name
        $matches = [regex]::Matches(
            [string]$rel.body,
            'https://[^\s\)\"<>]+jbr_jcef-[^\s\)\"<>]*windows-x64[^\s\)\"<>]*\.tar\.gz(?![\.\w])'
        )
        $url = $matches |
            ForEach-Object { $_.Value } |
            Where-Object { $_ -notmatch 'fastdebug' -and $_ -notmatch '\.checksum$' } |
            Select-Object -First 1

        if (-not [string]::IsNullOrWhiteSpace($tag) -and -not [string]::IsNullOrWhiteSpace($url)) {
            return [PSCustomObject]@{ Tag = $tag; Url = $url }
        }
        Write-Warning "Could not locate standard jbr_jcef windows-x64 tar.gz URL in release '$tag'; using pinned fallback."
    } catch {
        Write-Warning "Failed to query JetBrainsRuntime GitHub API ($($_.Exception.Message)); using pinned fallback."
    }

    return [PSCustomObject]@{ Tag = $FallbackTag; Url = $FallbackUrl }
}

$resolved = Resolve-JbrRelease -RequestedTag $JbrReleaseTag
if ($PrintTagOnly) {
    Write-Output $resolved.Tag
    exit 0
}

if ([string]::IsNullOrWhiteSpace($TargetDir)) {
    throw "-TargetDir is required unless -PrintTagOnly is specified."
}

$archiveName = [System.IO.Path]::GetFileName(([System.Uri]$resolved.Url).AbsolutePath)
if ([string]::IsNullOrWhiteSpace($CacheDir)) {
    $CacheDir = Join-Path ([System.IO.Path]::GetTempPath()) "yoiya-kcef-cache"
}
New-Item -ItemType Directory -Force -Path $CacheDir | Out-Null
$archivePath = Join-Path $CacheDir $archiveName

$needDownload = $true
if (Test-Path -LiteralPath $archivePath -PathType Leaf) {
    $existingSize = (Get-Item -LiteralPath $archivePath).Length
    if ($existingSize -gt 100MB) {
        Write-Host "[KCEF] Using cached archive: $archivePath ($([math]::Round($existingSize / 1MB, 1)) MB)"
        $needDownload = $false
    } else {
        Write-Warning "[KCEF] Cached archive looks truncated ($existingSize bytes); re-downloading."
        Remove-Item -LiteralPath $archivePath -Force
    }
}

if ($needDownload) {
    Write-Host "[KCEF] Downloading $($resolved.Tag): $($resolved.Url)"
    $partPath = "$archivePath.part"
    if (Test-Path -LiteralPath $partPath) { Remove-Item -LiteralPath $partPath -Force }
    $ProgressPreference = "SilentlyContinue"
    Invoke-WebRequest -Uri $resolved.Url -OutFile $partPath -UseBasicParsing
    $downloadedSize = (Get-Item -LiteralPath $partPath).Length
    if ($downloadedSize -le 100MB) {
        Remove-Item -LiteralPath $partPath -Force -ErrorAction SilentlyContinue
        throw "[KCEF] Downloaded archive is unexpectedly small ($downloadedSize bytes)."
    }
    Move-Item -LiteralPath $partPath -Destination $archivePath -Force
    Write-Host "[KCEF] Downloaded: $([math]::Round($downloadedSize / 1MB, 1)) MB"
}

$stagingRoot = Join-Path ([System.IO.Path]::GetTempPath()) ("yoiya-kcef-extract-" + [Guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Force -Path $stagingRoot | Out-Null
try {
    Write-Host "[KCEF] Extracting $archivePath..."
    & tar -xzf $archivePath -C $stagingRoot
    if ($LASTEXITCODE -ne 0) {
        throw "[KCEF] tar extraction failed with exit code $LASTEXITCODE"
    }

    # Locate extracted JBR root containing bin/ and lib/
    $jbrRoot = if ((Test-Path (Join-Path $stagingRoot "bin")) -and (Test-Path (Join-Path $stagingRoot "lib"))) {
        $stagingRoot
    } else {
        Get-ChildItem -LiteralPath $stagingRoot -Directory |
            Where-Object { (Test-Path (Join-Path $_.FullName "bin")) -and (Test-Path (Join-Path $_.FullName "lib")) } |
            Select-Object -ExpandProperty FullName -First 1
    }

    if ([string]::IsNullOrWhiteSpace($jbrRoot)) {
        throw "[KCEF] Could not find extracted JBR root (expected bin/ and lib/) under $stagingRoot"
    }

    if (Test-Path -LiteralPath $TargetDir) {
        Remove-Item -LiteralPath $TargetDir -Recurse -Force
    }
    New-Item -ItemType Directory -Force -Path $TargetDir | Out-Null

    Write-Host "[KCEF] Flattening bin/ and lib/ into $TargetDir..."
    Copy-Item -Path (Join-Path $jbrRoot "bin\*") -Destination $TargetDir -Recurse -Force
    Copy-Item -Path (Join-Path $jbrRoot "lib\*") -Destination $TargetDir -Recurse -Force

    # Conservative blacklist: drop JDK VM/compiler/IDE-font/extra-locale payload that JCEF does not need.
    Write-Host "[KCEF] Pruning unused JBR payload..."
    $pruneDirs = @("server", "fonts", "jfr", "security")
    $pruneFiles = @(
        "modules", "ct.sym", "jvm.lib", "jawt.lib", "jrt-fs.jar", "classlist", "tzdb.dat", "tzmappings", "jvm.cfg",
        "javac.exe", "javadoc.exe", "jcmd.exe", "jdb.exe", "jfr.exe", "jhsdb.exe", "jinfo.exe", "jmap.exe", "jps.exe",
        "jrunscript.exe", "jstack.exe", "jstat.exe", "jwebserver.exe", "keytool.exe", "kinit.exe", "klist.exe",
        "ktab.exe", "rmiregistry.exe", "serialver.exe", "jabswitch.exe", "jaccessinspector.exe", "jaccesswalker.exe"
    )
    foreach ($d in $pruneDirs) {
        $p = Join-Path $TargetDir $d
        if (Test-Path -LiteralPath $p -PathType Container) { Remove-Item -LiteralPath $p -Recurse -Force }
    }
    foreach ($f in $pruneFiles) {
        $p = Join-Path $TargetDir $f
        if (Test-Path -LiteralPath $p -PathType Leaf) { Remove-Item -LiteralPath $p -Force }
    }
    $keepLocales = @("en-US.pak", "zh-CN.pak", "zh-TW.pak", "ja.pak")
    $localesDir = Join-Path $TargetDir "locales"
    if (Test-Path -LiteralPath $localesDir -PathType Container) {
        Get-ChildItem -LiteralPath $localesDir -Filter "*.pak" -File |
            Where-Object { $keepLocales -notcontains $_.Name } |
            Remove-Item -Force
    }

    # Create install.lock so DesktopKcefManager treats this bundle as pre-installed
    New-Item -ItemType File -Force -Path (Join-Path $TargetDir "install.lock") | Out-Null

    $required = @(
        "libcef.dll",
        "icudtl.dat",
        "chrome_elf.dll",
        "locales\zh-CN.pak",
        "locales\en-US.pak",
        "jcef.dll",
        "jcef_helper.exe",
        "install.lock"
    )
    $missing = @()
    foreach ($rel in $required) {
        $p = Join-Path $TargetDir $rel
        if (-not (Test-Path -LiteralPath $p -PathType Leaf)) {
            $missing += $rel
        }
    }
    if ($missing.Count -gt 0) {
        throw "[KCEF] Bundled KCEF directory is missing required file(s): $($missing -join ', ')"
    }

    $totalBytes = (Get-ChildItem -LiteralPath $TargetDir -Recurse -File | Measure-Object -Property Length -Sum).Sum
    Write-Host "[KCEF] Bundle ready at $TargetDir ($([math]::Round($totalBytes / 1MB, 1)) MB, tag=$($resolved.Tag))"
} finally {
    if (Test-Path -LiteralPath $stagingRoot) {
        Remove-Item -LiteralPath $stagingRoot -Recurse -Force -ErrorAction SilentlyContinue
    }
}
