# Windows PowerShell 5.1+; non-destructive import of the known RideFix baseline.
[CmdletBinding()]
param(
    [Parameter(Mandatory=$true)]
    [string]$SourceAndroid
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$repo = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..')).Path
$source = (Resolve-Path -LiteralPath $SourceAndroid).Path
$androidRoot = Join-Path $repo 'Android'
$dest = Join-Path $androidRoot 'BikeDashboard'
$sourceFull = [System.IO.Path]::GetFullPath($source).TrimEnd([char[]]@('\','/'))
$repoFull = [System.IO.Path]::GetFullPath($repo).TrimEnd([char[]]@('\','/'))
if ($sourceFull.Equals($repoFull, [StringComparison]::OrdinalIgnoreCase) -or
    $sourceFull.StartsWith($repoFull + '\', [StringComparison]::OrdinalIgnoreCase) -or
    $repoFull.StartsWith($sourceFull + '\', [StringComparison]::OrdinalIgnoreCase)) {
    throw 'Use the original Android project outside the new Ride-it folder.'
}
if (Test-Path -LiteralPath $dest) {
    throw "Destination already exists: $dest. Nothing copied. Do not overwrite a working project; inspect it or use manual import."
}
$must = @('app','gradle\wrapper\gradle-wrapper.jar','gradle\wrapper\gradle-wrapper.properties','gradlew','gradlew.bat','gradle.properties','app\src\main\AndroidManifest.xml')
foreach ($rel in $must) {
    if (-not (Test-Path -LiteralPath (Join-Path $source $rel))) {
        throw "Missing required project item: $rel. Select the actual Android\BikeDashboard project directory, not a patch folder."
    }
}
foreach ($base in @('settings.gradle','build.gradle','app\build.gradle')) {
    if (-not ((Test-Path -LiteralPath (Join-Path $source $base)) -or (Test-Path -LiteralPath (Join-Path $source ($base + '.kts'))))) {
        throw "Missing build file: $base (or .kts)"
    }
}
$markerRel = 'app\src\main\java\com\herry\bikedashboard\BikeApplication.kt'
$marker = Join-Path $source $markerRel
if (-not (Test-Path -LiteralPath $marker) -or
    -not (Select-String -LiteralPath $marker -Pattern 'V31_RIDE_BOOT' -SimpleMatch -Quiet)) {
    throw 'V3.1 RideFix startup marker not found. Locate the exact Android project last used for the successful ride. Nothing copied.'
}
Write-Host "Source:      $source"
Write-Host "Destination: $dest"
Write-Host 'Original project will not be moved or modified.'
New-Item -ItemType Directory -Path $androidRoot -Force | Out-Null
$stage = Join-Path $repo ('.rideit-import-' + [Guid]::NewGuid().ToString('N'))
$dirs = @('.git','.gradle','.idea','.kotlin','build','.cxx','.externalNativeBuild','captures','.bikepatch-backups','out','offline-maps','ride-data','local-data')
$files = @('.git','.env','.env.*','*.apk','*.aab','*.log','*.jks','*.keystore','*.p12','*.pfx','*.pem','*.key','secrets.properties','keystore.properties','signing.properties','google-services.json','*.obf','*.gpx','*.class','*.iml','*.tmp','*.bak')
# Exclude archives of old patches in the original project root, without
# filtering zipped source assets from app/src.
$files += @(Get-ChildItem -LiteralPath $source -File -Force | Where-Object {$_.Extension -in @('.zip','.7z','.rar')} | ForEach-Object {$_.FullName})
# Intentionally retain local.properties locally (it is gitignored), as well
# as all Gradle source/config, .jar/.aar/.so dependencies, and assets.
$argsCopy = @($source,$stage,'/E','/XJ','/COPY:DAT','/DCOPY:DAT','/R:1','/W:1','/NFL','/NDL','/NP','/XD') + $dirs + @('/XF') + $files
& robocopy.exe @argsCopy
$robocopyCode = $LASTEXITCODE
if ($robocopyCode -ge 8) {
    throw "Copy failed (Robocopy $robocopyCode). Original untouched; inspect partial temporary folder: $stage"
}
foreach ($rel in $must + @($markerRel)) {
    if (-not (Test-Path -LiteralPath (Join-Path $stage $rel))) {
        throw "Imported folder missing $rel. Original untouched. Partial folder: $stage"
    }
}
if ((Get-FileHash -LiteralPath $marker -Algorithm SHA256).Hash -ne (Get-FileHash -LiteralPath (Join-Path $stage $markerRel) -Algorithm SHA256).Hash) {
    throw "Marker file mismatch; original untouched. Partial folder: $stage"
}
if (Test-Path -LiteralPath $dest) {
    throw "Destination appeared during import; nothing overwritten. Partial folder: $stage"
}
# Move only the NEW temporary copy, never the original source.
[System.IO.Directory]::Move($stage, $dest)
Write-Host ''
Write-Host "Import successful: $dest" -ForegroundColor Green
Write-Host 'Open this new folder in Android Studio and build before committing.'
Write-Host 'Excluded credentials must be restored privately only if your build actually needs them.'
Write-Host 'No build, install, Git commit or upload was performed.'
