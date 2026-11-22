package com.w2018.frpmate.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.w2018.frpmate.core.AppState
import com.w2018.frpmate.core.LogLine
import com.w2018.frpmate.core.ConfigStore
import com.w2018.frpmate.core.Prefs
import com.w2018.frpmate.ui.ConfirmRequest
import com.w2018.frpmate.ui.Ui
import com.w2018.frpmate.ui.components.FrpChip
import com.w2018.frpmate.ui.theme.Dimens
import com.w2018.frpmate.ui.theme.FrpPalette
import com.w2018.frpmate.ui.theme.LocalFrpPalette
import com.w2018.frpmate.ui.theme.MonoFamily
import kotlinx.coroutines.delay

@Composable
fun LogsScreen() {
    val p = LocalFrpPalette.current
    var q by remember { mutableStateOf("") }
    var level by remember { mutableStateOf("全部") }
    var paused by remember { mutableStateOf(false) }
    var wrap by remember { mutableStateOf(Prefs.logWrap) }
    var compact by remember { mutableStateOf(Prefs.logCompact) }
    var desc by remember { mutableStateOf(Prefs.logDesc) }
    var showServerPick by remember { mutableStateOf(false) }
    // 整块日志共用一个横向滚动状态：拖动任意位置，全部行同步平移，不会各行错位
    val hScroll = rememberScrollState()
    val vScroll = rememberScrollState()

    // 日志文件由内核写入，每秒拉一次尾部
    LaunchedEffect(paused) {
        while (!paused) {
            AppState.refreshLogs()
            delay(1000)
        }
    }

    val filtered: List<LogLine> = AppState.logs.filter { l ->
        val okLv = when (level) {
            "INFO" -> l.level == "I"
            "WARN" -> l.level == "W"
            "ERROR" -> l.level == "E"
            else -> true
        }
        okLv && (q.isBlank() || l.msg.contains(q, true) || l.tag.contains(q, true))
    }
    // 精简模式再滤掉心跳/健康检查这类噪声，只留关键事件
    val quiet: List<LogLine> = if (!compact) filtered else filtered.filterNot { l ->
        val m = l.msg.lowercase()
        m.contains("health check") || m.contains("heartbeat") || m.startsWith("ping")
    }
    // 倒序：最新在最上
    val shown: List<LogLine> = if (desc) quiet.asReversed() else quiet

    // 正序时只在用户本来就停在底部才跟随；倒序时新行插在最上，不需要滚动
    LaunchedEffect(shown.size, paused, desc) {
        if (!paused && !desc && shown.isNotEmpty()) {
            delay(80)
            if (vScroll.value >= vScroll.maxValue - 160) vScroll.animateScrollTo(vScroll.maxValue)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = Dimens.pagePadding)
            .padding(top = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(RoundedCornerShape(Dimens.smallRadius))
                    .background(p.bg2)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (q.isEmpty()) {
                    Text("搜索日志关键字", fontSize = 12.5f.sp, color = p.muted2)
                }
                BasicTextField(
                    value = q,
                    onValueChange = { q = it },
                    singleLine = true,
                    cursorBrush = SolidColor(p.accent),
                    textStyle = TextStyle(fontSize = 12.5f.sp, color = p.text),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.width(8.dp))
            IconBox(if (paused) "▶" else "⏸") { paused = !paused }
            Spacer(Modifier.width(8.dp))
            // 真正清空磁盘上的日志文件（内核以 O_APPEND 追加写入，截断后仍会继续记录）
            IconBox("🗑") {
                Ui.askConfirm(
                    ConfirmRequest(
                        title = "清空日志",
                        message = "将清空 frpc.log 及已轮转的日志文件，此操作不可恢复。",
                        confirmLabel = "清空",
                        danger = true,
                        onConfirm = {
                            AppState.clearLogs()
                            Ui.toast("日志已清空 ✓")
                        },
                    )
                )
            }
        }
        Spacer(Modifier.height(9.dp))

        // 服务器筛选：默认「全部服务器」，可切到某一台只看它的日志
        Row(verticalAlignment = Alignment.CenterVertically) {
            val cur = AppState.logServer
            val curName = if (cur.isBlank()) "全部服务器"
            else ConfigStore.servers.firstOrNull { it.id == cur }?.name ?: "已删除的服务器"
            FrpChip("🖥 $curName ▾", cur.isNotBlank()) { showServerPick = true }
            Spacer(Modifier.width(8.dp))
            Text(
                if (cur.isBlank()) "合并显示所有服务器的日志" else "只显示这台服务器的日志",
                fontSize = 10.5f.sp,
                color = p.muted2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(7.dp))

        Row {
            listOf("全部", "INFO", "WARN", "ERROR").forEach { lv ->
                FrpChip(lv, level == lv) { level = lv }
                Spacer(Modifier.width(7.dp))
            }
        }
        Spacer(Modifier.height(7.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            FrpChip("精简", compact) {
                compact = !compact
                Prefs.logCompact = compact
                Ui.toast(if (compact) "已开启精简模式" else "已显示完整日志（含源码位置）")
            }
            Spacer(Modifier.width(7.dp))
            FrpChip(if (desc) "倒序" else "正序", desc) {
                desc = !desc
                Prefs.logDesc = desc
                Ui.toast(if (desc) "已切换为倒序：最新在最上" else "已切换为正序：最新在最下")
            }
            Spacer(Modifier.width(7.dp))
            FrpChip("换行", wrap) {
                wrap = !wrap
                Prefs.logWrap = wrap
                Ui.toast(if (wrap) "日志已切换为自动换行" else "日志已切换为单行显示")
            }
            Spacer(Modifier.width(7.dp))
            // 恢复默认筛选（初始状态）：只保留等级筛选「全部」，精简 / 换行 / 倒序 全部关闭
            FrpChip("↺ 默认", false) {
                compact = false; Prefs.logCompact = false
                desc = false; Prefs.logDesc = false
                wrap = false; Prefs.logWrap = false
                level = "全部"
                Ui.toast("已恢复日志默认：仅「全部」，其余全部关闭")
            }
            Spacer(Modifier.width(8.dp))
            Text(
                if (compact) "已隐藏源码位置与运行 ID" else "含源码位置 · 长按可复制",
                fontSize = 10.5f.sp,
                color = p.muted2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(9.dp))

        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(Dimens.innerRadius))
                .background(p.logBg)
                .padding(12.dp)
        ) {
            if (shown.isEmpty()) {
                Text(
                    "暂无日志 · 启动连接后这里会显示内核输出",
                    fontSize = 11.5f.sp,
                    color = p.muted2,
                )
            } else {
                // 不换行：内容宽度由最长一行撑开（再留 18dp 余量），整块一起横向滚动
                Column(
                    Modifier
                        .fillMaxHeight()
                        .verticalScroll(vScroll)
                        .then(
                            if (wrap) Modifier.fillMaxWidth() else Modifier.horizontalScroll(hScroll)
                        )
                ) {
                    shown.forEach { line ->
                        SelectionContainer {
                            Row(
                                Modifier
                                    .padding(vertical = 2.dp)
                                    .then(if (wrap) Modifier.fillMaxWidth() else Modifier)
                            ) {
                                Text(
                                    line.time,
                                    fontSize = 10.5f.sp,
                                    fontFamily = MonoFamily,
                                    color = p.logTime,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    levelLabel(line.level),
                                    fontSize = 10.5f.sp,
                                    fontFamily = MonoFamily,
                                    fontWeight = FontWeight.Bold,
                                    color = levelColor(line.level, p),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                                if (!compact && line.src.isNotEmpty()) {
                                    Spacer(Modifier.width(7.dp))
                                    Text(
                                        line.src,
                                        fontSize = 10.5f.sp,
                                        fontFamily = MonoFamily,
                                        color = p.muted2,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                                if (!compact && line.tag.isNotEmpty()) {
                                    Spacer(Modifier.width(7.dp))
                                    Text(
                                        "#" + line.tag.take(8),
                                        fontSize = 10.5f.sp,
                                        fontFamily = MonoFamily,
                                        color = p.muted2.copy(alpha = 0.85f),
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    highlightLog(withPortHint(line.msg), p),
                                    fontSize = 10.5f.sp,
                                    fontFamily = MonoFamily,
                                    color = p.logTx,
                                    maxLines = if (wrap) Int.MAX_VALUE else 1,
                                    softWrap = wrap,
                                    overflow = if (wrap) TextOverflow.Clip else TextOverflow.Visible,
                                    modifier = if (wrap) Modifier.weight(1f) else Modifier.padding(end = 18.dp),
                                )


                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "长按日志可选中并复制；时间是本机时区；文件：files/frp/logs/<服务器>/frpc.log",
            fontSize = 10.5f.sp,
            color = p.muted2,
        )
        Spacer(Modifier.height(10.dp))
    }

    if (showServerPick) {
        Dialog(onDismissRequest = { showServerPick = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(p.card)
                    .padding(16.dp)
            ) {
                Text("按服务器筛选", fontSize = 15.5f.sp, fontWeight = FontWeight.Bold, color = p.text)
                Text(
                    "默认合并显示全部服务器的日志。",
                    fontSize = 11.5f.sp,
                    color = p.muted2,
                    modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
                )
                val opts = listOf("" to "全部服务器") + AppState.serversWithLogs() +
                    ConfigStore.servers.map { it.id to it.name }
                opts.distinctBy { it.first }.forEach { (id, name) ->
                    val on = AppState.logServer == id
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(Dimens.smallRadius))
                            .background(if (on) p.accent.copy(alpha = 0.14f) else p.card2)
                            .clickable {
                                AppState.selectLogServer(id)
                                showServerPick = false
                                Ui.toast(if (id.isBlank()) "已显示全部日志" else "已筛选「$name」的日志")
                            }
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            name,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.text,
                            modifier = Modifier.weight(1f),
                        )
                        if (on) Text("✓", fontSize = 14.sp, color = p.accent)
                    }
                }
            }
        }
    }
}


/** 精简模式的端口映射提示：代理启动成功时，补上这台代理实际映射到的远端端口/域名。 */
/** 精简模式下把「代理启动成功」补上实际映射的远端端口/域名，直接在正文里可见。 */
private fun withPortHint(msg: String): String {
    // 代理名可能是「[服务器名] [代理名] start proxy success」这种前后带前缀的行，
    // 也可能代理名里含 emoji/中文，所以不能死抠首字符，统一取「start proxy success」前最近的一个 [xxx]。
    val name = PORT_RE.find(msg)?.groupValues?.get(1) ?: return msg
    val cfg = ConfigStore.proxies.firstOrNull { it.name == name } ?: return msg
    val local = cfg.localPort
    val remote = cfg.remotePort
    val label = when {
        // TCP/UDP 等走端口映射的类型
        remote > 0 && cfg.customDomains.isBlank() -> {
            val l = if (local > 0) local.toString() else "?"
            "Port「$l → $remote」"
        }
        // HTTP/HTTPS/TCPMUX 等走域名的类型
        cfg.customDomains.isNotBlank() -> {
            val d = cfg.customDomains.split(",").first().trim()
            if (local > 0) "Domain「$d」 Port「$local」" else "Domain「$d」"
        }
        cfg.subdomain.isNotBlank() -> {
            val d = "${cfg.subdomain}.frps"
            if (local > 0) "Domain「$d」 Port「$local」" else "Domain「$d」"
        }
        // STCP/XTCP/SUDP：对端靠 serverName 访问
        cfg.type == "stcp" || cfg.type == "xtcp" || cfg.type == "sudp" ->
            if (local > 0) "Port「$local」 ServerName「${cfg.name}」" else "ServerName「${cfg.name}」"
        local > 0 -> "Port「$local」"
        else -> return msg
    }
    return "$msg   $label"
}
private val PORT_RE = Regex("""\[([^\[\]]+)\][^\[\]]*?start proxy success""")

private fun levelLabel(lv: String): String = when (lv) {
    "I" -> "INFO"
    "W" -> "WARN"
    "E" -> "ERROR"
    "D" -> "DBUG"
    else -> lv
}

private fun levelColor(lv: String, p: FrpPalette): androidx.compose.ui.graphics.Color = when (lv) {
    "W" -> p.lvWarn
    "E" -> p.lvErr
    "D" -> p.lvDbg
    else -> p.lvInfo
}

/** 关键信息着色：地址/端口、成败关键字、代理名，便于一眼定位。 */
private val HILITE = Regex(
    // 地址与端口
    """\b\d{1,3}(?:\.\d{1,3}){3}(?::\d+)?\b""" +
        """|\b(?:[a-zA-Z0-9](?:[a-zA-Z0-9-]*[a-zA-Z0-9])?\.)+[a-zA-Z]{2,}(?::\d+)?\b""" +
        // 成功 / 失败 / 重试
        """|\b(?:success|successful|succeed|succeeded|connected|online|established)\b""" +
        """|\b(?:error|errors|failed|failure|refused|rejected|timeout|timed out|denied|unreachable)\b""" +
        """|\bno such host\b|\bnot found\b|\bretry|retrying\b|\bwarn|warning\b""" +
        // 代理名 / 方括号标签
        """|\[\s*[\w.@-]+\s*\]""",
    RegexOption.IGNORE_CASE,
)

private fun highlightLog(msg: String, p: FrpPalette): AnnotatedString {
    if (msg.isEmpty()) return AnnotatedString(msg)
    return buildAnnotatedString {
        var last = 0
        for (m in HILITE.findAll(msg)) {
            if (m.range.first > last) append(msg.substring(last, m.range.first))
            val word = m.value
            val low = word.lowercase()
            val color = when {
                low.contains("success") || low.contains("succeed") || low == "connected" ||
                    low == "online" || low == "established" -> p.ok
                low.contains("error") || low.contains("fail") || low.contains("refus") ||
                    low.contains("reject") || low.contains("timeout") || low.contains("timed out") ||
                    low.contains("denied") || low.contains("unreach") ||
                    low.contains("no such host") || low.contains("not found") -> p.lvErr
                low.startsWith("retry") || low.startsWith("warn") -> p.lvWarn
                word.startsWith("[") && Regex("""^\[[0-9a-fA-F]{8,32}\]$""").matches(word) -> p.muted2.copy(alpha = 0.9f)
                word.startsWith("[") -> p.violet
                else -> p.accent
            }
            withStyle(SpanStyle(color = color, fontWeight = FontWeight.Medium)) { append(word) }
            last = m.range.last + 1
        }
        if (last < msg.length) append(msg.substring(last))
    }
}

@Composable
private fun IconBox(text: String, onClick: () -> Unit) {
    val p = LocalFrpPalette.current
    Box(
        Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(Dimens.smallRadius))
            .background(p.card2)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 14.sp, color = p.muted)
    }
}