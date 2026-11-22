<#
.SYNOPSIS
    交叉编译 frp 为 Android arm64-v8a 的 .so（c-shared + JNI 桥），支持多内核并存。

.DESCRIPTION
    1. 按目标版本自动选择 Go 桥：有 pkg/config/source 用 frpc_mobile.go（新版），
       否则用 frpc_mobile_legacy.go（旧版，如 v0.53.2），暂存为 <版本>/cmd/frpc-mobile/main.go
    2. go build -buildmode=c-shared -tags noweb 产出 libfrpc_core_<tag>.so + .h
    3. 生成 frpc_abi.h / frpc_jni_cfg.h，编译 jni_bridge.c 产出 libfrp_jni_<tag>.so
    产物：frp-source/out/<版本>/arm64-v8a/{libfrpc_core_<tag>.so,libfrpc_core_<tag>.h,libfrp_jni_<tag>.so}
    <tag> 由版本号推导：v0.72.0 -> v72，v0.53.2 -> v53（同一 APK 内可共存）

.EXAMPLE
    .\build.ps1
    .\build.ps1 -FrpVersion v0.53.2 -Clean
    .\build.ps1 -FrpVersion v0.72.0,-v0.53.2
#>
[CmdletBinding()]
param(
    [string[]]$FrpVersion = @('v0.72.0', 'v0.53.2'),
    [string]$AndroidAPI = '26',
    # 可选：显式指定 NDK 根目录；留空则依次读取环境变量 ANDROID_NDK_HOME、
    # ANDROID_NDK_ROOT、ANDROID_SDK_ROOT\ndk\android-ndk-* 、ANDROID_HOME\ndk\android-ndk-*
    [string]$NdkRoot = '',
    # 若本机 GOROOT 的 std 库不干净（覆盖式升级导致混版本），可锁定 go 自动下载的干净工具链；
    # 本机 GOROOT 正常时传 -GoToolchain local 使用本地工具链
    [string]$GoToolchain = 'go1.26.0',
    # frp 源码根目录（默认为本脚本所在 frp-source）；可从别处的源码树构建，仓库本身只保留 vendor 产物
    [string]$SourceRoot = '',
    # 产物根目录（默认为 <SourceRoot>\out）；一般无需指定
    [string]$OutRoot = '',
    [switch]$Clean
)

$ErrorActionPreference = 'Stop'

# ---------- 路径 ----------
$ScriptRoot    = $PSScriptRoot                          # ...\frp-source\bridge
$FrpSourceRoot = if ($SourceRoot) { (Resolve-Path $SourceRoot).Path } else { Split-Path -Parent $ScriptRoot }

# 产物根目录可覆盖（默认与本脚本同级 frp-source\out）
$outBase = if ($OutRoot) { $OutRoot } else { $FrpSourceRoot }

if (-not $NdkRoot) {
    $candidates = @(
        $env:ANDROID_NDK_HOME,
        $env:ANDROID_NDK_ROOT,
        ($(if ($env:ANDROID_SDK_ROOT) { Join-Path $env:ANDROID_SDK_ROOT 'ndk' } else { $null })),
        ($(if ($env:ANDROID_HOME)     { Join-Path $env:ANDROID_HOME     'ndk' } else { $null }))
    ) | Where-Object { $_ -and (Test-Path $_) }
    foreach ($c in $candidates) {
        if (Test-Path (Join-Path $c 'toolchains\llvm')) { $NdkRoot = $c; break }
        # 指向 ndk 父目录时，取其中最新的 android-ndk-* 子目录
        $sub = Get-ChildItem -Path $c -Directory -Filter 'android-ndk-*' -ErrorAction SilentlyContinue |
               Sort-Object Name -Descending | Select-Object -First 1
        if ($sub) { $NdkRoot = $sub.FullName; break }
    }
}
if (-not $NdkRoot) {
    throw "未找到 Android NDK：请设置环境变量 ANDROID_NDK_HOME（指向 NDK 根目录），或用 -NdkRoot 指定。"
}
$ClangDir = Join-Path $NdkRoot 'toolchains\llvm\prebuilt\windows-x86_64\bin'
$Clang    = Join-Path $ClangDir "aarch64-linux-android$AndroidAPI-clang.cmd"
$Sysroot  = Join-Path $NdkRoot 'toolchains\llvm\prebuilt\windows-x86_64\sysroot'
$Strip    = Join-Path $ClangDir 'llvm-strip.exe'

if (-not (Test-Path $Clang)) { throw "未找到 NDK clang: $Clang" }

# 版本号 -> 短标签：v0.72.0 => v72；v0.53.2 => v53
function Get-KernelTag([string]$ver) {
    $m = [regex]::Match($ver, '^v?(\d+)\.(\d+)')
    if (-not $m.Success) { throw "无法从版本号推导标签: $ver" }
    $major = [int]$m.Groups[1].Value
    $minor = [int]$m.Groups[2].Value
    # 0.72 -> v72，0.53 -> v53（去掉前导 0，便于做类名 FrpcNativeV72）
    if ($major -eq 0) { return "v$minor" }
    return "v$major$minor"
}

$built = @()

foreach ($ver in $FrpVersion) {
    $tag = Get-KernelTag $ver
    $SrcRoot = Join-Path $FrpSourceRoot $ver
    $MetaRoot = Join-Path $outBase "meta\$ver"         # 头文件/清单（在 out/ 之外，避免被当资源打进 APK）
    $OutRoot  = Join-Path (Join-Path $outBase "out\$ver") 'arm64-v8a'   # 只有 .so（jniLibs 源）
    $CoreBase = "frpc_core_$tag"
    $JniName = "libfrp_jni_$tag"

    Write-Host ""
    Write-Host "==================== $ver ($tag) ====================" -ForegroundColor Cyan
    Write-Host "==> 源码目录: $SrcRoot"
    if (-not (Test-Path (Join-Path $SrcRoot 'go.mod'))) { throw "未找到 $SrcRoot\go.mod，请确认版本目录名（如 $ver）" }

    if ($Clean -and (Test-Path $MetaRoot)) {
        Remove-Item -Recurse -Force $MetaRoot
        Write-Host "    已清理旧产物" -ForegroundColor DarkGray
    }
    New-Item -ItemType Directory -Force -Path $OutRoot | Out-Null
    New-Item -ItemType Directory -Force -Path $MetaRoot | Out-Null

    # ---------- 1. 选择并暂存 Go 桥 ----------
    $modern = Test-Path (Join-Path $SrcRoot 'pkg\config\source')
    $bridgeFile = if ($modern) { 'frpc_mobile.go' } else { 'frpc_mobile_legacy.go' }
    Write-Host "==> Go 桥: $bridgeFile ($(if ($modern) {'新版 API'} else {'旧版 API'}))" -ForegroundColor Cyan
    $StageDir = Join-Path $SrcRoot 'cmd\frpc-mobile'
    New-Item -ItemType Directory -Force -Path $StageDir | Out-Null
    Copy-Item (Join-Path $ScriptRoot $bridgeFile) (Join-Path $StageDir 'main.go') -Force

    # ---------- 2. 编译 Go 库 ----------
    $env:CGO_ENABLED = '1'
    $env:GOOS        = 'android'
    $env:GOARCH      = 'arm64'
    $env:CC          = $Clang
    $env:CXX         = ($Clang -replace '\.cmd$', '++.cmd')
    $env:GOFLAGS     = '-mod=mod'
    $env:GOTOOLCHAIN = $GoToolchain

    Push-Location $StageDir
    try {
        Write-Host "==> go build (-buildmode=c-shared, -tags noweb) ..." -ForegroundColor Cyan
        & go build -buildmode=c-shared -trimpath -tags noweb `
            -ldflags "-s -w -buildid=" `
            -o (Join-Path $OutRoot "lib$CoreBase.so") .
        if ($LASTEXITCODE -ne 0) { throw "go build 失败 (exit $LASTEXITCODE)" }
    } finally {
        Pop-Location
    }
    # Go 生成的 C 头文件放到 MetaRoot（不属于 jniLibs，避免被打进 APK）
    $genHeader = Join-Path $OutRoot "lib$CoreBase.h"
    if (Test-Path $genHeader) { Move-Item $genHeader $MetaRoot -Force }
    Write-Host "    产物: $OutRoot\lib$CoreBase.so" -ForegroundColor Green

    # ---------- 2.5 二次裁剪符号 ----------
    if (Test-Path $Strip) {
        $soPath = Join-Path $OutRoot "lib$CoreBase.so"
        $before = (Get-Item $soPath).Length
        & $Strip --strip-all $soPath
        if ($LASTEXITCODE -eq 0) {
            $after = (Get-Item $soPath).Length
            Write-Host ("    llvm-strip: {0:N0} B -> {1:N0} B (省 {2:N0} B)" -f $before, $after, ($before - $after)) -ForegroundColor DarkGray
        } else {
            Write-Host "    llvm-strip 失败，保留未 strip 产物" -ForegroundColor Yellow
        }
    }

    # ---------- 2.6 生成 JNI 桥的配置头 ----------
    # 类名规则与 Kotlin 保持一致：v72 -> FrpcNativeV72，v53 -> FrpcNativeV53
    $jniClass  = "FrpcNative" + $tag.ToUpper()
    $jniPrefix = "com_w2018_frpmate_core_$jniClass"
    $abiHeader = "#pragma once" + [Environment]::NewLine + "#include ""lib$CoreBase.h"""
    $cfgHeader = "#pragma once" + [Environment]::NewLine + "#define JNI_PREFIX $jniPrefix"
    Set-Content -Path (Join-Path $MetaRoot 'frpc_abi.h') -Value $abiHeader -Encoding ascii
    Set-Content -Path (Join-Path $MetaRoot 'frpc_jni_cfg.h') -Value $cfgHeader -Encoding ascii

    # ---------- 3. 编译 JNI 桥 ----------
    Write-Host "==> 编译 JNI 桥 ($jniClass) ..." -ForegroundColor Cyan
    $JniInclude = Join-Path $Sysroot 'usr\include'
    & $Clang -shared -fPIC -O2 -Wall -Wno-unused-parameter `
        -I $JniInclude `
        -I $MetaRoot `
        -o (Join-Path $OutRoot "$JniName.so") `
        (Join-Path $ScriptRoot 'jni_bridge.c') `
        -L $OutRoot -l"$CoreBase"
    if ($LASTEXITCODE -ne 0) { throw "JNI 桥编译失败 (exit $LASTEXITCODE)" }

    # ---------- 4. 清单 ----------
    $GoVersion = & go version
    $Manifest = [ordered]@{
        frpVersion = $ver
        tag        = $tag
        jniClass   = $jniClass
        jniPrefix  = $jniPrefix
        abi        = 'arm64-v8a'
        androidAPI = $AndroidAPI
        bridge     = $bridgeFile
        goVersion  = "$GoVersion"
        builtAt    = (Get-Date).ToString('s')
        files      = @("lib$CoreBase.so", "$JniName.so", "lib$CoreBase.h")
    }
    $Manifest | ConvertTo-Json -Depth 4 | Set-Content -Path (Join-Path $MetaRoot 'manifest.json') -Encoding utf8

    Write-Host "==> 完成: $OutRoot" -ForegroundColor Green
    Get-ChildItem $OutRoot -Filter *.so | Select-Object Name, Length | Format-Table -AutoSize
    $built += $OutRoot
}

# 恢复构建环境
$env:CGO_ENABLED = '1'; $env:GOOS = $null; $env:GOARCH = $null; $env:CC = $null; $env:CXX = $null

# ---------- 5. 打包到 vendor/ ----------
# 目的：CI 与外部构建不依赖本机 NDK/Go，也不需要自己编译 frp；
# 仓库里直接带「按版本 + 按架构」的压缩包，Gradle 解包后作为 jniLibs 源。
# 布局：vendor/<版本>/<abi>.zip  +  vendor/index.json（版本、ABI、大小、sha256、文件清单）
Write-Host ""
& (Join-Path $ScriptRoot 'package-vendor.ps1') -FrpVersion $FrpVersion

Write-Host ""
Write-Host "==> 全部完成：" -ForegroundColor Green
$built | ForEach-Object { Write-Host "    $_" }