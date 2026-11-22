<#
.SYNOPSIS
    把已编译好的 frp 内核产物打包到 vendor/（随仓库分发，供 CI 与外部构建直接取用）。

.DESCRIPTION
    输入：frp-source/out/<版本>/arm64-v8a/*.so 与 frp-source/meta/<版本>/*（头文件、manifest.json）
    输出：vendor/<版本>/<abi>.zip  +  vendor/index.json

    这样 CI 不需要 NDK / Go / frp 源码就能打出带内核的 APK，构建结果可控可复现。
    build.ps1 每次编译完会自动调用本脚本；也可以单独执行来刷新压缩包。

.EXAMPLE
    .\package-vendor.ps1
    .\package-vendor.ps1 -FrpVersion v0.72.0
#>
[CmdletBinding()]
param(
    [string[]]$FrpVersion = @('v0.72.0', 'v0.53.2'),
    [string]$Abi = 'arm64-v8a'
)

$ErrorActionPreference = 'Stop'

$ScriptRoot    = $PSScriptRoot                          # ...\frp-source\bridge
$FrpSourceRoot = Split-Path -Parent $ScriptRoot          # ...\frp-source
$VendorRoot    = Join-Path $FrpSourceRoot 'vendor'        # ...\frp-source\vendor（随仓库分发）

function Get-KernelTag([string]$ver) {
    $m = [regex]::Match($ver, '^v?(\d+)\.(\d+)')
    if (-not $m.Success) { throw "无法从版本号推导标签: $ver" }
    $major = [int]$m.Groups[1].Value
    $minor = [int]$m.Groups[2].Value
    if ($major -eq 0) { return "v$minor" }
    return "v$major$minor"
}

New-Item -ItemType Directory -Force -Path $VendorRoot | Out-Null
$indexPath = Join-Path $VendorRoot 'index.json'
$index = $null
if (Test-Path $indexPath) {
    try { $index = Get-Content $indexPath -Raw | ConvertFrom-Json } catch { $index = $null }
}
$entries = @()
if ($null -ne $index -and $null -ne $index.artifacts) {
    $entries = @($index.artifacts | Where-Object { $_.version -and $_.abi })
}

Write-Host "==> 打包 vendor/ ..." -ForegroundColor Cyan

foreach ($ver in $FrpVersion) {
    $tag      = Get-KernelTag $ver
    $OutRoot  = Join-Path (Join-Path $FrpSourceRoot "out\$ver") $Abi
    $MetaRoot = Join-Path $FrpSourceRoot "meta\$ver"

    if (-not (Test-Path $OutRoot)) {
        throw "缺少构建产物目录: $OutRoot`n请先执行: .\build.ps1 -FrpVersion $ver"
    }
    $sos = @(Get-ChildItem $OutRoot -Filter *.so)
    if ($sos.Count -eq 0) { throw "$OutRoot 下没有 .so，请先编译" }

    $verDir = Join-Path $VendorRoot $ver
    New-Item -ItemType Directory -Force -Path $verDir | Out-Null
    $zipPath = Join-Path $verDir "$Abi.zip"
    if (Test-Path $zipPath) { Remove-Item $zipPath -Force }

    # 先汇到临时目录再压缩：保证 zip 内是扁平结构（解包后即 <ver>/<abi>/*.so）
    $stage = Join-Path $env:TEMP ("frp-vendor-" + [guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory -Force -Path $stage | Out-Null
    try {
        $sos | Copy-Item -Destination $stage
        if (Test-Path $MetaRoot) {
            Get-ChildItem $MetaRoot -File | Copy-Item -Destination $stage
        }
        Compress-Archive -Path (Join-Path $stage '*') -DestinationPath $zipPath -CompressionLevel Optimal
    } finally {
        Remove-Item -Recurse -Force $stage -ErrorAction SilentlyContinue
    }

    $sha  = (Get-FileHash $zipPath -Algorithm SHA256).Hash.ToLower()
    $size = (Get-Item $zipPath).Length
    $builtAt = (Get-Date).ToString('s')
    $manifestPath = Join-Path $MetaRoot 'manifest.json'
    if (Test-Path $manifestPath) {
        try {
            $m = Get-Content $manifestPath -Raw | ConvertFrom-Json
            if ($m.builtAt) { $builtAt = "$($m.builtAt)" }
        } catch { }
    }

    # 同版本同 ABI 只保留一条
    $entries = @($entries | Where-Object { -not ($_.version -eq $ver -and $_.abi -eq $Abi) })
    $entries += [pscustomobject][ordered]@{
        version = $ver
        tag     = $tag
        abi     = $Abi
        zip     = "$ver/$Abi.zip"
        bytes   = $size
        sha256  = $sha
        builtAt = $builtAt
        files   = @($sos | ForEach-Object { $_.Name })
    }

    Write-Host ("    {0}/{1}.zip  {2:N1} MB  sha256 {3}" -f $ver, $Abi, ($size / 1MB), $sha.Substring(0, 16)) -ForegroundColor Green
}

$out = [ordered]@{
    schema      = 1
    generatedAt = (Get-Date).ToString('s')
    artifacts   = @($entries | Sort-Object version)
}
$out | ConvertTo-Json -Depth 6 | Set-Content -Path $indexPath -Encoding utf8
Write-Host "    vendor/index.json 已更新（$($entries.Count) 条）" -ForegroundColor Green
