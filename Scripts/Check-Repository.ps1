# Read-only preflight. A clean output is not a comprehensive secrets audit.
Set-StrictMode -Version Latest
$ErrorActionPreference='Stop'
$root=(Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..')).Path
$app=Join-Path $root 'Android\BikeDashboard'
$marker=Join-Path $app 'app\src\main\java\com\herry\bikedashboard\BikeApplication.kt'
$firm=Join-Path $root 'Firmware\OLED\BikeDashboard_V3_1_RideFix'
$required=@('gradlew.bat','gradle\wrapper\gradle-wrapper.jar','app\src\main\AndroidManifest.xml')
foreach($f in $required){if(-not(Test-Path -LiteralPath (Join-Path $app $f))){throw "Missing Android file: $f"}}
if(-not(Test-Path -LiteralPath $marker) -or -not(Select-String -LiteralPath $marker -SimpleMatch 'V31_RIDE_BOOT' -Quiet)){throw 'Android RideFix marker missing'}
foreach($f in @('BikeDashboard_V3_1_RideFix.ino','V3Receiver.h','LocalMapReceiver.h')){if(-not(Test-Path -LiteralPath (Join-Path $firm $f))){throw "Missing OLED file: $f"}}
Write-Host 'Android RideFix marker and OLED files present.' -ForegroundColor Green
Write-Host 'Files over 90 MiB (review: large build outputs should be ignored):'
Get-ChildItem -LiteralPath $root -Recurse -Force -File | Where-Object {$_.Length -gt 90MB -and $_.FullName -notmatch '[\\/]\.git[\\/]'} | Select-Object FullName,@{Name='MiB';Expression={[Math]::Round($_.Length/1MB,1)}} | Format-Table -AutoSize
Write-Host 'Review local/staged credentials, actual licenses and dependency locations manually before Git push.'
Write-Host 'This script does not modify or upload anything.'
