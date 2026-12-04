package com.w2018.frpmate.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.platform.LocalContext
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.w2018.frpmate.core.Kernel
import com.w2018.frpmate.core.Kernels
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.w2018.frpmate.core.AppState
import com.w2018.frpmate.core.ConfigStore
import com.w2018.frpmate.ui.ConfirmRequest
import com.w2018.frpmate.ui.Ui
import com.w2018.frpmate.ui.components.FieldLabel
import com.w2018.frpmate.ui.components.FrpButton
import com.w2018.frpmate.ui.components.FrpCard
import com.w2018.frpmate.ui.components.FrpChip
import com.w2018.frpmate.ui.components.FrpInput
import com.w2018.frpmate.ui.components.FrpSeg
import com.w2018.frpmate.ui.components.FrpSwitch
import com.w2018.frpmate.ui.components.FrpTextArea
import com.w2018.frpmate.ui.components.SwitchRow
import com.w2018.frpmate.ui.theme.Dimens
import com.w2018.frpmate.ui.theme.LocalFrpPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

// 内核选项：直接来自 Kernel 枚举，只列出实际打进 APK 的内核
private fun kernelLabel(k: Kernel): String = "${k.id}（${k.note}）"

@Composable
fun ConfigEditScreen(
    onBack: () -> Unit,
    onProxies: () -> Unit,
    onRaw: () -> Unit,
    target: com.w2018.frpmate.core.ServerCfg? = null,
    isNew: Boolean = false,
) {
    val p = LocalFrpPalette.current
    val ctx = LocalContext.current
    val s = target ?: ConfigStore.active() ?: return
    @Suppress("UNUSED_VARIABLE") val cfgRev = ConfigStore.rev
    val isDraft = isNew
    var tab by remember { mutableStateOf("基础") }
    var showKernel by remember { mutableStateOf(false) }
    var kernelVer by remember { mutableStateOf(s.kernelVersion) }
    val scope = rememberCoroutineScope()
    var testing by remember { mutableStateOf(false) }
    var speedResult by remember { mutableStateOf<com.w2018.frpmate.core.SpeedResult?>(null) }
    var importReport by remember { mutableStateOf<com.w2018.frpmate.core.ImportReport?>(null) }
    var editOpen by remember { mutableStateOf(false) }
    var editText by remember { mutableStateOf("") }

    var name by remember { mutableStateOf(s.name) }
    var addr by remember { mutableStateOf(s.serverAddr) }
    var port by remember { mutableStateOf(s.serverPort.toString()) }
    var user by remember { mutableStateOf(s.user) }
    var clientId by remember { mutableStateOf(s.clientId) }
    var stun by remember { mutableStateOf(s.natHoleStunServer) }
    var protocol by remember { mutableStateOf(s.protocol) }
    var pool by remember { mutableStateOf(s.poolCount.toString()) }
    var dialTimeout by remember { mutableStateOf(s.dialTimeout.toString()) }
    var heartbeat by remember { mutableStateOf(s.heartbeat.toString()) }
    var tlsName by remember { mutableStateOf(s.tlsServerName) }
    var proxyUrl by remember { mutableStateOf(s.proxyUrl) }
    var auth by remember { mutableStateOf(s.authMethod) }
    var token by remember { mutableStateOf(s.token) }
    var scopes by remember { mutableStateOf(s.additionalScopes) }
    // OIDC 五项：内核校验时缺任何一项都会报 auth.oidc.xxx is required
    var oidcId by remember { mutableStateOf(s.oidcClientID) }
    var oidcSecret by remember { mutableStateOf(s.oidcClientSecret) }
    var oidcUrl by remember { mutableStateOf(s.oidcTokenEndpointURL) }
    var oidcAud by remember { mutableStateOf(s.oidcAudience) }
    var oidcScope by remember { mutableStateOf(s.oidcScope) }
    var oidcExtra by remember { mutableStateOf(s.oidcExtraParams) }
    var udp by remember { mutableStateOf(s.udpPacketSize.toString()) }
    var includes by remember { mutableStateOf(s.includes) }
    var dnsServer by remember { mutableStateOf(s.dnsServer) }
    var logTo by remember { mutableStateOf(s.logTo) }
    var logMaxDays by remember { mutableStateOf(s.logMaxDays.toString()) }
    var logNoColor by remember { mutableStateOf(s.logDisableColor) }
    var webAddr by remember { mutableStateOf(s.webAddr) }
    var webPort by remember { mutableStateOf(if (s.webPort > 0) s.webPort.toString() else "") }
    var webUser by remember { mutableStateOf(s.webUser) }
    var webPass by remember { mutableStateOf(s.webPass) }
    var dialKeepalive by remember { mutableStateOf(s.dialKeepalive.toString()) }
    var heartbeatTimeout by remember { mutableStateOf(s.heartbeatTimeout.toString()) }
    var startList by remember { mutableStateOf(s.start) }
    var customParams by remember { mutableStateOf(s.customParams) }
    // 开关类字段单独立成 Compose 状态：ServerCfg 是普通对象，直接绑字段不会触发重组，
    // 表现就是「点了没反应，也不知道有没有生效」。
    var loginExit by remember { mutableStateOf(s.loginFailExit) }
    var muxOn by remember { mutableStateOf(s.tcpMux) }
    var tlsOn by remember { mutableStateOf(s.tlsEnable) }
    var mdRows by remember {
        mutableStateOf(
            s.metadatas.split("\n").filter { it.isNotBlank() }.map { line ->
                val idx = line.indexOf('=')
                val k = if (idx >= 0) line.substring(0, idx) else line
                val v = if (idx >= 0) line.substring(idx + 1) else ""
                mutableStateOf(k to v)
            }
        )
    }

    fun persist(): com.w2018.frpmate.core.ImportReport? {
        s.name = name.ifBlank { s.name }
        s.serverAddr = addr.trim()
        s.serverPort = port.toIntOrNull() ?: 7000
        s.user = user.trim()
        s.clientId = clientId.trim()
        s.natHoleStunServer = stun.trim()
        s.protocol = protocol
        s.poolCount = pool.toIntOrNull() ?: 1
        s.dialTimeout = dialTimeout.toIntOrNull() ?: 10
        s.heartbeat = heartbeat.toIntOrNull() ?: -1
        s.tlsServerName = tlsName.trim()
        s.proxyUrl = proxyUrl.trim()
        s.authMethod = auth
        s.token = token
        s.additionalScopes = scopes
        s.oidcClientID = oidcId
        s.oidcClientSecret = oidcSecret
        s.oidcTokenEndpointURL = oidcUrl
        s.oidcAudience = oidcAud
        s.oidcScope = oidcScope
        s.oidcExtraParams = oidcExtra
        s.udpPacketSize = udp.toIntOrNull() ?: 1500
        s.includes = includes.trim()
        s.kernelVersion = kernelVer
        s.loginFailExit = loginExit
        s.dnsServer = dnsServer.trim()
        s.logTo = logTo.trim()
        s.logMaxDays = logMaxDays.toIntOrNull() ?: 3
        s.logDisableColor = logNoColor
        s.webAddr = webAddr.trim()
        s.webPort = webPort.toIntOrNull() ?: 0
        s.webUser = webUser.trim()
        s.webPass = webPass
        s.dialKeepalive = dialKeepalive.toIntOrNull() ?: 7200
        s.heartbeatTimeout = heartbeatTimeout.toIntOrNull() ?: -1
        s.start = startList.trim()
        s.customParams = customParams
        s.tcpMux = muxOn
        s.tlsEnable = tlsOn
        s.metadatas = mdRows
            .map { "${it.value.first}=${it.value.second}" }
            .filter { it != "=" }
            .joinToString("\n")
        return if (isDraft) {
            ConfigStore.commitServer(s).also { importReport = it }
        } else {
            ConfigStore.save()
            null
        }
    }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Dimens.pagePadding)
                .padding(top = 4.dp, bottom = 12.dp)
        ) {
            FrpCard(padding = PaddingValues(13.dp)) {
                Column {
                    FieldLabel("配置名称")
                    FrpInput(name, { name = it }, mono = false)
                    Spacer(Modifier.height(12.dp))
                    FieldLabel("frp 内核（这台服务器使用）")
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(Dimens.smallRadius))
                            .background(p.card2)
                            .border(1.dp, p.line2, RoundedCornerShape(Dimens.smallRadius))
                            .clickable { showKernel = true }
                            .padding(horizontal = 12.dp, vertical = 13.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                kernelLabel(Kernel.of(kernelVer)),
                                fontSize = 14.sp,
                                color = p.text,
                                modifier = Modifier.weight(1f),
                            )
                            Text("▾", fontSize = 13.sp, color = p.muted2)
                        }
                    }
                    Text(
                        "新服务端用 v0.72.0；老服务端用 v0.53.2（支持 .ini 老配置）。",
                        fontSize = 11.sp,
                        color = p.muted2,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            // 激活态：激活的服务器各自跑一个实例，可多台同时激活
            // 草稿（新建/导入未保存）没有激活概念，保存后到列表里再激活。
            if (!isDraft) {
                FrpCard(padding = PaddingValues(15.dp)) {
                    val activeNow = s.enabled
                    SwitchRow(
                        "激活这台服务器",
                        if (activeNow) "已激活 · 回到首页点启动才会连接" else "激活后不会自动连接，需在首页点启动",
                    ) {
                        FrpSwitch(activeNow) { on ->
                            s.enabled = on
                            ConfigStore.save()
                            if (on) {
                                Ui.toast("已激活「${s.name}」，回首页点启动连接")
                            } else {
                                Ui.toast("已停用「${s.name}」")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            } else {
                FrpCard(padding = PaddingValues(13.dp)) {
                    Text(
                        "保存后，这台服务器会出现在「服务器」列表里，再在列表中激活使用。",
                        fontSize = 11.5f.sp,
                        color = p.muted2,
                    )
                }
                Spacer(Modifier.height(10.dp))
            }
            FrpSeg(listOf("基础", "传输", "鉴权", "高级"), tab) { tab = it }

            when (tab) {
                "基础" -> {
                    FrpCard(padding = PaddingValues(15.dp)) {
                        Column {
                            FieldLabel("服务器地址 serverAddr")
                            FrpInput(addr, { addr = it }, placeholder = "frps.example.com")
                            Spacer(Modifier.height(11.dp))
                            FieldLabel("服务器端口 serverPort")
                            FrpInput(port, { port = it }, keyboardType = KeyboardType.Number)
                            Spacer(Modifier.height(10.dp))
                            // 网络测速：经 frps 公网回环测「延时 + 上下行」，替换原「检测连接」
                            FrpButton(
                                if (testing) "测速中…（延时 / 上下行，约 10–20 秒）" else "📶 网络测速",
                                onClick = {
                                    val host = addr.trim()
                                    val pnum = port.toIntOrNull() ?: 0
                                    if (host.isBlank()) {
                                        Ui.toast("请先填写服务器地址")
                                    } else if (pnum !in 1..65535) {
                                        Ui.toast("端口无效（1-65535）")
                                    } else if (!testing) {
                                        testing = true
                                        speedResult = null
                                        s.serverAddr = host
                                        s.serverPort = pnum
                                        persist()
                                        scope.launch {
                                            val r = com.w2018.frpmate.core.SpeedTest.run(ctx, s)
                                            testing = false
                                            speedResult = r
                                            if (!r.ok) Ui.toast(r.error ?: "测速失败")
                                        }
                                    }
                                },
                                primary = false,
                            )
                            speedResult?.let { r ->
                                if (!r.ok) {
                                    val lat = if (r.latencyMs >= 0) "（平均延时 ${r.latencyMs} ms）" else ""
                                    Text(
                                        "✕ " + (r.error ?: "测速失败") + lat,
                                        fontSize = 11.sp,
                                        color = p.err,
                                        modifier = Modifier.padding(top = 7.dp),
                                    )
                                } else {
                                    val rateColor = { bps: Double ->
                                        when {
                                            bps <= 0 -> p.err
                                            bps >= 2 * 1024 * 1024 -> p.ok
                                            bps >= 500 * 1024 -> p.warn
                                            else -> p.err
                                        }
                                    }
                                    val latColor = when {
                                        r.latencyMs <= 60 -> p.ok
                                        r.latencyMs <= 150 -> p.warn
                                        else -> p.err
                                    }
                                    Column(Modifier.padding(top = 7.dp)) {
                                        Text(
                                            "✓ 平均延时 ${r.latencyMs} ms · ${r.host}:${s.serverPort}",
                                            fontSize = 11.sp,
                                            color = latColor,
                                        )
                                        Row {
                                            Text("下载 ", fontSize = 11.sp, color = p.muted2)
                                            Text(
                                                com.w2018.frpmate.core.SpeedTest.rateText(r.downBps),
                                                fontSize = 11.sp,
                                                color = rateColor(r.downBps),
                                            )
                                            Spacer(Modifier.width(16.dp))
                                            Text("上传 ", fontSize = 11.sp, color = p.muted2)
                                            Text(
                                                com.w2018.frpmate.core.SpeedTest.rateText(r.upBps),
                                                fontSize = 11.sp,
                                                color = rateColor(r.upBps),
                                            )
                                        }
                                        Text(
                                            "经 frps 公网回环测速 · 代理 ${r.proxyName} → ${r.host}:${r.remotePort}",
                                            fontSize = 10.sp,
                                            color = p.muted2,
                                        )
                                    }
                                }
                            }
                            Text(
                                "网络测速：挑一个 tcp 代理（本地端口空闲），临时在本地起测速服务，经 frps 公网回环下载 / 上传 1MB 测延时与上下行；需该代理能在 frps 上 start proxy success，测完自动关闭临时服务。",
                                fontSize = 10.5f.sp,
                                color = p.muted2,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                            Spacer(Modifier.height(11.dp))
                            FieldLabel("用户前缀 user（可选）")
                            FrpInput(user, { user = it }, placeholder = "代理名将变为 user.proxyName")
                            Spacer(Modifier.height(11.dp))
                            FieldLabel("客户端 ID clientID（可选）")
                            FrpInput(clientId, { clientId = it }, placeholder = "唯一标识，默认自动生成")
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    FrpCard(padding = PaddingValues(15.dp)) {
                        Column {
                            SwitchRow("登录失败即退出", "loginFailExit · 关闭则持续重连") {
                                FrpSwitch(loginExit) { loginExit = it }
                            }
                            Spacer(Modifier.height(10.dp))
                            FieldLabel("STUN 服务器 natHoleStunServer")
                            FrpInput(stun, { stun = it })
                        }
                    }
                }

                "传输" -> {
                    FrpCard(padding = PaddingValues(15.dp)) {
                        Column {
                            FieldLabel("通信协议 protocol")
                            Row {
                                listOf("tcp", "kcp", "quic", "websocket", "wss").forEach { pt ->
                                    FrpChip(pt, protocol == pt) { protocol = pt }
                                    Spacer(Modifier.padding(start = 7.dp))
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            SwitchRow("TCP 多路复用 tcpMux", "须与服务端一致；关闭后才能用连接池") {
                                FrpSwitch(muxOn) {
                                    val prevAuto = if (muxOn) -1 else 30
                                    muxOn = it
                                    // 心跳还停在旧模式默认值时跟着切换，避免留下无意义的值
                                    if (heartbeat.toIntOrNull() == prevAuto) {
                                        heartbeat = (if (it) -1 else 30).toString()
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            FieldLabel("连接池大小 poolCount", "仅 tcpMux 关闭时生效")
                            FrpInput(pool, { pool = it }, keyboardType = KeyboardType.Number)
                            Spacer(Modifier.height(11.dp))
                            FieldLabel("连接超时 dialServerTimeout（秒）")
                            FrpInput(dialTimeout, { dialTimeout = it }, keyboardType = KeyboardType.Number)
                            Spacer(Modifier.height(11.dp))
                            FieldLabel("心跳间隔 heartbeatInterval（秒）", "tcpMux 开时 -1 = 交给底层心跳；关时默认 30")
                            FrpInput(heartbeat, { heartbeat = it }, keyboardType = KeyboardType.Number)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    FrpCard(padding = PaddingValues(15.dp)) {
                        Column {
                            SwitchRow("启用 TLS", "transport.tls.enable · v0.50+ 默认开启") {
                                FrpSwitch(tlsOn) { tlsOn = it }
                            }
                            Spacer(Modifier.height(8.dp))
                            FieldLabel("TLS Server Name（可选）")
                            FrpInput(tlsName, { tlsName = it }, placeholder = "example.com")
                            Spacer(Modifier.height(11.dp))
                            FieldLabel("代理地址 proxyURL（可选）")
                            FrpInput(proxyUrl, { proxyUrl = it }, placeholder = "socks5://host:1080")
                        }
                    }
                }

                "鉴权" -> {
                    FrpCard(padding = PaddingValues(15.dp)) {
                        Column {
                            FieldLabel("鉴权方式 method")
                            Row {
                                FrpChip("token", auth == "token") { auth = "token" }
                                Spacer(Modifier.padding(start = 8.dp))
                                FrpChip("oidc", auth == "oidc") { auth = "oidc" }
                            }
                            Spacer(Modifier.height(12.dp))
                            FieldLabel("Token", "需与服务端 frps 的 token 一致")
                            FrpInput(token, { token = it }, password = true, placeholder = "未设置")
                        }
                    }
                    if (auth == "oidc") {
                        Spacer(Modifier.height(10.dp))
                        FrpCard(padding = PaddingValues(15.dp)) {
                            Column {
                                FieldLabel("OIDC 客户端 ID oidc.clientID", "必填，通常与服务端要求的用户名一致")
                                FrpInput(oidcId, { oidcId = it }, placeholder = "frp2026")
                                Spacer(Modifier.height(11.dp))
                                FieldLabel("OIDC 客户端密钥 oidc.clientSecret")
                                FrpInput(oidcSecret, { oidcSecret = it }, password = true, placeholder = "控制台查看 / 重置")
                                Spacer(Modifier.height(11.dp))
                                FieldLabel("令牌端点 oidc.tokenEndpointURL", "必填，如 https://example.com/oidc/token")
                                FrpInput(oidcUrl, { oidcUrl = it }, placeholder = "https://...")
                                Spacer(Modifier.height(11.dp))
                                FieldLabel("受众 audience", "选填，服务端未要求可留空")
                                FrpInput(oidcAud, { oidcAud = it }, placeholder = "example.net")
                                Spacer(Modifier.height(11.dp))
                                FieldLabel("授权范围 scope")
                                FrpInput(oidcScope, { oidcScope = it }, placeholder = "openid profile")
                                Spacer(Modifier.height(11.dp))
                                FieldLabel(
                                    "附加端点参数 oidc.additionalEndpointParams",
                                    "每行 key=value，例如 client_type=official",
                                )
                                FrpInput(
                                    oidcExtra, { oidcExtra = it },
                                    placeholder = "client_type=official",
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    FrpCard(padding = PaddingValues(15.dp)) {
                        Column {
                            FieldLabel("附加鉴权范围 additionalScopes")
                            Text(
                                "客户端默认不上报；填 HeartBeats/NewWorkConns 会以伴随连接携带 token 上报",
                                fontSize = 11.sp,
                                color = p.muted2,
                            )
                            Spacer(Modifier.height(8.dp))
                            FrpInput(scopes, { scopes = it }, placeholder = "HeartBeats,NewWorkConns")
                        }
                    }
                }

                else -> {
                    FrpCard(padding = PaddingValues(15.dp)) {
                        Column {
                            FieldLabel("UDP 包大小 udpPacketSize")
                            FrpInput(udp, { udp = it }, keyboardType = KeyboardType.Number)
                            Spacer(Modifier.height(11.dp))
                            FieldLabel("包含配置文件 includes", "相对 files/frp/ 的路径，多个用逗号分隔")
                            FrpInput(includes, { includes = it }, placeholder = "extra.toml 或 ./confd/*.toml")
                            if (Kernel.of(s.kernelVersion).legacy && includes.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "旧内核 v0.53.2 不支持 includes，这一项会被忽略；需要包含文件请切到 v0.72.0",
                                    fontSize = 11.sp,
                                    color = p.warn,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    FrpCard(padding = PaddingValues(15.dp)) {
                        Column {
                            FieldLabel("DNS 服务器 dnsServer", "强制使用指定 DNS，留空用系统 DNS")
                            FrpInput(dnsServer, { dnsServer = it }, placeholder = "8.8.8.8:53")
                            Spacer(Modifier.height(11.dp))
                            FieldLabel("日志 log.to", "console 或文件路径，留空=默认")
                            FrpInput(logTo, { logTo = it })
                            Spacer(Modifier.height(11.dp))
                            Column(Modifier.fillMaxWidth()) {
                                FieldLabel("日志天数 log.maxDays")
                                FrpInput(logMaxDays, { logMaxDays = it }, keyboardType = KeyboardType.Number)
                            }
                            Spacer(Modifier.height(11.dp))
                            Column(Modifier.fillMaxWidth()) {
                                FieldLabel("心跳超时 heartbeatTimeout", "-1=默认")
                                FrpInput(heartbeatTimeout, { heartbeatTimeout = it }, keyboardType = KeyboardType.Number)
                            }
                            Spacer(Modifier.height(11.dp))
                            Column(Modifier.fillMaxWidth()) {
                                FieldLabel("连接保活 dialServerKeepalive", "秒")
                                FrpInput(dialKeepalive, { dialKeepalive = it }, keyboardType = KeyboardType.Number)
                            }
                            Spacer(Modifier.height(11.dp))
                            Column(Modifier.fillMaxWidth()) {
                                FieldLabel("启用的代理 start", "白名单，逗号分隔，空=全部")
                                FrpInput(startList, { startList = it })
                            }
                            Spacer(Modifier.height(11.dp))
                            FieldLabel("客户端 Admin 端口 webServer.port", "0=关闭")
                            FrpInput(webPort, { webPort = it }, keyboardType = KeyboardType.Number)
                            if ((webPort.toIntOrNull() ?: 0) > 0) {
                                Spacer(Modifier.height(9.dp))
                                FieldLabel("Admin 地址 webServer.addr")
                                FrpInput(webAddr, { webAddr = it }, placeholder = "127.0.0.1")
                                Spacer(Modifier.height(9.dp))
                                Column(Modifier.fillMaxWidth()) {
                                    FieldLabel("Admin 用户")
                                    FrpInput(webUser, { webUser = it })
                                }
                                Spacer(Modifier.height(9.dp))
                                Column(Modifier.fillMaxWidth()) {
                                    FieldLabel("Admin 密码")
                                    FrpInput(webPass, { webPass = it })
                                }
                            }
                            Spacer(Modifier.height(11.dp))
                            SwitchRow(
                                "日志禁用颜色 log.disablePrintColor",
                                "console 输出不带 ANSI 颜色",
                            ) {
                                FrpSwitch(logNoColor) { logNoColor = it }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    FrpCard(padding = PaddingValues(15.dp)) {
                        Column {
                            FieldLabel("自定义参数（每行 key.路径 = 值）", "表单未覆盖的字段，按 TOML 点分路径合并写入")
                            FrpTextArea(customParams, { customParams = it }, minHeight = 140.dp, placeholder = "transport.wireProtocol = \"v2\"")
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    FrpCard(padding = PaddingValues(15.dp)) {
                        Column {
                            Row(
                                Modifier.fillMaxWidth().padding(bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "元数据 metadatas",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = p.text,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    "＋ 添加",
                                    fontSize = 11.5.sp,
                                    color = p.accent,
                                    modifier = Modifier.clickable { mdRows = mdRows + mutableStateOf("" to "") },
                                )
                            }
                            mdRows.forEachIndexed { i, kv ->
                                Row(
                                    Modifier.fillMaxWidth().padding(bottom = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    FrpInput(kv.value.first, {
                                        kv.value = it to kv.value.second
                                    }, mono = true, placeholder = "key", modifier = Modifier.weight(1f))
                                    Spacer(Modifier.padding(start = 7.dp))
                                    FrpInput(kv.value.second, {
                                        kv.value = kv.value.first to it
                                    }, mono = true, placeholder = "value", modifier = Modifier.weight(1f))
                                    Spacer(Modifier.padding(start = 7.dp))
                                    Text(
                                        "✕",
                                        fontSize = 12.sp,
                                        color = p.muted2,
                                        modifier = Modifier.clickable { mdRows = mdRows.filterIndexed { j, _ -> j != i } },
                                    )
                                }
                            }
                            if (mdRows.isEmpty()) {
                                Text("暂无元数据，点「＋ 添加」新增一行", fontSize = 11.sp, color = p.muted2)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            // 代理分配：从全局代理库里勾选这台服务器要用的代理（一条代理可被多台服务器共用）
            Row(
                Modifier.fillMaxWidth().padding(bottom = 10.dp, start = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "这台服务器启用的代理 · ${ConfigStore.proxiesFor(s).size}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.2.sp,
                    color = p.muted2,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "管理 ›",
                    fontSize = 12.sp,
                    color = p.accent,
                    modifier = Modifier.clickable { onProxies() },
                )
            }
            val usable = ConfigStore.proxies.filter { it.enabled }
            val stopped = ConfigStore.proxies.size - usable.size
            FrpCard(padding = PaddingValues(horizontal = 15.dp, vertical = 4.dp)) {
                Column {
                    if (usable.isEmpty()) {
                        Text(
                            if (ConfigStore.proxies.isEmpty()) "代理库是空的，先到「代理」页添加或从模板创建"
                            else "代理库里的代理都已停用，到「代理」页启用后再勾选",
                            fontSize = 12.sp,
                            color = p.muted2,
                            modifier = Modifier.padding(vertical = 14.dp),
                        )
                    }
                    usable.forEachIndexed { idx, px ->
                        var on by remember(px.id, s.id) { mutableStateOf(s.proxyIds.contains(px.id)) }
                        if (idx > 0) {
                            HorizontalDivider(color = p.line2.copy(alpha = 0.6f), thickness = 1.dp)
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        px.name,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = p.text,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(px.type, fontSize = 10.5.sp, color = p.muted2)
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    targetText(px),
                                    fontSize = 11.sp,
                                    color = p.muted2,
                                    maxLines = 1,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            FrpSwitch(on) { v ->
                                on = v
                                if (v) {
                                    if (!s.proxyIds.contains(px.id)) s.proxyIds += px.id
                                } else {
                                    s.proxyIds.removeAll { it == px.id }
                                }
                                ConfigStore.save()
                                // 本服务器正在运行时立即热重载，勾掉就等于把这条代理从配置里去掉
                                if (AppState.isRunning(s.id)) {
                                    val ok = AppState.reloadServers(listOf(s.id))
                                    if (!ok) Ui.toast("已保存，热重载失败（重启该服务器后生效）")
                                }
                            }
                        }
                    }
                    if (stopped > 0) {
                        Text(
                            "另有 $stopped 个代理在代理库中停用，不在本服务器配置里",
                            fontSize = 11.sp,
                            color = p.warn,
                            modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            FrpButton(
                "📋 导出完整配置到剪贴板",
                onClick = {
                    persist()
                    val text = ConfigStore.toToml(s)
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("frpc-${s.name}", text))
                    Ui.toast("已复制 ${text.lines().size} 行配置（含 ${ConfigStore.proxiesFor(s).size} 个代理）")
                },
                primary = false,
            )

            Spacer(Modifier.height(10.dp))
            FrpButton(
                "✎ 编辑文本配置",
                onClick = {
                    persist()
                    editText = ConfigStore.toToml(s)
                    editOpen = true
                },
                primary = false,
            )

            Spacer(Modifier.height(10.dp))
            if (!isDraft) {
                FrpButton(
                    "删除此配置",
                    onClick = {
                        Ui.askConfirm(
                            ConfirmRequest(
                                title = "删除配置",
                                message = "「${s.name}」将被删除（代理仍在代理库中，可给其它服务器继续用），无法恢复。",
                                confirmLabel = "删除",
                                danger = true,
                                onConfirm = {
                                    ConfigStore.removeServer(s.id)
                                    Ui.toast("已删除「${s.name}」")
                                    onBack()
                                },
                            )
                        )
                    },
                    primary = false,
                    danger = true,
                )
            }
        }

        // 吸底操作条（对应原型 position:sticky bottom:0）
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Dimens.pagePadding)
                .padding(top = 8.dp, bottom = 12.dp)
        ) {
            FrpButton(
                "保存",
                onClick = {
                    val rep = persist()
                    if (rep != null && rep.failures.isNotEmpty()) {
                        // 有失败代理：留在本页弹「导入结果」清单，用户关掉后再返回
                    } else {
                        Ui.toast(
                            if (rep != null) "导入完成：成功 ${rep.success} 个代理" else "已保存配置"
                        )
                        onBack()
                    }
                },
                modifier = Modifier.weight(1f),
            )
        }
    }

    // 内核选择弹窗（每台服务器独立选择，切换后立即保存）
    if (showKernel) {
        Dialog(onDismissRequest = { showKernel = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(p.card)
                    .padding(16.dp)
            ) {
                Text("选择内核版本", fontSize = 15.5f.sp, fontWeight = FontWeight.Bold, color = p.text)
                Text(
                    "内核只影响这台服务器；点「保存」后生效，重新连接时使用。\n" +
                        "只列出设置里已启用的内核（已关闭的内核不会加载）。",
                    fontSize = 11.5f.sp,
                    color = p.muted2,
                    modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
                )
                if (!Kernels.isEnabled(Kernel.of(kernelVer))) {
                    Text(
                        "当前是 ${kernelVer}，该内核已在设置 → frp 内核 中关闭；请改选下面任一内核。",
                        fontSize = 11.5f.sp,
                        color = p.err,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                Kernels.enabledList().forEach { k ->
                    val on = k.id == kernelVer
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(Dimens.smallRadius))
                            .background(if (on) p.accent.copy(alpha = 0.14f) else p.card2)
                            .clickable {
                                kernelVer = k.id
                                showKernel = false
                            }
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(k.id, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                            Text(k.note, fontSize = 11.sp, color = p.muted2, modifier = Modifier.padding(top = 2.dp))
                        }
                        if (on) Text("✓", fontSize = 14.sp, color = p.accent)
                    }
                }
            }
        }
    }

    // 导入结果：成功/失败统计 + 失败清单
    importReport?.let { rep ->
        Dialog(onDismissRequest = { importReport = null; onBack() }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(p.card)
                    .padding(16.dp)
            ) {
                Text(
                    if (rep.failures.isEmpty()) "导入完成" else "导入完成（有失败项）",
                    fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = p.text,
                )
                Text(
                    "成功 ${rep.success} 个 · 失败 ${rep.failures.size} 个 · 共 ${rep.total} 个代理",
                    fontSize = 12.5.sp, color = p.text, modifier = Modifier.padding(top = 6.dp),
                )
                if (rep.failures.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("以下代理未导入：", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.err)
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        rep.failures.forEach { (name, reason) ->
                            Text("• $name：$reason", fontSize = 11.5.sp, color = p.muted2, modifier = Modifier.padding(top = 3.dp))
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.weight(1f))
                    androidx.compose.material3.TextButton(onClick = { importReport = null; onBack() }) {
                        Text("知道了", color = p.accent, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    // 「编辑文本配置」：实时校验 + 保存覆盖当前服务器
    if (editOpen) {
        TextConfigDialog(
            initial = editText,
            serverName = s.name,
            kernel = if (detectFormat(editText) == "ini") Kernel.V53 else Kernel.of(s.kernelVersion),
            onCancel = { editOpen = false },
            onSave = { text ->
                val fmt = detectFormat(text)
                val rep = ConfigStore.overwriteFromText(
                    s, text,
                    if (fmt == "ini") "frpc.ini" else "frpc.$fmt",
                )
                if (rep == null) {
                    // 解析不可靠就不覆盖：保留弹窗，让用户继续改
                    Ui.toast("保存失败：文本无法解析出代理，已保留原配置")
                } else {
                    editOpen = false
                    Ui.toast("已覆盖「${s.name}」· ${rep.success} 个代理" + if (rep.failures.isEmpty()) "" else "，${rep.failures.size} 个被跳过")
                    if (AppState.isRunning(s.id)) AppState.reloadConfig()
                    onBack()
                }
            },
        )
    }
}

/** 猜文本格式：INI 看 [common] 段，JSON 看前导花括号，其余按 TOML。 */
private fun detectFormat(text: String): String {
    val t = text.trimStart()
    return when {
        Regex("""(?m)^\s*\[common\]\s*$""").containsMatchIn(text) -> "ini"
        t.startsWith("{") -> "json"
        else -> "toml"
    }
}

/**
 * 文本配置编辑弹窗：输入停止 600ms 后用当前内核做一次真校验，
 * 校验通过才能保存；保存由调用方执行「覆盖当前配置」。
 */
@Composable
private fun TextConfigDialog(
    initial: String,
    serverName: String,
    kernel: Kernel,
    onCancel: () -> Unit,
    onSave: (String) -> Unit,
) {
    val p = LocalFrpPalette.current
    val ctx = LocalContext.current
    var text by remember { mutableStateOf(initial) }
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    LaunchedEffect(text) {
        if (text.isBlank()) {
            result = false to "内容为空"
            return@LaunchedEffect
        }
        checking = true
        result = null
        kotlinx.coroutines.delay(600)
        val fmt = detectFormat(text)
        val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val dir = java.io.File(ctx.cacheDir, "cfgcheck").apply { mkdirs() }
                val f = java.io.File(dir, "edit.$fmt")
                f.writeText(text)
                val v = com.w2018.frpmate.core.FrpcEngine.validate(f.absolutePath, kernel)
                f.delete()
                if (v.ok) true to "配置校验通过（内核 ${kernel.id}）"
                else false to v.error.orEmpty().ifBlank { "校验未通过" }
            }.getOrElse { false to (it.message ?: "校验异常") }
        }
        result = r
        checking = false
    }

    Dialog(
        onDismissRequest = onCancel,
        // 编辑中的文本很宝贵：点窗体外/按返回键都不许关闭，只能用「取消 / 保存并覆盖」离开
        properties = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
            dismissOnBackPress = false,
        ),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(p.card)
                .padding(16.dp)
        ) {
            Text("编辑文本配置", fontSize = 15.5f.sp, fontWeight = FontWeight.Bold, color = p.text)
            Text(
                "这台服务器：${serverName}。保存后会整体覆盖本机这份配置（代理按名字匹配，文本里没有的代理会从这台服务器摘掉）。",
                fontSize = 11.5f.sp,
                color = p.muted2,
                modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
            )
            FrpTextArea(
                value = text,
                onValueChange = { text = it },
                lineNumbers = true,
                // 固定为屏高的一半左右：既够看清结构，又不会把弹窗撑成全屏
                fixedHeight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * 0.46f,
            )
            Spacer(Modifier.height(10.dp))
            val st = result
            val bg = when {
                checking -> p.card2
                st == null -> p.card2
                st.first -> p.ok.copy(alpha = if (p.isDark) 0.16f else 0.10f)
                else -> p.err.copy(alpha = if (p.isDark) 0.16f else 0.09f)
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Dimens.smallRadius))
                    .background(bg)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    when {
                        checking -> "正在用内核校验…"
                        st == null -> "等待输入…"
                        st.first -> "✓ ${st.second}"
                        else -> "✕ ${st.second}"
                    },
                    fontSize = 11.5f.sp,
                    color = when {
                        checking || st == null -> p.muted2
                        st.first -> p.ok
                        else -> p.err
                    },
                    lineHeight = 16.sp,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FrpButton(
                    "取消",
                    onClick = onCancel,
                    primary = false,
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                )
                FrpButton(
                    "保存并覆盖",
                    onClick = { onSave(text) },
                    enabled = result?.first == true,
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                )
            }
        }
    }
}
