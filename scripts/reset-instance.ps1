<#
.SYNOPSIS
    Wipes RomMCart's local state so the next launch behaves like a fresh install.

.DESCRIPTION
    Deletes the app data directory (SQLite database, settings.json, logs) and the
    image cache. With -IncludeLibrary it also deletes the downloaded ROMs and BIOS
    folders. Paths mirror core/src/main/kotlin/dev/rommcart/core/util/AppPaths.kt.

    Close RomMCart first: the script refuses to delete while it detects the app
    running (single-instance guard on port 47599).

.PARAMETER IncludeLibrary
    Also delete the downloaded ROMs and BIOS directories. Off by default because
    those can be large; without it your downloads survive the reset.

.PARAMETER Force
    Skip the confirmation prompt.

.EXAMPLE
    .\scripts\reset-instance.ps1
    Resets app state (DB, settings, cache); keeps downloaded ROMs/BIOS.

.EXAMPLE
    .\scripts\reset-instance.ps1 -IncludeLibrary -Force
    Full wipe including downloads, no prompt.

.EXAMPLE
    .\scripts\reset-instance.ps1 -WhatIf
    Preview what would be deleted without touching anything.
#>
[CmdletBinding(SupportsShouldProcess = $true)]
param(
    [switch]$IncludeLibrary,
    [switch]$Force
)

$ErrorActionPreference = 'Stop'

if (-not $env:APPDATA) {
    Write-Error "This script targets Windows (couldn't find %APPDATA%)."
    return
}

# --- Resolve paths (mirrors AppPaths.kt) ---
$appData  = $env:APPDATA
$localApp = if ($env:LOCALAPPDATA) { $env:LOCALAPPDATA } else { $appData }
$dataDir  = Join-Path $appData 'RomMCart'
$cacheDir = Join-Path $localApp 'RomMCart\cache'
$settings = Join-Path $dataDir 'settings.json'

# Library dirs: defaults, overridden by any custom paths saved in settings.json.
$romsDir  = Join-Path $HOME 'RomMCart\roms'
$biosDir  = Join-Path $HOME 'RomMCart\bios'
$imageDir = Join-Path $cacheDir 'images'
if (Test-Path -LiteralPath $settings) {
    try {
        $cfg = Get-Content -LiteralPath $settings -Raw | ConvertFrom-Json
        if ($cfg.romsDir)       { $romsDir  = $cfg.romsDir }
        if ($cfg.biosDir)       { $biosDir  = $cfg.biosDir }
        if ($cfg.imageCacheDir) { $imageDir = $cfg.imageCacheDir }
    } catch {
        Write-Warning "Couldn't parse settings.json ($($_.Exception.Message)); using default library paths."
    }
}

# --- Refuse to delete while the app is running (single-instance guard = TCP 47599) ---
$running = $false
try {
    if (Get-NetTCPConnection -LocalPort 47599 -State Listen -ErrorAction SilentlyContinue) { $running = $true }
} catch { }
if ($running) {
    if ($WhatIfPreference) {
        Write-Warning "RomMCart appears to be running; a real reset would fail. (Preview only.)"
    } else {
        Write-Error "RomMCart appears to be running (port 47599 in use). Quit it (tray > Quit) and retry."
        return
    }
}

# --- Build the target list ---
$targets = New-Object System.Collections.Generic.List[string]
$targets.Add($dataDir)   # rommcart.db (+wal/shm), settings.json, rommcart.log
$targets.Add($cacheDir)  # cached images
# The image cache normally lives under cacheDir; add it separately only if relocated.
$imgFull   = [System.IO.Path]::GetFullPath($imageDir)
$cacheFull = [System.IO.Path]::GetFullPath($cacheDir)
if (-not $imgFull.StartsWith($cacheFull, [System.StringComparison]::OrdinalIgnoreCase)) {
    $targets.Add($imageDir)
}
if ($IncludeLibrary) {
    $targets.Add($romsDir)
    $targets.Add($biosDir)
}

$existing = @($targets | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -Unique)

Write-Host ""
Write-Host "RomMCart reset - the following will be permanently deleted:" -ForegroundColor Yellow
if ($existing.Count -eq 0) {
    Write-Host "  (nothing found - already clean)"
    return
}
foreach ($p in $existing) { Write-Host "  $p" }
if (-not $IncludeLibrary) {
    Write-Host ""
    Write-Host "Downloaded ROMs/BIOS are kept. Add -IncludeLibrary to remove them too." -ForegroundColor DarkGray
}
Write-Host ""

if (-not $Force -and -not $WhatIfPreference) {
    $answer = Read-Host "Type 'yes' to proceed"
    if ($answer -ne 'yes') {
        Write-Host "Aborted."
        return
    }
}

foreach ($p in $existing) {
    if ($PSCmdlet.ShouldProcess($p, "Delete")) {
        Remove-Item -LiteralPath $p -Recurse -Force
        Write-Host "Deleted $p" -ForegroundColor Green
    }
}

Write-Host ""
Write-Host "Done. The next launch starts from the First-Run wizard." -ForegroundColor Green
