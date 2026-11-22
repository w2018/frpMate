# FrpMate

Android 端的 frp 客户端（frpc），把开源 [frp](https://github.com/fatedier/frp) 交叉编译成 `.so`，通过 JNI 在应用内运行，无需 root、无需 Termux。

- 每个 APK 只包含 **arm64-v8a** 内核，`minSdk 26`（Android 8.0+）
- 内置 **双 frp 内核**：`v0.72.0`（新版，TOML/JSON/YAML）与 `v0.53.2`（旧版兼容，支持 `.ini` 老配置），可同时运行、也可单独关闭
- 多服务器**真并发**：一个进程内多个 frpc 实例互不影响，各自独立状态、日志与重连
- 代理是**全局资源**：一次添加，可被任意多台服务器勾选复用
- 配置既能表单编辑，也能直接改文本（TOML/INI/YAML/JSON），保存前用内核自身校验语法
- 前台服务常驻 + 智能省电三档 + 断线自动重连 + 网络切换即时恢复
- 通知栏按实例逐台显示，样式/级别/显示项/动作按钮全部可配
- 本地备份与 **WebDAV 远程备份**（默认坚果云）、选择恢复、自动备份
- 内置 **MCP 工具服务**：Claude Code 等 AI 客户端可在本机通过 HTTP 直接读写配置、启停服务器
- 运行日志按服务器着色、可筛选、可导出

## 下载

到 [Releases](https://github.com/w2018/frpMate/releases) 下载最新的 `frpmate-vX.Y.Z.apk` 安装即可。

> 仅支持 arm64-v8a 设备（近年的手机基本都是）。模拟器若不是 ARM 架构，可能因指令转译无法运行 Go 内核 —— 请用真机验证。

## 从源码构建

需要：JDK 17、Android SDK（platform 35 / build-tools 35）、Android NDK（r26/r27），以及已打包在 `frp-source/vendor/` 的内核 `.so`（仓库已内置，无需联网编译内核）。

```bash
./gradlew assembleDebug      # 调试包
./gradlew assembleRelease    # 发布包（R8 混淆，需要签名证书）
```

签名：把 keystore 放到项目根 `frpmate-release.jks`，并通过环境变量提供口令（或 `local.properties`）：

```
RELEASE_STORE_FILE / RELEASE_STORE_PASSWORD / RELEASE_KEY_ALIAS / RELEASE_KEY_PASSWORD
```

### 重新编译 frp 内核（可选）

内核源码不入库，只提交编译好的 `frp-source/vendor/<版本>/arm64-v8a.zip`。需要改内核时：

```powershell
# 先把对应版本的 frp 源码放到 frp-source/<版本>/（如 frp-source/v0.72.0）
cd frp-source/bridge
./build.ps1 -FrpVersion v0.72.0,v0.53.2
```

脚本会 `go build -buildmode=c-shared` 出 `libfrpc_core_<tag>.so`，再用 NDK clang 编一层薄 JNI 桥 `libfrp_jni_<tag>.so`（JNI 符号前缀由包名 `com.w2018.frpmate` 决定），最后重打 vendor 压缩包。详见 [frp-source/构建与维护.md](frp-source/构建与维护.md)。

## 项目结构

```
app/                       Android 应用（Compose UI + 原生桥调用）
  src/main/java/com/w2018/frpmate/
    core/                  内核加载与多实例状态机、配置模型、通知、备份、MCP 工具
    service/               前台服务、开机自启、通知动作
    ui/                    5 个一级页 + 二级页（配置/代理/日志/设置/备份/MCP…）
  src/main/aidl/           :kernel_alt 进程的 AIDL 接口（第二个内核跑在独立进程）
frp-source/
  bridge/                  Go C ABI 桥 + JNI 薄桥 + 构建脚本
  vendor/                  已编译内核包（CI 依赖）
  out/                     本机构建产物（不入库）
doc/版本变更记录.md        版本变更记录（唯一入库的文档）
.github/workflows/         打 tag 自动构建签名包并发布
```

## 技术要点

- **为什么不直接 gomobile / 直接写 JNI**：Go 的 `//export` 拿不到 `JNIEnv`，所以走 `-buildmode=c-shared` 出一层 C ABI（`FrpcStart/FrpcStop/FrpcStatus/FrpcReload/FrpcParse/FrpcValidate/...`，返回 JSON），再用一个几十行的 C 文件做 JNI 转发。
- **两个内核为什么分进程**：同一进程里加载两个 Go runtime 会互相破坏（实测 `fatal error: bad sweepgen in refill`）。第二个内核跑在 `:kernel_alt` 进程，通过 AIDL 调用。
- **同一内核不能卸载**：Android 上 `System.loadLibrary` 后无法安全 `dlclose`（Go 的 M 线程与信号处理器仍在），所以「释放内核」只能靠退出进程。

## 许可与免责

本项目以 Apache License 2.0 发布，详见 [LICENSE](LICENSE)。frp 本身亦为 Apache License 2.0，版权归 [fatedier/frp](https://github.com/fatedier/frp) 作者所有。

本应用是 frp 的第三方客户端，与 frp 官方无关联。请在**合法合规**的前提下使用；通过本应用将内网服务暴露到公网的风险由使用者自行承担。