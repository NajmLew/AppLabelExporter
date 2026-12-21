[CmdletBinding()]
param(
    [string]$Adb = "adb",
    [string]$OutputDirectory = (Join-Path $PSScriptRoot "output"),
    [string]$ApkPath = (Join-Path $PSScriptRoot "app-debug.apk"),
    [string]$PackageName = "com.najmlew.applabelexporter",
    [int]$TimeoutSeconds = 90
)

$ErrorActionPreference = "Stop"

function Invoke-Adb {
    param([string[]]$Arguments)
    & $script:AdbPath @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "ADB 命令失败（退出码 $LASTEXITCODE）：adb $($Arguments -join ' ')"
    }
}

# Resolve adb: accept an explicit path, or find adb.exe on PATH.
$resolved = Get-Command $Adb -ErrorAction SilentlyContinue
if ($resolved) {
    $script:AdbPath = $resolved.Source
} elseif (Test-Path -LiteralPath $Adb) {
    $script:AdbPath = (Resolve-Path -LiteralPath $Adb).Path
} else {
    throw "找不到 ADB：$Adb。请安装/解压适用于本机 Windows 版本的 platform-tools，并通过 -Adb 指定 adb.exe。"
}

if (-not (Test-Path -LiteralPath $ApkPath)) {
    throw "找不到 APK：$ApkPath。请从 GitHub Actions 下载 app-debug.apk，并放到 windows 目录，或使用 -ApkPath 指安项当位置。"
}

New-Item -ItemType Directory -Force -Path $OutputDirectory | Out-Null

Write-Host "检查 ADB 设备…" -ForegroundColor Cyan
Invoke-Adb @("start-server")
$devices = & $script:AdbPath devices
if ($LASTEXITCODE -ne 0) { throw "无法读取 ADB 设备列表。" }
$deviceLines = @($devices | Select-Object -Skip 1 | Where-Object { $_ -match "\tdevice$" })
if ($deviceLines.Count -eq 0) {
    throw "没有检测到已授权的手机。请开启开发者选项和 USB 调试，连接 USB 后在手机上允许此电脑调试。"
}
if ($deviceLines.Count -gt 1) {
    throw "检测到多台 ADB 设备。请只连接一台手机，或自行指安单设备环境。"
}

Write-Host "安装 APK…" -ForegroundColor Cyan
Invoke-Adb @("install", "-r", $ApkPath)

Write-Host "启动应用并等待 CSV 生成…" -ForegroundColor Cyan
Invoke-Adb @("shell", "am", "force-stop", $PackageName)
Invoke-Adb @("shell", "monkey", "-p", $PackageName, "-c", "android.intent.category.LAUNCHER", "1")

$remoteFile = "/sdcard/Download/AppList.csv"
$deadline = (Get-Date).AddSeconds($TimeoutSeconds)
$found = $false
while ((Get-Date) -lt $deadline) {
    & $script:AdbPath shell test -f $remoteFile 2>$null
    if ($LASTEXITCODE -eq 0) { $found = $true; break }
    Start-Sleep -Seconds 2
}
if (-not $found) {
    throw "等待超时：未找到 $remoteFile。请查看手机应用界面中的错误提示。"
}

$destination = Join-Path $OutputDirectory "AppList.csv"
Write-Host "导出到电脑：$destination" -ForegroundColor Cyan
Invoke-Adb @("pull", $remoteFile, $destination)

if (-not (Test-Path -LiteralPath $destination) -or (Get-Item -LiteralPath $destination).Length -lt 10) {
    throw "CSV 文件不存在或内容异常。"
}

Write-Host "完成：$destination" -ForegroundColor Green
Write-Host "请使用 Excel 打开 CSV；文件采用 UTF-8 BOM 编码。"
