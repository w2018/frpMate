package com.w2018.frpmate.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.w2018.frpmate.core.AppState
import com.w2018.frpmate.core.ConfigStore
import com.w2018.frpmate.core.EngineState
import com.w2018.frpmate.core.Kernel
import com.w2018.frpmate.core.Kernels
import com.w2018.frpmate.core.Prefs
import com.w2018.frpmate.core.Sys
import com.w2018.frpmate.core.ServerCfg
import com.w2018.frpmate.core.Traffic
import com.w2018.frpmate.ui.Ui
import com.w2018.frpmate.ui.components.FrpCard
import com.w2018.frpmate.ui.components.FrpSwitch
import com.w2018.frpmate.ui.components.FrpTag
import com.w2018.frpmate.ui.theme.Dimens
import com.w2018.frpmate.ui.theme.LocalFrpPalette
import com.w2018.frpmate.ui.theme.MonoFamily
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    onOpenLogs: () -> Unit = {},
    onOpenProxies: () -> Unit = {},
    onOpenTraffic: () -> Unit = {},
    onOpenServer: (String) -> Unit = {},
) {
    val p = LocalFrpPalette.current
    val scroll = rememberScrollState()
    // 读取变更计数：服务器 enabled / 代理勾选等模型字段不是 Compose 可观察对象，
    // 靠 rev 变化驱动整页重组，保证「开启成功后开关/状态立即更新」。
    @Suppress("UNUSED_VARIABLE") val cfgRev = ConfigStore.rev

    // 每秒刷新所有实例状态（前台服务在跑时会更快刷新，这里兜底）
    val tick by produceState(0L) {
        while (true) {
            delay(1000)
            AppState.refresh()
            value = System.currentTimeMillis()
        }
    }
    LaunchedEffect(Unit) {
        AppState.refresh()
        AppState.refreshLogs()
        while (true) {
            delay(1500)
            AppState.refreshLogs(max = 8)
        }
    }

    val servers = ConfigStore.servers
    val runningCount = AppState.runningCount()
    val enabledCount = servers.count { it.enabled }
    val allProxyCount = ConfigStore.proxies.size
    val speed = remember(tick, runningCount, Prefs.powerTier) {
        if (runningCount > 0 && Prefs.powerTier < 2) Traffic.speed() else 0L to 0L
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = Dimens.pagePadding)
            .padding(top = 6.dp, bottom = 90.dp),
    ) {
        // 通知权限被关时给出可见提示（否则前台服务通知不显示，用户会以为没运行）
        val ctx = LocalContext.current
        if (!Sys.notificationsEnabled(ctx)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Dimens.cardRadius))
                    .background(p.warn.copy(alpha = if (p.isDark) 0.16f else 0.10f))
                    .border(1.dp, p.warn.copy(alpha = 0.45f), RoundedCornerShape(Dimens.cardRadius))
                    .clickable { Sys.openAppNotificationSettings(ctx) }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("🔔", fontSize = 15.sp)
                Spacer(Modifier.width(9.dp))
                Text(
                    "通知已关闭，连接状态不会显示在通知栏 · 点此去开启",
                    fontSize = 12.sp, color = p.warn, maxLines = 2,
                    modifier = Modifier.weight(1f),
                )
                Text("›", fontSize = 16.sp, color = p.warn)
            }
            Spacer(Modifier.height(10.dp))
        }

        // ---------- 总览 ----------
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Dimens.cardRadius))
                .background(p.bg)
                .border(1.dp, p.line2, RoundedCornerShape(Dimens.cardRadius)),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            listOf(
                                p.accent.copy(alpha = if (p.isDark) 0.28f else 0.16f),
                                p.accent2.copy(alpha = if (p.isDark) 0.10f else 0.07f),
                            ),
                        )
                    )
                    .padding(vertical = 18.dp, horizontal = 18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(
                        when {
                            runningCount > 0 -> EngineState.RUNNING
                            ConfigStore.servers.any { AppState.statusOf(it.id).state == EngineState.STARTING } -> EngineState.STARTING
                            else -> EngineState.STOPPED
                        }
                    )
                    Spacer(Modifier.weight(1f))
                    if (Prefs.tierAuto) {
                        val tier = Prefs.powerTier
                        val tColor = when (tier) { 3 -> p.err; 2 -> p.warn; else -> p.ok }
                        val tName = when (tier) { 3 -> "暂停"; 2 -> "均衡"; else -> "全速" }
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(tColor.copy(alpha = if (p.isDark) 0.22f else 0.14f))
                                .padding(horizontal = 11.dp, vertical = 3.dp)
                        ) {
                            Text(
                                "⚡ 智能省电 · 档$tier $tName · " +
                                    "${com.w2018.frpmate.core.TierController.level}%" +
                                    if (com.w2018.frpmate.core.TierController.charging) " 充电" else "",
                                fontSize = 10.5f.sp, fontWeight = FontWeight.Bold, color = tColor,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                HeroDial(
                    running = runningCount,
                    starting = ConfigStore.servers.any { AppState.statusOf(it.id).state == EngineState.STARTING },
                    paused = Prefs.powerTier == 3 && AppState.saverPaused,
                    onClick = {
                        // 只要有任何一台在运行或正在连接，这一下就是「立刻全部停止」
                        val anyActive = runningCount > 0 ||
                            ConfigStore.servers.any { AppState.statusOf(it.id).state == EngineState.RUNNING || AppState.statusOf(it.id).state == EngineState.STARTING }
                        if (anyActive) {
                            // 停前台服务 + 全部实例，并锁定，避免看门狗/自动重连又拉起
                            com.w2018.frpmate.service.FrpcService.requestStop(ctx)
                        } else if (ConfigStore.servers.none { it.enabled }) {
                            Ui.toast("还没有激活的服务器，请先在下方打开一台服务器的开关")
                        } else {
                            // 通过前台服务启动：同时建立常驻通知、看门狗与自动重连
                            com.w2018.frpmate.service.FrpcService.requestStart(ctx)
                        }
                    },
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "$runningCount 台运行中 · 已激活 $enabledCount / 共 ${servers.size} 台服务器",
                    fontSize = 13.sp,
                    fontFamily = MonoFamily,
                    color = if (p.isDark) Color(0xFFCFE0FF) else Color(0xFF3A5B9E),
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth().clickable { onOpenTraffic() }, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Metric("运行中", "$runningCount", Modifier.weight(1f))
                    Metric("上行", if (runningCount == 0) "0 B/s" else if (Prefs.powerTier >= 2) "—" else Traffic.humanSpeed(speed.first), Modifier.weight(1f))
                    Metric("下行", if (runningCount == 0) "0 B/s" else if (Prefs.powerTier >= 2) "—" else Traffic.humanSpeed(speed.second), Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text(
                        if (Prefs.powerTier >= 2) "智能省电 · 不显示实时网速（仍统计流量）" else "点右上「流量统计」查看用量 · 单位自动",
                        fontSize = 10.5f.sp, color = p.muted2, modifier = Modifier.weight(1f),
                    )
                    Text("流量统计 ›", fontSize = 10.5f.sp, color = p.accent, modifier = Modifier.clickable { onOpenTraffic() })
                }
            }
        }

        // ---------- 服务器列表 ----------
        SectionHeader("服务器", "管理 ›") { onOpenProxies() }
        if (servers.isEmpty()) {
            FrpCard(padding = PaddingValues(14.dp)) {
                Text("还没有服务器，去「服务器」页添加", fontSize = 12.sp, color = p.muted2)
            }
        }
        servers.forEachIndexed { i, s ->
            ServerRow(
                s = s,
                last = i == servers.lastIndex,
                onToggle = { on -> toggleServer(s, on) },
                onOpen = { onOpenServer(s.id) },
                onRetry = { AppState.retryServer(s) },
            )
        }

        // ---------- 最近日志 ----------
        SectionHeader("最近日志", "全部 ›") { onOpenLogs() }
        FrpCard(padding = PaddingValues(12.dp)) {
            Column {
                val lines = AppState.logs.takeLast(4)
                if (lines.isEmpty()) {
                    Text("暂无日志", fontSize = 11.5f.sp, color = p.muted2)
                }
                lines.forEach { L ->
                    Row(Modifier.padding(vertical = 1.5.dp), verticalAlignment = Alignment.Top) {
                        Text(L.time, fontSize = 10.sp, fontFamily = MonoFamily, color = p.logTime, maxLines = 1, softWrap = false)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            L.level, fontSize = 10.sp, fontFamily = MonoFamily, fontWeight = FontWeight.Bold,
                            color = when (L.level) { "W" -> p.lvWarn; "E" -> p.lvErr; "D" -> p.lvDbg; else -> p.lvInfo },
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            L.msg, fontSize = 10.sp, fontFamily = MonoFamily, color = p.logTx,
                            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

/** 切换一台服务器：on=激活并连接；off=停止。
 *  作为顶层函数避免在 Composable 里捕获；逻辑简单同步。 */
private fun toggleServer(s: ServerCfg, on: Boolean) {
    s.enabled = on
    ConfigStore.save()
    if (on) {
        val px = ConfigStore.proxiesFor(s)
        if (px.isEmpty()) {
            Ui.toast("「${s.name}」还没有启用任何代理，连接后将不会转发任何端口")
        } else {
            Ui.toast("已激活「${s.name}」，点上方圆盘启动连接")
        }
    } else {
        AppState.stopServer(s.id)
        Ui.toast("已停用「${s.name}」")
    }
}

@Composable
private fun ServerRow(
    s: ServerCfg,
    last: Boolean,
    onToggle: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onRetry: () -> Unit,
) {
    val p = LocalFrpPalette.current
    val st = AppState.statusOf(s.id)
    val connected = AppState.connectedOf(s.id)
    val timedOut = AppState.timedOutOf(s.id)
    // 这台服务器选的内核是否已在设置里被关闭：关了就不会加载，也就连不上
    val kernelOff = !Kernels.isEnabled(Kernel.of(s.kernelVersion))
    val stateText = when {
        kernelOff -> "内核 ${Kernel.of(s.kernelVersion).id} 已关闭"
        connected -> "已连接"
        st.state == EngineState.STARTING -> "连接中"
        st.state == EngineState.ERROR -> "连接失败"
        st.state == EngineState.RUNNING -> "运行中"
        else -> "未连接"
    }
    val dotColor by animateColorAsState(
        when {
            kernelOff -> p.err
            connected -> p.ok
            st.state == EngineState.STARTING -> p.warn
            st.state == EngineState.ERROR -> p.err
            else -> p.muted2
        },
        tween(450), label = "srvDot",
    )
    var on by remember(s.id, s.enabled) { mutableStateOf(s.enabled) }
    val proxyCount = ConfigStore.proxiesFor(s).size

    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = if (last) 0.dp else 9.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(p.card2)
            .border(1.dp, if (connected) p.ok.copy(alpha = 0.45f) else p.line, RoundedCornerShape(13.dp))
            .clickable { onOpen() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(p.card),
            contentAlignment = Alignment.Center,
        ) { FrpTag(Kernel.of(s.kernelVersion).let { if (it.legacy) "INI" else "TOML" }) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp), contentAlignment = Alignment.Center) {
                    if (connected) {
                        val inf = rememberInfiniteTransition(label = "pulse2")
                        val pr by inf.animateFloat(0.9f, 1.9f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "pr2")
                        val pa by inf.animateFloat(0.55f, 0f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "pa2")
                        Box(Modifier.size(6.dp * pr).clip(CircleShape).background(p.ok.copy(alpha = pa)))
                    }
                    Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
                }
                Spacer(Modifier.width(6.dp))
                Text(s.name.ifBlank { "未命名服务器" }, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = p.text, maxLines = 1)
                if (!s.enabled) {
                    Spacer(Modifier.width(6.dp))
                    Text("未激活", fontSize = 9.5f.sp, color = p.muted2)
                }
            }
            Text(
                "${s.serverAddr.ifBlank { "未填写地址" }}:${s.serverPort} · $proxyCount 个代理",
                fontSize = 11.5f.sp, fontFamily = MonoFamily, color = p.muted2,
                modifier = Modifier.padding(top = 2.dp), maxLines = 1,
            )
            Text(
                stateText,
                fontSize = 11.sp, color = dotColor, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 1.dp), maxLines = 1,
            )
            if (s.enabled && (st.state == EngineState.ERROR || timedOut)) {
                Text(
                    st.error ?: "连接超时，点此重试",
                    fontSize = 10.5f.sp, color = p.err, maxLines = 1,
                    modifier = Modifier.padding(top = 2.dp).clickable { onRetry() },
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        FrpSwitch(on) { v ->
            on = v
            onToggle(v)
        }
    }
}

/** 首页大圆盘：连接成功时绿色圆环 + 环绕光弧/小圆点旋转（还原原型的 .big-btn 效果）。
 *  已连接显示「断开 / 已连接」，未连接显示「启动 / 未连接」；点按启动或断开全部已激活服务器。 */
@Composable
private fun HeroDial(running: Int, starting: Boolean, paused: Boolean, onClick: () -> Unit) {
    val p = LocalFrpPalette.current
    val connected = running > 0
    val animating = connected || starting
    // 用帧时间手动推进角度：不依赖系统「动画时长缩放」，用户关掉动画/省电模式下彗星也照常转
    var angle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(animating) {
        if (!animating) { angle = 0f; return@LaunchedEffect }
        val startNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val sec = (now - startNanos) / 1_000_000_000f
                angle = (sec % 3.2f) / 3.2f * 360f
            }
        }
    }
    val ringColor = when {
        connected -> p.ok
        starting -> p.warn
        else -> p.line2
    }

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.size(188.dp), contentAlignment = Alignment.Center) {
            // 外圈：绿色细圆环 + 旋转光弧 + 两个环绕小圆点
            androidx.compose.foundation.Canvas(Modifier.size(188.dp)) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val r = (size.minDimension / 2f) - 4.dp.toPx()
                // 静态圆环：仅在未连接/未启动时显示；彗星环绕时不再保留外圈圆环
                if (!animating) {
                    drawCircle(
                        color = ringColor.copy(alpha = 0.35f),
                        radius = r,
                        center = androidx.compose.ui.geometry.Offset(cx, cy),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()),
                    )
                }
                if (animating) {
                    rotate(angle, pivot = androidx.compose.ui.geometry.Offset(cx, cy)) {
                        // 彗星环绕：明亮的彗核 + 身后渐隐的长尾（沿圆环向后拖尾）
                        val spanDeg = 150f
                        val seg = 42
                        for (i in seg downTo 0) {
                            val t = i / seg.toFloat()               // 0 = 彗核，1 = 尾梢
                            val deg = -spanDeg * t
                            val rad = Math.toRadians(deg.toDouble())
                            val x = cx + (r * kotlin.math.cos(rad)).toFloat()
                            val y = cy + (r * kotlin.math.sin(rad)).toFloat()
                            val alpha = (1f - t) * (1f - t) * 0.95f
                            val dotR = (3.4f * (1f - t) + 0.4f)
                            drawCircle(
                                color = ringColor.copy(alpha = alpha),
                                radius = dotR.dp.toPx(),
                                center = androidx.compose.ui.geometry.Offset(x, y),
                            )
                        }
                        // 尾迹细弧（靠近头部渐亮，尾部渐隐）
                        drawArc(
                            brush = Brush.sweepGradient(
                                listOf(
                                    ringColor.copy(alpha = 0f), ringColor.copy(alpha = 0f),
                                    ringColor.copy(alpha = 0f), ringColor.copy(alpha = 0f),
                                    ringColor.copy(alpha = 0f), ringColor.copy(alpha = 0.55f),
                                    ringColor.copy(alpha = 0.95f),
                                )
                            ),
                            startAngle = -spanDeg,
                            sweepAngle = spanDeg,
                            useCenter = false,
                            topLeft = androidx.compose.ui.geometry.Offset(cx - r, cy - r),
                            size = androidx.compose.ui.geometry.Size(r * 2, r * 2),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(
                                width = 2.2.dp.toPx(),
                                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                            ),
                        )
                        // 彗核光晕
                        val hx = cx + r
                        val hy = cy
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    ringColor,
                                    ringColor.copy(alpha = 0.38f),
                                    ringColor.copy(alpha = 0f),
                                ),
                                center = androidx.compose.ui.geometry.Offset(hx, hy),
                                radius = 13.dp.toPx(),
                            ),
                            radius = 13.dp.toPx(),
                            center = androidx.compose.ui.geometry.Offset(hx, hy),
                        )
                    }
                }            }
// 内圆：浅蓝紫渐变球
            Box(
                Modifier
                    .size(158.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                p.accent.copy(alpha = if (p.isDark) 0.30f else 0.13f),
                                p.accent2.copy(alpha = if (p.isDark) 0.20f else 0.09f),
                                p.card.copy(alpha = if (p.isDark) 0.9f else 1f),
                            )
                        )
                    )
                    .border(1.dp, p.accent.copy(alpha = if (p.isDark) 0.35f else 0.18f), CircleShape)
                    .clickable { onClick() },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    PowerGlyph(
                        color = when {
                            paused -> p.err
                            connected -> p.ok
                            starting -> p.warn
                            else -> p.accent
                        },
                        size = 40.dp,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        when {
                            connected -> if (running > 1) "已连接 · $running 台" else "已连接"
                            starting -> "连接中…"
                            paused -> "已暂停（省电）"
                            else -> "未连接"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = p.muted2,
                    )
                }
            }
        }
    }
}
/** 矢量电源符号（⏻）：用 Canvas 绘制，避免设备字体缺字显示成方框；颜色随状态变化。 */
@Composable
private fun PowerGlyph(color: Color, size: androidx.compose.ui.unit.Dp = 40.dp) {
    androidx.compose.foundation.Canvas(Modifier.size(size)) {
        val stroke = 4.dp.toPx()
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val rad = (this.size.minDimension / 2f) - stroke
        // 圆环（顶部留 60° 缺口）
        drawArc(
            color = color,
            startAngle = -60f,
            sweepAngle = 300f,
            useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(cx - rad, cy - rad),
            size = androidx.compose.ui.geometry.Size(rad * 2, rad * 2),
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = stroke,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            ),
        )
        // 顶部竖线（从缺口上方插入圆心）
        drawLine(
            color = color,
            start = androidx.compose.ui.geometry.Offset(cx, cy - rad - stroke),
            end = androidx.compose.ui.geometry.Offset(cx, cy),
            strokeWidth = stroke,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
    }
}

/** 分组标题行：左标题 + 右侧跳转链接（对应原型 .sec-title + .tiny.muted）。 */
@Composable
private fun SectionHeader(title: String, action: String, onAction: () -> Unit) {
    val p = LocalFrpPalette.current
    Row(
        Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.2.sp, color = p.muted2, modifier = Modifier.weight(1f),
        )
        Text(
            action, fontSize = 11.5f.sp, color = p.muted,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onAction() }.padding(2.dp),
        )
    }
}

@Composable
private fun StatusPill(state: EngineState) {
    val p = LocalFrpPalette.current
    val (text, dot) = when (state) {
        EngineState.RUNNING -> "运行中" to p.ok
        EngineState.STARTING -> "连接中" to p.warn
        EngineState.ERROR -> "连接失败" to p.err
        EngineState.STOPPED -> "未运行" to p.muted2
    }
    val pulse = rememberInfiniteTransition(label = "pill")
    val blink by pulse.animateFloat(
        1f, 0.45f,
        infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "blink",
    )
    val animateDot = state == EngineState.RUNNING || state == EngineState.STARTING
    Row(
        Modifier
            .clip(CircleShape)
            .background(if (p.isDark) Color.Black.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.78f))
            .border(1.dp, if (p.isDark) Color.Transparent else Color(0x1412203A), CircleShape)
            .padding(horizontal = 13.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(dot)) {
            if (animateDot) Box(Modifier.size(8.dp).clip(CircleShape).background(dot.copy(alpha = blink)))
        }
        Spacer(Modifier.width(7.dp))
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.5.sp, color = if (p.isDark) Color(0xFFE9EFFB) else Color(0xFF12203A))
    }
}

/** 指标块：数值在上、标签在下（对应原型 .metric）。 */
@Composable
private fun Metric(label: String, value: String, modifier: Modifier = Modifier) {
    val p = LocalFrpPalette.current
    Column(
        modifier
            .clip(RoundedCornerShape(13.dp))
            .background(if (p.isDark) Color.Black.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.7f))
            .padding(vertical = 11.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, fontSize = 17.sp, fontFamily = MonoFamily, fontWeight = FontWeight.ExtraBold, color = if (p.isDark) Color(0xFFE7EEF8) else Color(0xFF12203A), maxLines = 1)
        Text(label, fontSize = 10.5f.sp, letterSpacing = 0.4.sp, color = p.muted, modifier = Modifier.padding(top = 3.dp))
    }
}


