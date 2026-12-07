package com.w2018.frpmate.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.w2018.frpmate.BuildConfig
import com.w2018.frpmate.core.AppRestart
import com.w2018.frpmate.core.AppState
import com.w2018.frpmate.core.Kernel
import com.w2018.frpmate.core.Kernels
import com.w2018.frpmate.core.Prefs
import com.w2018.frpmate.core.Sys
import com.w2018.frpmate.ui.ConfirmRequest
import com.w2018.frpmate.ui.Ui
import com.w2018.frpmate.ui.components.FrpButton
import com.w2018.frpmate.ui.components.FrpSwitch
import com.w2018.frpmate.ui.components.SectionTitle
import com.w2018.frpmate.ui.components.SwitchRow
import com.w2018.frpmate.ui.theme.Dimens
import com.w2018.frpmate.ui.theme.LocalFrpPalette
import com.w2018.frpmate.ui.theme.MonoFamily

@Composable
fun SettingsScreen(
    onBackup: () -> Unit,
    onNotify: () -> Unit,
    onAbout: () -> Unit = {},
    onTraffic: () -> Unit = {},
    onMcp: () -> Unit = {},
) {
    val p = LocalFrpPalette.current
    val ctx = LocalContext.current
    val box = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(Dimens.innerRadius))
        .background(p.card)
        .padding(horizontal = 15.dp, vertical = 4.dp)

    var showKernelHelp by remember { mutableStateOf(false) }
    var showKernelBlock by remember { mutableStateOf(false) }
    // 改内核启用状态后必须重启应用才会按新的进程布局加载，这里先记下来、由用户确认
    var pendingRestart by remember { mutableStateOf(false) }
    var showLang by remember { mutableStateOf(false) }
    var permTick by remember { mutableStateOf(0) }
    var notifyOk by remember { mutableStateOf(Sys.notificationsEnabled(ctx)) }
    var batteryOk by remember { mutableStateOf(Sys.batteryIgnored(ctx)) }
    LaunchedEffect(permTick) {
        notifyOk = Sys.notificationsEnabled(ctx)
        batteryOk = Sys.batteryIgnored(ctx)
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Dimens.pagePadding)
            .padding(top = 4.dp, bottom = 90.dp)
    ) {
        SectionTitle("运行")
        Column(box) {
            SwitchRow("开机自启", "设备启动后自动启动 frpc") {
                FrpSwitch(Prefs.autoStart) { Prefs.autoStart = it }
            }
            SwitchRow("前台常驻服务", "防止后台被系统回收，显示通知栏") {
                FrpSwitch(Prefs.keepAlive) { Prefs.keepAlive = it }
            }
            SwitchRow("断线自动重连", "网络恢复后自动重连 frps") {
                FrpSwitch(Prefs.reconnect) { Prefs.reconnect = it }
            }
            SwitchRow("智能省电", "按电量自动调节，无需手动选档") {
                FrpSwitch(Prefs.tierAuto) { on ->
                    // 已有确认弹窗时忽略重复点击，避免弹窗叠加/状态错乱
                    if (Ui.confirm != null) return@FrpSwitch
                    if (on) {
                        Ui.askConfirm(
                            ConfirmRequest(
                                title = "智能省电",
                                message = "开启后按电量区间自动定档，插拔充电器/跨区间会立刻切档：\n充电或 >70% 稳定穿透（全速）；\n30%~70% 均衡省电；\n<30% 深度省电（保持连接，仅降低刷新与检测频率，通知自动精简）。\n任何档位都不会断开连接或停止服务。",
                                confirmLabel = "开启",
                                onConfirm = {
                                    Prefs.tierAuto = true
                                    com.w2018.frpmate.core.TierController.apply(ctx)
                                    Ui.toast("已开启智能省电")
                                },
                            )
                        )
                    } else {
                        Prefs.tierAuto = false
                        com.w2018.frpmate.core.TierController.apply(ctx)
                        Ui.toast("已关闭智能省电")
                    }
                }
            }
            Box(Modifier.fillMaxWidth().clickable { onTraffic() }) {
                SwitchRow("流量统计", "今日 / 昨日 / 近 7 天 / 本月 / 今年 / 总计") {
                    Text("›", fontSize = 15.sp, color = p.muted2)
                }
            }
            // 权限缺失提示：点了直接去系统页
            if (!notifyOk) {
                PermRow(
                    "⚠ 通知权限未授予",
                    "Android 13+ 需允许通知，否则前台服务不显示通知",
                    "去开启",
                ) { Sys.openAppNotificationSettings(ctx) }
            }
            if (!batteryOk) {
                PermRow(
                    "⚠ 未加入电池优化白名单",
                    "系统可能在息屏后清理后台，导致连接中断",
                    "去设置",
                ) {
                    Prefs.batteryAsked = true
                    Sys.requestIgnoreBattery(ctx)
                }
            }
            Box(Modifier.fillMaxWidth().clickable { permTick++ }.padding(vertical = 10.dp)) {
                Text("重新检查权限", fontSize = 11.sp, color = p.accent)
            }
        }

        SectionTitle("frp 内核")
        Column(box) {
            Box(Modifier.fillMaxWidth().clickable { showKernelBlock = !showKernelBlock }) {
                SwitchRow("frp 内核", if (showKernelBlock) "收起" else "点击展开：两个内置内核") {
                    Text(if (showKernelBlock) "⌃" else "›", fontSize = 15.sp, color = p.muted2)
                }
            }
            if (showKernelBlock) {
            Text(
                "两个内核分别运行在独立进程中，因此可以同时启用、同时为不同服务器工作。\n改这里之后应用会自动重启，配置页里也不会再显示已关闭的内核。",
                fontSize = 11.sp,
                color = p.muted2,
                modifier = Modifier.padding(start = 4.dp, top = 10.dp, bottom = 2.dp),
            )
            Kernel.entries.forEach { k ->
                val on = Kernels.isEnabled(k)
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TagIcon(k.tag)
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            k.id,
                            fontSize = 13.5f.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (on) p.text else p.muted,
                        )
                        Text(
                            when {
                                !on -> "已关闭 · 不会加载，也不能被服务器选中"
                                Kernels.loadError(k) != null -> "内核加载失败：${Kernels.loadError(k)}"
                                else -> k.note
                            },
                            fontSize = 11.sp,
                            color = p.muted2,
                        )
                    }
                    FrpSwitch(on) { want ->
                        if (Kernels.setEnabled(k, want)) {
                            pendingRestart = true
                        } else {
                            Ui.toast("至少要保留一个内核，不能全部关闭")
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().clickable { showKernelHelp = true }) {
                SwitchRow("内核说明", "两个内核有什么区别") {
                    Text("›", fontSize = 15.sp, color = p.muted2)
                }
            }
            }
        }

        SectionTitle("外观与通知")
        Column(box) {
            SwitchRow("深色主题", "默认浅色，可手动切换") {
                FrpSwitch(Prefs.darkTheme) { Prefs.darkTheme = it }
            }
            SwitchRow("连接状态通知", "连接/断开时通知栏提醒") {
                FrpSwitch(Prefs.notifyEnabled) { Prefs.notifyEnabled = it }
            }
            Box(Modifier.clickable { onNotify() }) {
                SwitchRow("通知栏样式", "常驻通知 · 内容 · 操作按钮 · 级别") {
                    Text("›", fontSize = 15.sp, color = p.muted2)
                }
            }
            Box(Modifier.clickable { showLang = true }) {
                SwitchRow("语言", if (Prefs.language == "zh-CN") "简体中文" else Prefs.language) {
                    Text("›", fontSize = 15.sp, color = p.muted2)
                }
            }
        }

        SectionTitle("备份与同步")
        Column(box) {
            Row(
                Modifier.fillMaxWidth().clickable { onBackup() }.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TagIcon("☁")
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text("WebDAV 备份与恢复", fontSize = 13.5f.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                    Text(
                        if (Prefs.davUrl.contains("jianguoyun")) "坚果云 · ${Prefs.davDir} · 自动备份" else "自定义 WebDAV · ${Prefs.davDir}",
                        fontSize = 11.sp,
                        color = p.muted2,
                    )
                }
                Text("›", fontSize = 15.sp, color = p.muted2)
            }
        }

        SectionTitle("高级功能")
        Column(box) {
            Row(
                Modifier.fillMaxWidth().clickable { onMcp() }.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TagIcon("⌘")
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text("MCP 工具", fontSize = 13.5f.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                    Text(
                        if (Prefs.mcpEnabled) "已开启 · 127.0.0.1:${Prefs.mcpPort}/mcp" else "让 AI 客户端调用本机 frp 配置",
                        fontSize = 11.sp,
                        color = p.muted2,
                    )
                }
                Text("›", fontSize = 15.sp, color = p.muted2)
            }
        }

        SectionTitle("关于")
        Column(box) {
            Box(Modifier.clickable { onAbout() }) {
                SwitchRow("关于 frpmate", "版本、更新、许可与免责声明") {
                    Text("v${BuildConfig.VERSION_NAME}", fontSize = 11.sp, fontFamily = MonoFamily, color = p.muted2)
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }

    if (showKernelHelp) {
        SimpleDialog("frp 内核说明", onDismiss = { showKernelHelp = false }) {
            Text(
                "应用内置两个 frp 内核：\n\n" +
                    "• v0.72.0：推荐，支持 TOML / YAML / JSON 配置，用于新版 frps。\n" +
                    "• v0.53.2：兼容老服务端，额外支持 .ini 配置。\n\n" +
                    "每台服务器可以单独选内核，互不影响；连接时用哪个会显示在首页按钮上。",
                fontSize = 12.sp,
                color = p.muted,
                lineHeight = 19.sp,
            )
        }
    }
    if (showLang) {
        SimpleDialog("语言 / Language", onDismiss = { showLang = false }) {
            Column {
                LangRow("简体中文（默认）", Prefs.language == "zh-CN") {
                    Prefs.language = "zh-CN"
                    showLang = false
                    Ui.toast("已切换为简体中文")
                }
                LangRow("English", Prefs.language == "en-US") {
                    Ui.toast("英文稍后加入")
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "目前只有简体中文，英文稍后加入。",
                    fontSize = 11.sp,
                    color = p.muted2,
                )
            }
        }
    }
    if (pendingRestart) {
        LaunchedEffect(Unit) {
            // 弹一次即清标志：对话框自身由 Ui 状态托管，取消后不会再弹
            pendingRestart = false
            Ui.askConfirm(
                ConfirmRequest(
                    title = "内核设置已改变",
                    message = "内核与进程的对应关系在应用启动时确定，需要重启应用才会生效。\n" +
                        "重启后：已关闭的内核不再加载，配置页的内核选项也会隐藏它。\n" +
                        "正在运行的连接会短暂中断。",
                    confirmLabel = "立即重启",
                    cancelLabel = "稍后手动重启",
                    onConfirm = { AppRestart.restart(ctx) },
                )
            )
        }
    }
}

@Composable
private fun PermRow(title: String, desc: String, action: String, onClick: () -> Unit) {
    val p = LocalFrpPalette.current
    Row(
        Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.warn)
            Text(desc, fontSize = 11.sp, color = p.muted2)
        }
        Text(action, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = p.accent)
    }
}

@Composable
private fun LangRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val p = LocalFrpPalette.current
    Row(
        Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 13.sp, color = p.text, modifier = Modifier.weight(1f))
        if (selected) Text("✓", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.ok)
    }
}

@Composable
fun SimpleDialog(title: String, onDismiss: () -> Unit, body: @Composable () -> Unit) {
    val p = LocalFrpPalette.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 30.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(p.card)
                .padding(18.dp)
        ) {
            Column {
                Text(title, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = p.text)
                Spacer(Modifier.height(10.dp))
                body()
                Spacer(Modifier.height(14.dp))
                FrpButton("知道了", onClick = onDismiss, small = true)
            }
        }
    }
}

@Composable
private fun TagIcon(text: String) {
    val p = LocalFrpPalette.current
    Box(
        Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(p.accent.copy(alpha = 0.13f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.accent)
    }
}