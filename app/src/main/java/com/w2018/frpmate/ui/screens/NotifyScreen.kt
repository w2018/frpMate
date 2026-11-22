package com.w2018.frpmate.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import com.w2018.frpmate.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.w2018.frpmate.core.Prefs
import com.w2018.frpmate.ui.Ui
import com.w2018.frpmate.ui.components.FrpButton
import com.w2018.frpmate.ui.components.FrpCard
import com.w2018.frpmate.ui.components.FrpChip
import com.w2018.frpmate.ui.components.FrpSwitch
import com.w2018.frpmate.ui.components.SectionTitle
import com.w2018.frpmate.ui.components.SwitchRow
import com.w2018.frpmate.ui.theme.Dimens
import com.w2018.frpmate.ui.theme.LocalFrpPalette
import com.w2018.frpmate.ui.theme.MonoFamily

private val NF_STATES = listOf("已连接", "连接中", "连接失败", "已断开")

@Composable
fun NotifyScreen(onBack: () -> Unit) {
    val p = LocalFrpPalette.current
    var state by remember { mutableStateOf("已连接") }
    var style by remember { mutableStateOf(Prefs.notifyStyle) }
    var level by remember { mutableStateOf(Prefs.notifyLevel) }
    var showServer by remember { mutableStateOf(Prefs.notifyShowServer) }
    var showUptime by remember { mutableStateOf(Prefs.notifyShowUptime) }
    var showTraffic by remember { mutableStateOf(Prefs.notifyShowTraffic) }
    var showProxies by remember { mutableStateOf(Prefs.notifyShowProxies) }
    // 之前这里是硬编码 true，且保存时根本没写回，导致「设置不生效」
    var sound by remember { mutableStateOf(Prefs.notifySound) }
    var vibrate by remember { mutableStateOf(Prefs.notifyVibrate) }
    var runningOnly by remember { mutableStateOf(Prefs.notifyRunningOnly) }
    var actCopy by remember { mutableStateOf(Prefs.notifyActionCopy) }
    var actOpen by remember { mutableStateOf(Prefs.notifyActionOpen) }

    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(4.dp))
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Dimens.pagePadding)
                .padding(bottom = 20.dp)
        ) {
            Row {
                NF_STATES.forEach { s ->
                    FrpChip(s, state == s) { state = s }
                    Spacer(Modifier.width(7.dp))
                }
            }
            Spacer(Modifier.height(11.dp))
            NotifyPreview(state, style, level, showServer, showUptime, showTraffic, showProxies)
            Spacer(Modifier.height(6.dp))
            Text("↑ 效果预览，实机由系统渲染（样式随系统版本略有差异）", fontSize = 10.5f.sp, color = p.muted2)

            SectionTitle("通知样式")
            Row {
                listOf("big" to "标准 · 多行文本", "inbox" to "代理列表", "compact" to "单行精简").forEach { (k, label) ->
                    FrpChip(label, style == k) { style = k }
                    Spacer(Modifier.width(7.dp))
                }
            }
            Spacer(Modifier.height(9.dp))
            Text(
                when (style) {
                    "inbox" -> "代理列表样式会把每个代理的状态逐行展开，最多 5 行 + 「还有 n 个」折叠。"
                    "compact" -> "单行精简只显示一行状态文本，适合省电或小屏。"
                    else -> "标准样式使用 BigTextStyle 支持多行文本，展开后可见服务器、时长、流量与代理状态。"
                },
                fontSize = 11.sp,
                color = p.muted2,
            )

            SectionTitle("显示内容")
            FrpCard(padding = PaddingValues(horizontal = 15.dp, vertical = 4.dp)) {
                Column {
                    SwitchRow("服务器地址", "my.frps.cn:7000") { FrpSwitch(showServer) { showServer = it } }
                    SwitchRow("运行时长", "01:23:45 · 每秒刷新") { FrpSwitch(showUptime) { showUptime = it } }
                    SwitchRow("实时流量", "上行 / 下行速率") { FrpSwitch(showTraffic) { showTraffic = it } }
                    SwitchRow("代理清单", "仅列表样式生效") { FrpSwitch(showProxies) { showProxies = it } }
                }
            }

            SectionTitle("状态栏小图标")
            Row(verticalAlignment = Alignment.CenterVertically) {
                listOf(24, 20, 16).forEach { dp ->
                    Box(
                        Modifier
                            .size((dp + 8).dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(p.card2),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_stat_frp),
                            contentDescription = null,
                            modifier = Modifier.size(dp.dp),
                            colorFilter = ColorFilter.tint(p.text),
                        )
                    }
                    Spacer(Modifier.width(9.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "使用 24dp 单色矢量图标（白色填充 + 透明背景），不随连接状态改色，避免被系统染色后对比度不足。",
                fontSize = 11.sp,
                color = p.muted2,
            )

            SectionTitle("操作按钮")
            Row {
                FrpChip("断开连接", true) { Ui.toast("连接状态下显示「断开」，未连接时自动换成「启动」") }
                Spacer(Modifier.width(7.dp))
                FrpChip("复制地址", actCopy) { actCopy = !actCopy }
                Spacer(Modifier.width(7.dp))
                FrpChip("打开应用", actOpen) { actOpen = !actOpen }
            }
            Spacer(Modifier.height(7.dp))
            Text(
                "「断开 / 启动」按钮固定存在（随连接状态自动切换）；复制地址与打开应用可开关。系统最多显示 3 个按钮。",
                fontSize = 11.sp,
                color = p.muted2,
            )

            SectionTitle("级别与提醒")
            Row {
                listOf("low" to "低（静默）", "default" to "默认", "high" to "高（横幅）").forEach { (k, label) ->
                    FrpChip(label, level == k) { level = k }
                    Spacer(Modifier.width(7.dp))
                }
            }
            if (level == "high") {
                Spacer(Modifier.height(8.dp))
                FrpCard(padding = PaddingValues(12.dp)) {
                    Text(
                        "⚠ 高优先级会在屏幕顶部弹出横幅（Heads-up）。Android 8+ 需要渠道重要性为 HIGH，" +
                            "且用户未关闭该渠道的横幅权限。",
                        fontSize = 11.sp,
                        color = p.warn,
                    )
                }
            }
            Spacer(Modifier.height(9.dp))
            FrpCard(padding = PaddingValues(horizontal = 15.dp, vertical = 4.dp)) {
                Column {
                    SwitchRow("声音提醒", "连接成功 / 失败时响铃") { FrpSwitch(sound) { sound = it } }
                    SwitchRow("震动提醒", "与声音同步") { FrpSwitch(vibrate) { vibrate = it } }
                    SwitchRow("仅在运行中显示", "停止后不保留通知（Android 前台服务实际需求仍会显示）") { FrpSwitch(runningOnly) { runningOnly = it } }
                }
            }

            SectionTitle("平台约束")
            FrpCard(padding = PaddingValues(13.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("• 前台服务通知不可被划掉，需在应用内停止服务。", fontSize = 11.sp, color = p.muted2)
                    Text("• Android 8+ 需通知渠道「连接状态」（conn_default）。", fontSize = 11.sp, color = p.muted2)
                    Text(
                        "• Android 13+ 若拒绝 POST_NOTIFICATIONS，服务仍可运行但无通知显示。",
                        fontSize = 11.sp,
                        color = p.muted2,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            FrpButton(
                "保存通知设置",
                onClick = {
                    Prefs.notifyStyle = style
                    Prefs.notifyLevel = level
                    Prefs.notifyShowServer = showServer
                    Prefs.notifyShowUptime = showUptime
                    Prefs.notifyShowTraffic = showTraffic
                    Prefs.notifyShowProxies = showProxies
                    Prefs.notifySound = sound
                    Prefs.notifyVibrate = vibrate
                    Prefs.notifyRunningOnly = runningOnly
                    Prefs.notifyActionCopy = actCopy
                    Prefs.notifyActionOpen = actOpen
                    Ui.toast("通知设置已保存 ✓")
                },
                primary = true,
            )
        }
    }
}

/** 仿系统通知卡片。 */
@Composable
private fun NotifyPreview(
    state: String,
    style: String,
    level: String,
    showServer: Boolean,
    showUptime: Boolean,
    showTraffic: Boolean,
    showProxies: Boolean,
) {
    val p = LocalFrpPalette.current
    val dotColor = when (state) {
        "已连接" -> p.ok
        "连接中" -> p.warn
        "连接失败" -> p.err
        else -> p.muted2
    }
    Column(Modifier.fillMaxWidth()) {
        if (level == "high") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 15.dp, topEnd = 15.dp))
                    .background(p.warn.copy(alpha = 0.18f))
                    .padding(horizontal = 13.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("FRP", fontSize = 9.5f.sp, fontWeight = FontWeight.Bold, color = p.warn)
                Spacer(Modifier.width(6.dp))
                Text("frpmate · 横幅通知", fontSize = 9.5f.sp, color = p.warn)
            }
        }
        FrpCard(padding = PaddingValues(13.dp)) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(p.accent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("⇅", fontSize = 12.sp, color = p.accent)
                    }
                    Spacer(Modifier.width(9.dp))
                    Column(Modifier.weight(1f)) {
                        Text("frpmate", fontSize = 11.sp, color = p.muted2)
                        Text("$state · 1 个代理运行中", fontSize = 12.5f.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                    }
                    Box(Modifier.size(7.dp).clip(RoundedCornerShape(4.dp)).background(dotColor))
                }
                Spacer(Modifier.height(8.dp))

                val lines = buildList {
                    if (showServer) add("服务器  my.frps.cn:7000")
                    if (showUptime) add("运行时长  01:23:45")
                    if (showTraffic) add("流量  ↑ 12.4 KB/s   ↓ 96.8 KB/s")
                    if (style == "inbox" && showProxies) {
                        add("ssh        online")
                        add("web        online")
                        add("dns        online")
                    } else if (style != "inbox") {
                        add("代理  ssh · web · dns 全部在线")
                    }
                }
                if (lines.isEmpty()) {
                    Text("（未选择任何显示内容）", fontSize = 11.sp, color = p.muted2)
                } else {
                    lines.forEachIndexed { i, l ->
                        if (style == "compact" && i > 0) return@forEachIndexed
                        Text(l, fontSize = 11.sp, fontFamily = MonoFamily, color = p.muted)
                        Spacer(Modifier.height(2.dp))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row {
                    if (state == "已连接") {
                        listOf("断开连接", "重连", "打开应用").forEach {
                            Text("$it", fontSize = 10.5f.sp, color = p.accent, modifier = Modifier.padding(end = 12.dp))
                        }
                    } else {
                        Text("启动", fontSize = 10.5f.sp, color = p.accent)
                    }
                }
            }
        }
    }
}
