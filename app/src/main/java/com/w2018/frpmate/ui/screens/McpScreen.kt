package com.w2018.frpmate.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.w2018.frpmate.core.Prefs
import com.w2018.frpmate.core.Sys
import com.w2018.frpmate.core.mcp.McpCallLog
import com.w2018.frpmate.core.mcp.McpHttpServer
import com.w2018.frpmate.service.McpService
import com.w2018.frpmate.ui.Ui
import com.w2018.frpmate.ui.components.DividerLine
import com.w2018.frpmate.ui.components.EmptyHint
import com.w2018.frpmate.ui.components.FieldLabel
import com.w2018.frpmate.ui.components.FrpButton
import com.w2018.frpmate.ui.components.FrpChip
import com.w2018.frpmate.ui.components.FrpInput
import com.w2018.frpmate.ui.components.FrpSwitch
import com.w2018.frpmate.ui.components.SectionTitle
import com.w2018.frpmate.ui.components.SwitchRow
import com.w2018.frpmate.ui.theme.Dimens
import com.w2018.frpmate.ui.theme.LocalFrpPalette
import com.w2018.frpmate.ui.theme.MonoFamily
import kotlin.random.Random

/** MCP 工具服务的 8 个工具说明（页面上给人看的，不是给协议用的 schema）。 */
private val TOOL_DOCS = listOf(
    "frp_list_configs" to "读取服务器列表 / 代理库，AI 先看现状再动手",
    "frp_add_config" to "新增服务器：可传原文（toml/ini/json/yaml）或结构化参数",
    "frp_update_config" to "改字段、换内核、重设启用的代理，运行中自动热重载",
    "frp_delete_config" to "删除服务器或代理，必须带 confirm:true",
    "frp_test_config" to "带完整鉴权真实登录一次 frps，或只做本地校验",
    "frp_start_server" to "启动一台或全部已激活服务器（会拉起前台服务）",
    "frp_stop_server" to "停止连接；主动停止不会被自动重连拉起",
    "frp_get_status" to "看每台服务器的连接状态、运行时长、代理在线情况",
)

@Composable
fun McpScreen(onBack: () -> Unit) {
    val p = LocalFrpPalette.current
    val ctx = LocalContext.current

    var enabled by remember { mutableStateOf(Prefs.mcpEnabled) }
    var portText by remember { mutableStateOf(Prefs.mcpPort.toString()) }
    var lan by remember { mutableStateOf(Prefs.mcpLan) }
    var token by remember { mutableStateOf(Prefs.mcpToken) }
    var showToken by remember { mutableStateOf(false) }
    var showTools by remember { mutableStateOf(false) }
    var showClient by remember { mutableStateOf(false) }
    var showKey by remember { mutableStateOf(false) }
    var showAdv by remember { mutableStateOf(false) }
    var showLog by remember { mutableStateOf(false) }
    var client by remember { mutableStateOf("claude") }
    var tick by remember { mutableStateOf(0) }

    // tick 是轮询心跳：必须在这里读它，Compose 才会订阅并在心跳后重组。
    // 之前只写 tick++、从不读取，导致开启/关闭/重启后状态卡和开关一直停在旧状态。
    val running = remember(tick) { McpHttpServer.isRunning() }
    // 监听线程是纯 JVM 线程，运行状态不是 Compose 可观察的：这里 1.5s 轮询一次刷新界面
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(1500)
            // 服务可能被其它入口（启动时自启、系统回收后重启）改变，同步一次开关意图
            if (Prefs.mcpEnabled != enabled) enabled = Prefs.mcpEnabled
            tick++
        }
    }
    val host = if (lan) (Sys.localIpv4(ctx) ?: "127.0.0.1") else "127.0.0.1"
    val url = McpHttpServer.currentUrl(host)

    fun copy(text: String, what: String) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(what, text))
        Ui.toast("已复制$what")
    }

    fun applyAndRestart() {
        Prefs.mcpPort = portText.toIntOrNull()?.takeIf { it in 1024..65535 } ?: 5678
        Prefs.mcpLan = lan
        Prefs.mcpToken = token
        if (enabled) {
            McpService.requestStart(ctx)
            Ui.toast("MCP 服务已按新设置重启")
        }
        tick++
    }

    val box = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(Dimens.innerRadius))
        .background(p.card)
        .padding(horizontal = 15.dp, vertical = 4.dp)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        // 顶栏由 AppRoot 统一提供（标题 + 返回），这里不再重复 PageHeader
        Column(
            Modifier
                .padding(horizontal = Dimens.pagePadding)
                .padding(top = 4.dp)
                .padding(bottom = 90.dp)
        ) {
            // ---------- 状态 ----------
            McpCard(
                borderColor = if (running) p.ok.copy(alpha = 0.45f) else null,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(9.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(
                                when {
                                    running -> p.ok
                                    enabled -> p.warn
                                    else -> p.muted2
                                }
                            )
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        when {
                            running -> "服务运行中"
                            enabled -> "已开启，等待服务启动"
                            else -> "服务未开启"
                        },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (running) p.ok else p.text,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        if (lan) "局域网可访问" else "仅本机",
                        fontSize = 10.5f.sp,
                        color = if (lan) p.warn else p.muted2,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        url,
                        fontSize = 12.5f.sp,
                        fontFamily = MonoFamily,
                        color = p.accent,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                    )
                    Text(
                        "复制",
                        fontSize = 11.5f.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.accent,
                        modifier = Modifier.clickable { copy(url, "连接地址") },
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "重启",
                        fontSize = 11.5f.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.accent,
                        modifier = Modifier.clickable {
                            McpService.requestStart(ctx)
                            Ui.toast("正在重启 MCP 服务")
                            tick++
                        },
                    )
                }
                if (running) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "END POINT  POST /mcp · 事件流 GET /mcp · PROTOCOL  MCP ${"2024-11-05"}",
                        fontSize = 10.sp,
                        fontFamily = MonoFamily,
                        color = p.muted2,
                    )
                }
                if (!running && enabled && McpHttpServer.lastError.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        McpHttpServer.lastError,
                        fontSize = 10.5f.sp,
                        color = p.err,
                        lineHeight = 15.sp,
                    )
                }
                Spacer(Modifier.height(12.dp))
                DividerLine()
                SwitchRow("启用 MCP 工具服务", "关闭时不监听任何端口，AI 客户端无法访问") {
                    FrpSwitch(enabled) { want ->
                        enabled = want
                        Prefs.mcpEnabled = want
                        if (want) {
                            if (token.isBlank()) {
                                token = randomToken()
                                Prefs.mcpToken = token
                            }
                            McpService.requestStart(ctx)
                            Ui.toast("已开启 MCP 服务")
                        } else {
                            McpService.requestStop(ctx)
                            Ui.toast("已关闭 MCP 服务")
                        }
                        tick++
                    }
                }
            }

            // ---------- 工具 ----------
            SectionTitle("可用工具 · 8")
            McpCard {
                Box(Modifier.fillMaxWidth().clickable { showTools = !showTools }) {
                    SwitchRow("工具清单", if (showTools) "收起" else "点开看每个工具能做什么") {
                        Text(if (showTools) "⌃" else "›", fontSize = 15.sp, color = p.muted2)
                    }
                }
                if (showTools) {
                    Spacer(Modifier.height(6.dp))
                    TOOL_DOCS.forEachIndexed { i, (name, desc) ->
                        if (i > 0) Spacer(Modifier.height(10.dp))
                        Column {
                            Text(name, fontSize = 12.sp, fontFamily = MonoFamily, fontWeight = FontWeight.Bold, color = p.accent)
                            Spacer(Modifier.height(2.dp))
                            Text(desc, fontSize = 11.5f.sp, color = p.muted, lineHeight = 16.sp)
                        }
                    }
                }
            }

            // ---------- 使用方法 ----------
            FoldCard(
                title = "接入 AI 客户端",
                summary = "Claude Code / 通用 JSON 两种接入写法",
                open = showClient,
                onToggle = { showClient = !showClient },
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FrpChip("Claude Code", client == "claude", Modifier.weight(1f)) { client = "claude" }
                    FrpChip("通用 JSON", client == "json", Modifier.weight(1f)) { client = "json" }
                }
                Spacer(Modifier.height(12.dp))
                val snippet = if (client == "claude") {
                    "claude mcp add --transport http frpmate \\\n" +
                        "  $url \\\n" +
                        "  --header \"Authorization: Bearer ${token.ifBlank { "<密钥>" }}\""
                } else {
                    "{\n" +
                        "  \"mcpServers\": {\n" +
                        "    \"frpmate\": {\n" +
                        "      \"type\": \"http\",\n" +
                        "      \"url\": \"$url\",\n" +
                        "      \"headers\": {\n" +
                        "        \"Authorization\": \"Bearer ${token.ifBlank { "<密钥>" }}\"\n" +
                        "      }\n" +
                        "    }\n" +
                        "  }\n" +
                        "}"
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Dimens.smallRadius))
                        .background(if (p.isDark) p.card2 else p.card2)
                        .padding(12.dp)
                ) {
                    Text(snippet, fontSize = 11.sp, fontFamily = MonoFamily, color = p.text, lineHeight = 16.sp)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FrpButton("复制配置", onClick = { copy(snippet, "接入配置") }, modifier = Modifier.weight(1f), small = true)
                    FrpButton("复制地址", onClick = { copy(url, "连接地址") }, modifier = Modifier.weight(1f), primary = false, small = true)
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    if (lan) "已在局域网暴露：同一 Wi-Fi 下的电脑用 http://${Sys.localIpv4(ctx) ?: "本机IP"}:${McpHttpServer.port}/mcp"
                    else "默认只监听 127.0.0.1。要让局域网里的电脑连接，打开下面的「允许局域网访问」。",
                    fontSize = 11.sp,
                    color = p.muted2,
                    lineHeight = 16.sp,
                )
            }

            // ---------- 密钥 ----------
            FoldCard(
                title = "访问密钥",
                summary = if (token.isBlank()) "未设置（当前不校验）" else "Bearer 密钥 · 已设置",
                open = showKey,
                onToggle = { showKey = !showKey },
            ) {
                FieldLabel("Bearer 密钥 mcpToken", "客户端需在 Authorization 头里带上它；留空则不校验")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        FrpInput(
                            token,
                            { token = it },
                            placeholder = "点击右侧随机生成",
                            password = !showToken,
                            keyboardType = KeyboardType.Text,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (showToken) "隐藏" else "显示",
                        fontSize = 11.5f.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.accent,
                        modifier = Modifier.clickable { showToken = !showToken },
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FrpButton("随机生成", onClick = {
                        token = randomToken()
                        showToken = true
                        applyAndRestart()
                    }, modifier = Modifier.weight(1f), small = true)
                    FrpButton("复制密钥", onClick = { copy(token, "密钥") }, modifier = Modifier.weight(1f), primary = false, small = true)
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "密钥只存在本机设置里，不会上传。修改后点下方「应用并重启服务」生效。",
                    fontSize = 11.sp,
                    color = p.muted2,
                )
            }

            // ---------- 高级 ----------
            FoldCard(
                title = "高级",
                summary = "端口 ${Prefs.mcpPort} · ${if (lan) "局域网可访问" else "仅本机"}",
                open = showAdv,
                onToggle = { showAdv = !showAdv },
            ) {
                FieldLabel("监听端口 mcpPort", "默认 5678；端口被占用会提示失败，不会偷偷换端口")
                FrpInput(portText, { portText = it.filter { c -> c.isDigit() }.take(5) }, keyboardType = KeyboardType.Number)
                Spacer(Modifier.height(12.dp))
                SwitchRow("允许局域网访问", "关闭时只绑 127.0.0.1，同网段电脑无法连接") {
                    FrpSwitch(lan) { want ->
                        lan = want
                        Ui.toast(if (want) "开启后同 Wi-Fi 的电脑可连接" else "已限制为仅本机")
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (lan) "当前地址：http://${Sys.localIpv4(ctx) ?: "获取失败"}:${portText}/mcp"
                    else "当前地址：http://127.0.0.1:${portText}/mcp",
                    fontSize = 11.sp,
                    fontFamily = MonoFamily,
                    color = p.muted2,
                )
                Spacer(Modifier.height(14.dp))
                FrpButton("应用并重启服务", onClick = { applyAndRestart() })
            }

            // ---------- 调用日志 ----------
            FoldCard(
                title = "最近调用日志 · ${McpCallLog.entries.size}",
                summary = if (McpCallLog.entries.isEmpty()) "还没有客户端调用过" else "共 ${McpCallLog.entries.size} 条记录",
                open = showLog,
                onToggle = { showLog = !showLog },
            ) {
                val entries = McpCallLog.entries
                if (entries.isEmpty()) {
                    EmptyHint("还没有 AI 客户端调用过工具")
                } else {
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "共 ${entries.size} 条（最多保留 200 条）",
                            fontSize = 11.sp,
                            color = p.muted2,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "清空",
                            fontSize = 11.5f.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.err,
                            modifier = Modifier.clickable {
                                Ui.askConfirm(
                                    com.w2018.frpmate.ui.ConfirmRequest(
                                        title = "清空调用日志",
                                        message = "只清空页面上这份记录，不影响任何配置。",
                                        danger = true,
                                        onConfirm = { McpCallLog.clear(); tick++ },
                                    )
                                )
                            },
                        )
                    }
                    entries.take(30).forEachIndexed { i, e ->
                        if (i > 0) Spacer(Modifier.height(9.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                            Text(
                                e.time,
                                fontSize = 10.5f.sp,
                                fontFamily = MonoFamily,
                                color = p.muted2,
                                modifier = Modifier.padding(top = 1.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        if (e.ok) "✓" else "✕",
                                        fontSize = 10.5f.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (e.ok) p.ok else p.err,
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        e.tool,
                                        fontSize = 11.sp,
                                        fontFamily = MonoFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = if (e.ok) p.text else p.err,
                                        maxLines = 1,
                                    )
                                }
                                Text(e.summary, fontSize = 10.5f.sp, color = p.muted2, lineHeight = 15.sp, maxLines = 3)
                            }
                        }
                    }
                    if (entries.size > 30) {
                        Spacer(Modifier.height(8.dp))
                        Text("只显示最近 30 条", fontSize = 10.5f.sp, color = p.muted2)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "MCP 是 AI 客户端（Claude Code、Cursor 等）调用外部工具的协议。开启后 AI 可以直接帮你加服务器、改参数、测连通性。" +
                    "只在本机监听时，局域网外无法访问；不要在不可信网络上开启局域网访问。",
                fontSize = 11.sp,
                color = p.muted2,
                lineHeight = 16.sp,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "当前状态：${if (running) "监听 ${McpHttpServer.port}（${if (lan) "局域网" else "仅本机"}）" else "未监听"}",
                fontSize = 10.5f.sp,
                fontFamily = MonoFamily,
                color = p.muted2,
            )
        }
    }
}

/** 可折叠的卡片：默认收起，点标题行展开（MCP 页所有能折叠的块都默认折叠）。 */
@Composable
private fun FoldCard(
    title: String,
    summary: String,
    open: Boolean,
    onToggle: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val p = LocalFrpPalette.current
    SectionTitle(title)
    McpCard {
        Box(Modifier.fillMaxWidth().clickable { onToggle() }) {
            SwitchRow(title, if (open) "收起" else summary) {
                Text(if (open) "⌃" else "›", fontSize = 15.sp, color = p.muted2)
            }
        }
        if (open) {
            Spacer(Modifier.height(10.dp))
            Column(Modifier.fillMaxWidth(), content = content)
        }
    }
}

/** 卡片容器：FrpCard 内部是 Box（叠放），这里统一套一层 Column，避免多段内容重叠。 */
@Composable
private fun McpCard(
    borderColor: androidx.compose.ui.graphics.Color? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    com.w2018.frpmate.ui.components.FrpCard(borderColor = borderColor) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}

/** 生成 32 位十六进制随机密钥。 */
private fun randomToken(): String {
    val chars = "0123456789abcdef"
    return (1..32).map { chars[Random.nextInt(chars.length)] }.joinToString("")
}