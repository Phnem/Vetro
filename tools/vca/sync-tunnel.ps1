# Copies libvetro_tunnel.so from the sibling Vetro Mind checkout into app/src/tunnel (not tracked by git).
# Without it the app still builds; narration on a PC is just unavailable.
#   -Build  rebuild the library first (Vetro Mind tunnel/build-android.ps1: rustup Android targets and an NDK)
param(
    [string]$VetroMind = (Join-Path $PSScriptRoot "..\..\..\Vetro Mind"),
    [switch]$Build
)
$ErrorActionPreference = "Stop"
if ($Build) { & (Join-Path $VetroMind "tunnel\build-android.ps1") }
$source = Join-Path $VetroMind "app-kmp\composeApp\src\androidMain\jniLibs\arm64-v8a\libvetro_tunnel.so"
if (-not (Test-Path $source)) { throw "Not built: $source. Run this script with -Build." }
$target = Join-Path $PSScriptRoot "..\..\app\src\tunnel\jniLibs\arm64-v8a"
New-Item -ItemType Directory -Force $target | Out-Null
Copy-Item $source $target -Force
Write-Host "Copied $((Get-Item $source).Length) bytes to $target"
