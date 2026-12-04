package com.w2018.frpmate.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.w2018.frpmate.App
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 导入结果：成功的代理数 + 失败清单（代理名 → 原因）。 */
data class ImportReport(
    val success: Int,
    val failures: List<Pair<String, String>>,
) {
    val total: Int get() = success + failures.size
}

/** 代理合法性校验：返回 null 表示可用，否则返回失败原因（导入时用于统计失败项）。 */
fun validateProxy(p: ProxyCfg): String? = when {
    p.name.isBlank() -> "代理名为空"
    p.localPort !in 1..65535 -> "本地端口无效（${p.localPort}）"
    (p.type == "tcp" || p.type == "udp") && p.remotePort !in 1..65535 -> "远程端口无效（${p.remotePort}）"
    (p.type == "http" || p.type == "https") && p.customDomains.isBlank() && p.subdomain.isBlank() ->
        "http/https 代理缺少 customDomains 或 subdomain"
    (p.type == "stcp" || p.type == "sudp" || p.type == "xtcp") && p.secretKey.isBlank() ->
        "${p.type} 代理缺少 secretKey"
    else -> null
}

/**
 * 代理配置（对应 frpc 的 [[proxies]] 一项）。
 *
 * 自 v0.2 起代理是**全局资源**：一份代理只维护一次，可被任意多台服务器引用（[ServerCfg.proxyIds]），
 * 因此 [id] 必须稳定，跨服务器共用同一个对象。
 */
data class ProxyCfg(
    var id: String = "",
    var name: String = "",
    var type: String = "tcp",
    var localIp: String = "127.0.0.1",
    var localPort: Int = 0,
    var remotePort: Int = 0,
    var customDomains: String = "",
    var subdomain: String = "",
    var secretKey: String = "",
    /** 全局开关：关掉后所有服务器都不再下发这条代理。 */
    var enabled: Boolean = true,
    // 高级
    var useEncryption: Boolean = false,
    var useCompression: Boolean = false,
    var localPath: String = "",
    var stripPrefix: String = "",
    var plugin: String = "",
    var pluginParams: String = "",
    var healthCheck: Boolean = false,
    var healthCheckType: String = "",
    var healthCheckPath: String = "",
    var healthCheckTimeout: Int = 3,
    var healthCheckMaxFailed: Int = 1,
    var healthCheckInterval: Int = 10,
    var bandwidthLimit: String = "",
    var bandwidthLimitMode: String = "",
    var proxyProtocolVersion: String = "",
    var httpUser: String = "",
    var httpPassword: String = "",
    var locations: String = "",
    var hostHeaderRewrite: String = "",
    var allowUsers: String = "",
    var annotations: String = "",
    var pMetadatas: String = "",
    var loadBalancerGroup: String = "",
    var loadBalancerKey: String = "",
    /** 表单未覆盖的自定义参数（每行 key.path = value）。 */
    var customParams: String = "",
) {
    /** 用于旧结构迁移时判断「是不是同一条代理」，避免同一代理在全局库里出现多份。 */
    fun signature(): String =
        listOf(name, type, localIp, localPort, remotePort, customDomains, subdomain).joinToString("|")
}

/** 访问者（[[visitors]]）。仍归属于具体服务器：它绑定的是本机端口。 */
data class VisitorCfg(
    var name: String = "",
    var type: String = "stcp",
    var serverName: String = "",
    var secretKey: String = "",
    var bindAddr: String = "127.0.0.1",
    var bindPort: Int = 0,
    var enabled: Boolean = true,
    var serverUser: String = "",
    var useEncryption: Boolean = false,
    var useCompression: Boolean = false,
    var customParams: String = "",
)

/** 一套服务器配置。代理不再内嵌，改为引用全局代理库的 id。 */
data class ServerCfg(
    var id: String = "",
    var name: String = "",
    /** 该服务器是否「已激活」：激活的服务器会各自跑一个 frpc 实例（可多台同时运行）。 */
    var enabled: Boolean = false,
    var serverAddr: String = "",
    var serverPort: Int = 7000,
    var authMethod: String = "token",
    var token: String = "",
    var protocol: String = "tcp",
    var tlsEnable: Boolean = true,
    var tlsServerName: String = "",
    var logLevel: String = "info",
    var kernelVersion: String = "v0.72.0",
    var user: String = "",
    var clientId: String = "",
    var loginFailExit: Boolean = false,
    var tcpMux: Boolean = true,
    /** tcpMux 下的 TCP keepalive 间隔（秒），写 transport.tcpMuxKeepaliveInterval；三档省电统一用 30。 */
    var tcpMuxKeepalive: Int = 30,
    var poolCount: Int = 1,
    var heartbeat: Int = 30,
    var natHoleStunServer: String = "stun.easyvoip.com:3478",
    var udpPacketSize: Int = 1500,
    var includes: String = "",
    var metadatas: String = "",
    var proxyUrl: String = "",
    var dialTimeout: Int = 10,
    var additionalScopes: String = "",
    /** OIDC 鉴权（auth.method = "oidc"）：五项必填参数由内核校验，缺一会直接报错。 */
    var oidcClientID: String = "",
    var oidcClientSecret: String = "",
    var oidcTokenEndpointURL: String = "",
    var oidcAudience: String = "",
    var oidcScope: String = "",
    /** auth.oidc.additionalEndpointParams 的附加参数（每行 key=value）。 */
    var oidcExtraParams: String = "",
    var logTo: String = "",
    var logMaxDays: Int = 3,
    var logDisableColor: Boolean = false,
    var webAddr: String = "",
    var webPort: Int = 0,
    var webUser: String = "",
    var webPass: String = "",
    var dialKeepalive: Int = 7200,
    var heartbeatTimeout: Int = -1,
    var dnsServer: String = "",
    var start: String = "",
    /** 表单未覆盖的自定义参数（每行 key.path = value），原样写入 common。 */
    var customParams: String = "",
    /** 原始文本格式：toml / ini / json / yaml（导入时记录）。 */
    var configFormat: String = "toml",
    /** 非空表示这台服务器使用「原始文本配置」（导入的 TOML/INI/JSON），写盘原样输出。 */
    var rawConfig: String = "",
    /** 这台服务器启用的代理 id（顺序即写入配置的顺序）。 */
    val proxyIds: MutableList<String> = mutableListOf(),
    val visitors: MutableList<VisitorCfg> = mutableListOf(),
) {
    /** 仅用于 v0.1.x 旧结构迁移：旧 JSON 里代理内嵌在服务器中，读完暂存此处，再由 migrateLegacy 搬入全局库。 */
    var legacyProxies: MutableList<ProxyCfg>? = null
    /** 导入解析出的代理（仅在草稿阶段存在；保存时并入全局代理库并按重名规则改名）。 */
    var importedProxies: MutableList<ProxyCfg>? = null
    /** 导入解析出的访问者（草稿阶段暂存，保存时并入 visitors）。 */
    var verIdVisitors: MutableList<VisitorCfg>? = null
}

/** 模板：一键生成常见场景代理。 */
data class ProxyTemplate(
    val key: String,
    val icon: String,
    val title: String,
    val desc: String,
    val type: String,
    val localPort: Int,
    val remotePort: Int = 0,
    val domains: String = "",
    val subdomain: String = "",
)

object Templates {
    val all = listOf(
        ProxyTemplate("ssh", "⇄", "SSH 远程登录", "把内网 22 端口映射到公网高位端口", "tcp", 22, 6022),
        ProxyTemplate("rdp", "🖥", "Windows 远程桌面", "内网 3389 → 公网端口", "tcp", 3389, 63389),
        ProxyTemplate("http", "🌐", "Web 站点（域名）", "绑定自定义域名访问内网 HTTP", "http", 8080, domains = "web.example.com"),
        ProxyTemplate("https", "🔒", "HTTPS 站点", "内网 443 以 HTTPS 暴露", "https", 443, domains = "secure.example.com"),
        ProxyTemplate("nas", "🗄", "NAS 面板", "群晖/威联通管理页（5000/80）", "http", 5000, subdomain = "nas"),
        ProxyTemplate("udp", "◍", "UDP 服务", "DNS / 游戏 / 自定义 UDP", "udp", 53, 6053),
        ProxyTemplate("stcp", "🔑", "STCP 安全隧道", "需对端访问者 secretKey 才能连", "stcp", 22),
        ProxyTemplate("xtcp", "⚡", "XTCP P2P 打洞", "点对点直连，低延迟", "xtcp", 22),
    )
}

/**
 * 配置库：全局代理库 + 多套服务器 + 当前激活服务器，持久化到 files/frp/configs.json。
 *
 * 模型说明（与用户约定的「代理可复用」）：
 *  - [proxies] 是全局唯一的代理库，一条代理只维护一次；
 *  - [ServerCfg.proxyIds] 决定某台服务器下发哪些代理，因此同一条代理可同时被多台服务器使用；
 *  - 只有 [activeId] 指向的服务器会真正连接（单进程单实例，切换服务器先停后起，由内核代际号保证不串状态）。
 */
object ConfigStore {
    val servers = mutableStateListOf<ServerCfg>()

    /** 全局代理库（所有服务器共享的候选集合）。 */
    val proxies = mutableStateListOf<ProxyCfg>()

    var activeId by mutableStateOf("")
        private set

    /** 变更计数：模型里的 enabled / proxyIds 等不是 Compose 可观察对象，UI 读它即可在每次保存后刷新。 */
    var rev by mutableStateOf(0)
        private set

    private fun file(): File = File(AppState.workDir(), "configs.json")

    fun active(): ServerCfg? = servers.firstOrNull { it.id == activeId } ?: servers.firstOrNull()

    fun setActive(id: String) {
        activeId = id
        save()
    }

    private fun newId(prefix: String) = prefix + "-" + System.currentTimeMillis().toString(36) +
        "-" + (0..999).random().toString().padStart(3, '0')

    fun addServer(name: String, addr: String, port: Int = 7000): ServerCfg {
        val s = ServerCfg(
            id = newId("cfg"),
            name = name.ifBlank { "新服务器" },
            serverAddr = addr,
            serverPort = port,
        )
        servers += s
        if (activeId.isBlank()) activeId = s.id
        save()
        return s
    }

    /** 空白草稿服务器：只构造对象不写入库，用户在编辑页点保存后才真正加入。 */
    fun newServerDraft(): ServerCfg = ServerCfg(
        id = newId("cfg"),
        name = "新服务器 " + (servers.size + 1),
        serverAddr = "",
        serverPort = 7000,
    )

    /** 保存草稿：不在库里则加入；库里暂无激活服务器时把它设为激活。 */
    fun commitServer(s: ServerCfg): ImportReport {
        var ok = 0
        val failures = mutableListOf<Pair<String, String>>()
        // 导入的代理：先校验，失败项记录原因并跳过；成功项并入全局代理库
        s.importedProxies?.let { list ->
            for (p in list) {
                val reason = validateProxy(p)
                if (reason != null) {
                    failures.add((p.name.ifBlank { "（未命名）" }) to reason)
                    continue
                }
                val same = proxies.filter { it.name == p.name }
                val identical = same.firstOrNull {
                    it.type == p.type && it.localPort == p.localPort && it.remotePort == p.remotePort
                }
                if (identical != null) {
                    if (!s.proxyIds.contains(identical.id)) s.proxyIds.add(identical.id)
                } else {
                    if (same.isNotEmpty()) {
                        var n = 2
                        var nm = p.name + "-" + n
                        while (proxies.any { it.name == nm }) { n++; nm = p.name + "-" + n }
                        p.name = nm
                    }
                    proxies += p
                    s.proxyIds.add(p.id)
                }
                ok++
            }
            s.importedProxies = null
        }
        s.verIdVisitors?.let { list ->
            for (v in list) if (s.visitors.none { it.name == v.name }) s.visitors.add(v)
            s.verIdVisitors = null
        }
        if (servers.none { it.id == s.id }) {
            // 服务器重名自动加序号，避免列表里出现两个同名
            if (servers.any { it.name == s.name }) {
                var n = 2
                var nm = s.name + " (" + n + ")"
                while (servers.any { it.name == nm }) { n++; nm = s.name + " (" + n + ")" }
                s.name = nm
            }
            servers += s
            if (activeId.isBlank()) activeId = s.id
        }
        save()
        return ImportReport(ok, failures)
    }

    /** 该服务器是否为当前激活服务器（按 activeId 判断，不做首台兜底）。 */
    fun isActive(id: String): Boolean = activeId == id

    // ---------- 全局代理库 ----------

    /** 某台服务器实际下发的代理（顺序按 proxyIds，且代理自身 enabled）。 */
    fun proxiesFor(s: ServerCfg?): List<ProxyCfg> {
        if (s == null) return emptyList()
        return s.proxyIds.mapNotNull { id -> proxies.firstOrNull { it.id == id } }.filter { it.enabled }
    }

    /** 某台服务器勾选的全部代理（不过滤 enabled）：首页开关要能关掉再打开，不能一关就消失。 */
    fun assignedProxies(s: ServerCfg?): List<ProxyCfg> {
        if (s == null) return emptyList()
        return s.proxyIds.mapNotNull { id -> proxies.firstOrNull { it.id == id } }
    }

    /** 某条代理被多少台服务器引用（删除前提示用）。 */
    fun useCount(proxyId: String): Int = servers.count { s -> s.proxyIds.contains(proxyId) }

    fun proxyById(id: String): ProxyCfg? = proxies.firstOrNull { it.id == id }

    /** 只构造模板对应的代理对象，不写入库（模板流程：编辑页确认后保存才加入）。 */
    fun newProxyFromTemplate(tpl: ProxyTemplate): ProxyCfg {
        val seq = proxies.size + 1
        return ProxyCfg(
            id = newId("px"),
            name = tpl.key + "-" + seq,
            type = tpl.type,
            localIp = "127.0.0.1",
            localPort = tpl.localPort,
            remotePort = tpl.remotePort,
            customDomains = tpl.domains,
            subdomain = tpl.subdomain,
            secretKey = "",
        )
    }

    /** 空白草稿代理：只构造对象不写入库，用户填完并保存后才真正加入代理库。 */
    fun newProxyDraft(): ProxyCfg {
        var seq = proxies.size + 1
        while (proxies.any { it.name == "proxy-$seq" }) seq++
        return ProxyCfg(
            id = newId("px"),
            name = "proxy-$seq",
            type = "tcp",
            localIp = "127.0.0.1",
            localPort = 0,
            remotePort = 0,
        )
    }

    /** 加入全局库，并自动挂到当前激活服务器上（常见诉求：新建即用）。 */
    fun addProxy(p: ProxyCfg, attachToActive: Boolean = true) {
        proxies += p
        if (attachToActive) active()?.let { s -> if (!s.proxyIds.contains(p.id)) s.proxyIds += p.id }
        save()
    }

    /** 从全局库删除，并清理所有服务器上的引用。 */
    fun removeProxy(id: String) {
        proxies.removeAll { it.id == id }
        servers.forEach { s -> s.proxyIds.removeAll { it == id } }
        save()
    }

    fun assignProxy(server: ServerCfg, proxyId: String, on: Boolean) {
        if (on) {
            if (!server.proxyIds.contains(proxyId)) server.proxyIds += proxyId
        } else {
            server.proxyIds.removeAll { it == proxyId }
        }
        save()
    }

    fun removeVisitor(server: ServerCfg, index: Int) {
        if (index in server.visitors.indices) {
            server.visitors.removeAt(index)
            save()
        }
    }

    fun removeServer(id: String) {
        val i = servers.indexOfFirst { it.id == id }
        if (i < 0) return
        servers.removeAt(i)
        if (activeId == id) activeId = servers.firstOrNull()?.id ?: ""
        save()
    }

    // ---------- TOML ----------

    /** TOML 基本字符串转义：反斜杠与双引号不转义会让整份配置解析失败。 */
    fun tomlEscape(v: String): String = v.replace("\\", "\\\\").replace("\"", "\\\"")

    private fun tomlStr(v: String): String = "\"" + tomlEscape(v) + "\""

    private fun tomlArr(v: String): String =
        "[" + v.split(',', '\n', ' ').map { it.trim() }.filter { it.isNotBlank() }
            .joinToString(", ") { tomlStr(it) } + "]"

    private fun StringBuilder.kv(key: String, value: String) {
        if (value.isNotBlank()) append(key).append(" = ").append(tomlStr(value)).append('\n')
    }

    /** 把「多行 key=value」的自定义参数原样写入（支持点分路径）。 */
    private fun StringBuilder.custom(text: String) {
        text.lines().map { it.trim() }.filter { it.isNotBlank() && it.contains('=') && !it.startsWith("#") }.forEach { line ->
            val k = line.substringBefore('=').trim()
            var v = line.substringAfter('=').trim()
            if (k.isBlank()) return@forEach
            // 已是引号/数字/布尔/数组则原样，否则加引号
            val raw = v
            val isLiteral = raw.startsWith("[") || raw.startsWith("\"") || raw.equals("true", true) ||
                raw.equals("false", true) || raw.toDoubleOrNull() != null
            if (!isLiteral) v = tomlStr(raw)
            append(k).append(" = ").append(v).append('\n')
        }
    }

    fun toToml(
        s: ServerCfg,
        baseDir: File? = null,
        includeProxies: Boolean = true,
        proxyOverride: List<ProxyCfg>? = null,
        skipVisitors: Boolean = false,
    ): String {
        val sb = StringBuilder()
        sb.append("# 由 frpmate 生成 · 内核 ").append(s.kernelVersion).append('\n')
        sb.kv("serverAddr", s.serverAddr.ifBlank { "127.0.0.1" })
        sb.append("serverPort = ").append(s.serverPort).append('\n')
        sb.kv("user", s.user)
        sb.kv("clientID", s.clientId)
        sb.kv("dnsServer", s.dnsServer)
        sb.append("loginFailExit = ").append(s.loginFailExit).append('\n')
        if (s.start.isNotBlank()) sb.append("start = ").append(tomlArr(s.start)).append('\n')
        sb.append("transport.protocol = ").append(tomlStr(s.protocol)).append('\n')
        sb.append("transport.poolCount = ").append(s.poolCount).append('\n')
        sb.append("transport.tcpMux = ").append(s.tcpMux).append('\n')
        if (s.tcpMux && s.tcpMuxKeepalive > 0) sb.append("transport.tcpMuxKeepaliveInterval = ").append(s.tcpMuxKeepalive).append('\n')
        if (s.dialKeepalive != 7200) sb.append("transport.dialServerKeepalive = ").append(s.dialKeepalive).append('\n')
        val autoHeartbeat = if (s.tcpMux) -1 else 30
        if (s.heartbeat != autoHeartbeat) sb.append("transport.heartbeatInterval = ").append(s.heartbeat).append('\n')
        if (s.heartbeatTimeout != -1) sb.append("transport.heartbeatTimeout = ").append(s.heartbeatTimeout).append('\n')
        if (s.dialTimeout > 0 && s.dialTimeout != 10) sb.append("transport.dialServerTimeout = ").append(s.dialTimeout).append('\n')
        sb.kv("transport.proxyURL", s.proxyUrl)
        sb.append("transport.tls.enable = ").append(s.tlsEnable).append('\n')
        sb.kv("transport.tls.serverName", s.tlsServerName)
        sb.append("udpPacketSize = ").append(s.udpPacketSize).append('\n')
        sb.kv("natHoleStunServer", s.natHoleStunServer)
        if (s.includes.isNotBlank()) {
            val arr = s.includes.split(',', '\n', ' ').map { it.trim() }.filter { it.isNotBlank() }
            if (arr.isNotEmpty()) {
                sb.append("includes = [")
                sb.append(arr.joinToString(", ") { raw ->
                    val path = if (baseDir != null && !raw.startsWith("/")) File(baseDir, raw).absolutePath else raw
                    tomlStr(path)
                })
                sb.append("]\n")
            }
        }
        if (s.metadatas.isNotBlank()) s.metadatas.lines().filter { it.contains('=') }.forEach { line ->
            val k = line.substringBefore('=').trim(); val v = line.substringAfter('=').trim()
            if (k.isNotBlank()) sb.append("metadatas.").append(k).append(" = ").append(tomlStr(v)).append('\n')
        }
        sb.append('\n')
        sb.append("auth.method = ").append(tomlStr(s.authMethod)).append('\n')
        if (s.authMethod == "token" && s.token.isNotEmpty()) sb.append("auth.token = ").append(tomlStr(s.token)).append('\n')
        if (s.additionalScopes.isNotBlank()) sb.append("auth.additionalScopes = ").append(tomlArr(s.additionalScopes)).append('\n')
        if (s.authMethod == "oidc") {
            sb.kv("auth.oidc.clientID", s.oidcClientID)
            sb.kv("auth.oidc.clientSecret", s.oidcClientSecret)
            sb.kv("auth.oidc.tokenEndpointURL", s.oidcTokenEndpointURL)
            sb.kv("auth.oidc.audience", s.oidcAudience)
            sb.kv("auth.oidc.scope", s.oidcScope)
            s.oidcExtraParams.lines().map { it.trim() }
                .filter { it.isNotBlank() && it.contains('=') && !it.startsWith("#") }
                .forEach { line ->
                    val k = line.substringBefore('=').trim()
                    val v = line.substringAfter('=').trim()
                    if (k.isNotBlank()) {
                        sb.append("auth.oidc.additionalEndpointParams.").append(k)
                            .append(" = ").append(tomlStr(v)).append('\n')
                    }
                }
        }
        sb.append('\n')
        sb.kv("log.to", s.logTo)
        sb.append("log.level = ").append(tomlStr(s.logLevel)).append('\n')
        sb.append("log.maxDays = ").append(s.logMaxDays).append('\n')
        if (s.logDisableColor) sb.append("log.disablePrintColor = true\n")
        if (s.webPort > 0) {
            sb.kv("webServer.addr", s.webAddr.ifBlank { "127.0.0.1" })
            sb.append("webServer.port = ").append(s.webPort).append('\n')
            sb.kv("webServer.user", s.webUser)
            sb.kv("webServer.password", s.webPass)
        }
        sb.append('\n')
        sb.custom(s.customParams)

        if (includeProxies) (proxyOverride ?: proxiesFor(s)).forEach { p ->
            sb.append('\n').append("[[proxies]]\n")
            sb.kv("name", p.name)
            sb.append("type = ").append(tomlStr(p.type)).append('\n')
            sb.kv("localIP", p.localIp.ifBlank { "127.0.0.1" })
            sb.append("localPort = ").append(p.localPort).append('\n')
            when (p.type) {
                "tcp", "udp" -> if (p.remotePort > 0) sb.append("remotePort = ").append(p.remotePort).append('\n')
                "http", "https", "tcpmux" -> {
                    if (p.customDomains.isNotBlank()) sb.append("customDomains = ").append(tomlArr(p.customDomains)).append('\n')
                    if (p.subdomain.isNotBlank()) sb.append("subdomain = ").append(tomlStr(p.subdomain)).append('\n')
                    val loc = p.locations.ifBlank { p.localPath }
                    if (loc.isNotBlank()) sb.append("locations = ").append(tomlArr(loc)).append('\n')
                    sb.kv("httpUser", p.httpUser)
                    sb.kv("httpPassword", p.httpPassword)
                    sb.kv("hostHeaderRewrite", p.hostHeaderRewrite)
                }
                "stcp", "sudp", "xtcp" -> {
                    sb.kv("secretKey", p.secretKey)
                    if (p.allowUsers.isNotBlank()) sb.append("allowUsers = ").append(tomlArr(p.allowUsers)).append('\n')
                }
            }
            if (p.useEncryption) sb.append("transport.useEncryption = true\n")
            if (p.useCompression) sb.append("transport.useCompression = true\n")
            sb.kv2("transport.bandwidthLimit", p.bandwidthLimit)
            sb.kv2("transport.bandwidthLimitMode", p.bandwidthLimitMode)
            sb.kv2("transport.proxyProtocolVersion", p.proxyProtocolVersion)
            val hcType = p.healthCheckType.ifBlank { if (p.healthCheck) "tcp" else "" }
            if (hcType.isNotBlank()) {
                sb.append("healthCheck.type = ").append(tomlStr(hcType)).append('\n')
                sb.append("healthCheck.timeoutSeconds = ").append(p.healthCheckTimeout).append('\n')
                sb.append("healthCheck.maxFailed = ").append(p.healthCheckMaxFailed).append('\n')
                sb.append("healthCheck.intervalSeconds = ").append(p.healthCheckInterval).append('\n')
                sb.kv("healthCheck.path", p.healthCheckPath)
            }
            if (p.annotations.isNotBlank()) p.annotations.lines().filter { it.contains('=') }.forEach { line ->
                sb.append("annotations.").append(line.substringBefore('=').trim()).append(" = ").append(tomlStr(line.substringAfter('=').trim())).append('\n')
            }
            if (p.pMetadatas.isNotBlank()) p.pMetadatas.lines().filter { it.contains('=') }.forEach { line ->
                sb.append("metadatas.").append(line.substringBefore('=').trim()).append(" = ").append(tomlStr(line.substringAfter('=').trim())).append('\n')
            }
            sb.kv("loadBalancer.group", p.loadBalancerGroup)
            sb.kv("loadBalancer.groupKey", p.loadBalancerKey)
            if (p.plugin.isNotBlank()) {
                sb.append("plugin.type = ").append(tomlStr(p.plugin)).append('\n')
                p.pluginParams.lines().filter { it.contains('=') }.forEach { line ->
                    sb.append("plugin.").append(line.substringBefore('=').trim()).append(" = ").append(tomlStr(line.substringAfter('=').trim())).append('\n')
                }
            }
            sb.custom(p.customParams)
        }

        if (includeProxies && !skipVisitors) s.visitors.filter { it.enabled }.forEach { v ->
            sb.append('\n').append("[[visitors]]\n")
            sb.kv("name", v.name)
            sb.append("type = ").append(tomlStr(v.type)).append('\n')
            sb.kv("serverName", v.serverName)
            sb.kv("serverUser", v.serverUser)
            sb.kv("secretKey", v.secretKey)
            sb.append("bindAddr = ").append(tomlStr(v.bindAddr.ifBlank { "127.0.0.1" })).append('\n')
            sb.append("bindPort = ").append(v.bindPort).append('\n')
            if (v.useEncryption) sb.append("transport.useEncryption = true\n")
            if (v.useCompression) sb.append("transport.useCompression = true\n")
            sb.custom(v.customParams)
        }
        return sb.toString()
    }

    private fun StringBuilder.kv2(key: String, value: String) {
        if (value.isNotBlank()) append(key).append(" = ").append(tomlStr(value)).append('\n')
    }

    /** 供「检测连接」用：只保留 common 段（去掉全部 [[proxies]]/[[visitors]]），即不带代理登录服务器。 */
    fun probeConfigText(s: ServerCfg): String {
        val raw = s.rawConfig.trim()
        if (raw.isBlank()) return toToml(s, null, includeProxies = false)
        val isIni = Regex("""(?m)^\s*\[common\]\s*$""").containsMatchIn(raw)
        if (isIni) {
            // 只保留 [common] 段
            val m = Regex("""(?m)^\s*\[([^\]]+)]\s*$""").findAll(raw).toList()
            val common = m.firstOrNull { it.groupValues[1].trim().equals("common", true) } ?: return raw
            val start = common.range.last + 1
            val end = m.firstOrNull { it.range.first > common.range.first }?.range?.first ?: raw.length
            return "[common]" + raw.substring(start, end)
        }
        val idx = Regex("""(?m)^\s*\[\[(proxies|visitors)]]""").find(raw)?.range?.first ?: return raw
        return raw.substring(0, idx).trimEnd()
    }

    /** 写当前激活服务器的配置到 files/frp/frpc.toml。 */
    fun writeActiveConfig(dir: File): File {
        ensureLoaded()
        val s = active() ?: addServer("默认服务器", "127.0.0.1")
        val f = File(dir, "frpc.toml")
        f.writeText(if (s.rawConfig.isNotBlank()) s.rawConfig else toToml(s, dir))
        return f
    }

    /** 写某台服务器自己的配置到 dir/frpc.toml（多实例：每台各一份）。 */
    fun writeServerConfig(s: ServerCfg, dir: File): File {
        dir.mkdirs()
        val f = File(dir, "frpc.toml")
        f.writeText(if (s.rawConfig.isNotBlank()) s.rawConfig else toToml(s, dir))
        return f
    }

    /** 手写文本直接覆盖生效配置（不并入配置库），返回写入的文件。 */
    fun writeRaw(text: String, name: String = "frpc.toml"): File {
        val dir = File(App.ctx().filesDir, "frp").apply { mkdirs() }
        val f = File(dir, name)
        f.writeText(text)
        return f
    }

    // ---------- 导入原始配置 ----------

    /**
     * 导入一份完整的文本配置（TOML / INI / JSON / YAML）作为一台新服务器。
     * 内容原样保存（rawConfig），启动时直接写盘，因此不需要我们解析全部字段；
     * 只尽力抽出服务器地址/端口/鉴权方式用于列表展示。
     */
    fun importConfig(text: String, fileName: String = ""): ServerCfg? {
        val s = parseConfig(text, fileName) ?: return null
        commitServer(s)
        setActive(s.id)
        return s
    }

    /**
     * 用一份文本配置**覆盖已有服务器**（「编辑文本配置」弹窗的保存动作）。
     *
     * 保留：id、名称、是否激活；其余字段全部按文本重建。
     * 代理：按名字与这台服务器现有的代理配对（同名 → 就地更新，全局库里其他服务器跟着变）；
     * 新名字 → 加入全局代理库并挂到这台服务器；文本里没有的代理 → 从这台服务器摘掉（代理本身留在库里）。
     * 文本解析失败返回 null，调用方负责提示，不会破坏原配置。
     */
    fun overwriteFromText(s: ServerCfg, text: String, fileName: String = ""): ImportReport? {
        val fallbackName = if (s.configFormat == "ini") "frpc.ini" else "frpc.toml"
        val draft = parseConfig(text, fileName.ifBlank { fallbackName }) ?: return null
        // 解析兜底保护：文本里明明写了代理段，却一个都没解析出来，说明这次解析不可靠。
        // 此时绝不能继续覆盖——否则会把原有 proxyIds 清空，静默丢代理。
        val importedRaw = draft.importedProxies ?: mutableListOf()
        if (importedRaw.isEmpty()) {
            val declaresToml = Regex("""\[\[\s*proxies\s*\]\]""").containsMatchIn(text)
            val declaresJson = Regex(""""proxies"\s*:""").containsMatchIn(text)
            val declaresYaml = Regex("""(?m)^\s*proxies\s*:""").containsMatchIn(text)
            val declaresIni = Regex("""(?m)^\s*\[(?!common\])[^\]]+\]\s*$""").containsMatchIn(text) &&
                Regex("""(?m)^\s*type\s*=\s*\w+""").containsMatchIn(text)
            if (declaresToml || declaresJson || declaresYaml || declaresIni) return null
        }
        copyCommon(s, draft)
        s.configFormat = draft.configFormat
        // INI 交给旧内核直接吃原文；其它格式已结构化，rawConfig 清空
        s.rawConfig = if (draft.configFormat == "ini") text.trim() else ""

        val existing = s.proxyIds.toList().mapNotNull { id -> proxies.firstOrNull { it.id == id } }
        val failures = mutableListOf<Pair<String, String>>()
        val newIds = mutableListOf<String>()
        importedRaw.forEach { p ->
            val why = validateProxy(p)
            if (why != null) {
                failures += p.name to why
                return@forEach
            }
            val match = existing.firstOrNull { it.name == p.name }
            if (match != null) {
                val idx = proxies.indexOfFirst { it.id == match.id }
                if (idx >= 0) proxies[idx] = p.copy(id = match.id)
                newIds += match.id
            } else {
                p.id = newId("px")
                proxies.add(p)
                newIds += p.id
            }
        }
        s.proxyIds.clear()
        s.proxyIds.addAll(newIds)
        s.visitors.clear()
        draft.verIdVisitors?.let { s.visitors.addAll(it) }
        save()
        return ImportReport(newIds.size, failures)
    }

    /**
     * 找出「写在公共段、实际不生效」的代理级字段。
     * frp 的 transport.useEncryption / useCompression 只存在于代理配置里，
     * 写进 [common]（或 TOML 顶层）会被内核忽略，但用户会以为它生效了。
     */
    fun commonLevelWarnings(text: String): List<String> {
        val head = text.substringBefore("[[proxies]]").substringBefore("[proxy.")
        val out = mutableListOf<String>()
        Regex("""(?m)^\s*transport\.(useEncryption|useCompression)\s*=""").findAll(head).forEach { m ->
            out += "transport.${m.groupValues[1]} 写在公共段不生效（只对单个代理有效，请放进 [[proxies]] 段）"
        }
        return out.distinct()
    }
    /** 把草稿的公共字段搬进目标服务器（不含 id/名称/启用状态/代理关联）。 */
    private fun copyCommon(t: ServerCfg, o: ServerCfg) {
        t.serverAddr = o.serverAddr
        t.serverPort = o.serverPort
        t.authMethod = o.authMethod
        t.token = o.token
        t.protocol = o.protocol
        t.tlsEnable = o.tlsEnable
        t.tlsServerName = o.tlsServerName
        t.logLevel = o.logLevel
        t.kernelVersion = o.kernelVersion
        t.user = o.user
        t.clientId = o.clientId
        t.loginFailExit = o.loginFailExit
        t.tcpMux = o.tcpMux
        t.tcpMuxKeepalive = o.tcpMuxKeepalive
        t.poolCount = o.poolCount
        t.heartbeat = o.heartbeat
        t.natHoleStunServer = o.natHoleStunServer
        t.udpPacketSize = o.udpPacketSize
        t.includes = o.includes
        t.metadatas = o.metadatas
        t.proxyUrl = o.proxyUrl
        t.dialTimeout = o.dialTimeout
        t.additionalScopes = o.additionalScopes
        t.oidcClientID = o.oidcClientID
        t.oidcClientSecret = o.oidcClientSecret
        t.oidcTokenEndpointURL = o.oidcTokenEndpointURL
        t.oidcAudience = o.oidcAudience
        t.oidcScope = o.oidcScope
        t.oidcExtraParams = o.oidcExtraParams
        t.logTo = o.logTo
        t.logMaxDays = o.logMaxDays
        t.logDisableColor = o.logDisableColor
        t.webAddr = o.webAddr
        t.webPort = o.webPort
        t.webUser = o.webUser
        t.webPass = o.webPass
        t.dialKeepalive = o.dialKeepalive
        t.heartbeatTimeout = o.heartbeatTimeout
        t.dnsServer = o.dnsServer
        t.start = o.start
        t.customParams = o.customParams
    }

    /** 只解析文本生成一台草稿服务器（不写库、不激活），供编辑页确认后再保存。 */
    fun parseConfig(text: String, fileName: String = ""): ServerCfg? {
        val raw = text.trim()
        if (raw.isBlank()) return null
        val lower = fileName.lowercase()
        val isIni = Regex("""(?m)^\s*\[common\]\s*$""").containsMatchIn(raw) ||
            lower.endsWith(".ini")
        val s = ServerCfg(
            id = newId("cfg"),
            name = fileName.ifBlank { "导入配置" },
            kernelVersion = if (isIni) "v0.53.2" else "v0.72.0",
            configFormat = if (isIni) "ini" else "toml",
            rawConfig = if (isIni) raw else "",
        )
        if (isIni) {
            // 老格式：内核 v0.53.2 与其他内核不能同进程共存，这里用 App 自己的 INI 解析（字段已覆盖全量）
            fillCommonFromIni(s, raw)
            s.importedProxies = runCatching { parseIniProxies(raw) }.getOrDefault(mutableListOf())
            s.verIdVisitors = runCatching { parseIniVisitors(raw) }.getOrDefault(mutableListOf())
            if (s.name == "导入配置" && s.serverAddr.isNotBlank()) s.name = "导入 · ${s.serverAddr}"
            return s
        }
        // TOML / JSON / YAML：交给内核解析器（frp 自身），拿到完整字段
        val fmt = when {
            raw.startsWith("{") -> "json"
            lower.endsWith(".json") -> "json"
            lower.endsWith(".yaml") || lower.endsWith(".yml") -> "yaml"
            Regex("""(?m)^\s*serverAddr\s*:""").containsMatchIn(raw) -> "yaml"
            else -> "toml"
        }
        val parsed = runCatching {
            val dir = File(App.ctx().filesDir, "frp/import").apply { mkdirs() }
            val f = File(dir, "import-${System.currentTimeMillis()}.$fmt")
            f.writeText(raw)
            val json = FrpcEngine.parse(f.absolutePath, Kernel.V72)
            f.delete()
            json
        }.getOrNull()
        if (parsed != null) {
            applyParsed(s, parsed, fmt)
            if (s.name == "导入配置" || s.name.isBlank()) s.name = "导入 · ${s.serverAddr.ifBlank { "配置" }}"
            return s
        }
        // 兜底：内核不可用时用简易正则
        val addr = find("serverAddr", raw) ?: find("server_addr", raw) ?: ""
        s.serverAddr = addr
        s.serverPort = find("serverPort", raw)?.toIntOrNull() ?: find("server_port", raw)?.toIntOrNull() ?: 7000
        s.token = find("token", raw) ?: ""
        s.name = if (s.name == "导入配置") "导入 · ${addr.ifBlank { "配置" }}" else s.name
        s.importedProxies = runCatching { parseTomlProxies(raw) }.getOrDefault(mutableListOf())
        return s
    }

    /** 把内核解析出的 JSON 全量映射到模型（common / proxies / visitors）。 */
    private fun applyParsed(s: ServerCfg, root: org.json.JSONObject, fmt: String = "toml") {
        s.configFormat = fmt
        val c = root.optJSONObject("common") ?: org.json.JSONObject()
        s.serverAddr = c.optString("serverAddr")
        s.serverPort = c.optInt("serverPort", 7000)
        s.user = c.optString("user")
        s.clientId = c.optString("clientID")
        s.loginFailExit = c.optBoolean("loginFailExit", false)
        s.dnsServer = c.optString("dnsServer")
        s.udpPacketSize = c.optInt("udpPacketSize", 1500)
        s.natHoleStunServer = c.optString("natHoleStunServer").ifBlank { "stun.easyvoip.com:3478" }
        c.optString("start").takeIf { it.isNotBlank() }?.let { }
        c.optJSONArray("start")?.let { arr ->
            s.start = (0 until arr.length()).joinToString(",") { arr.optString(it) }
        }
        c.optJSONObject("metadatas")?.let { m -> s.metadatas = m.keys().asSequence().joinToString("\n") { "$it=${m.optString(it)}" } }
        c.optJSONArray("includes")?.let { arr ->
            s.includes = (0 until arr.length()).joinToString(",") { arr.optString(it) }
        }
        c.optJSONObject("log")?.let { l ->
            s.logTo = l.optString("to").takeIf { it != "console" } ?: ""
            s.logLevel = l.optString("level", "info")
            s.logMaxDays = l.optInt("maxDays", 3)
            s.logDisableColor = l.optBoolean("disablePrintColor", false)
        }
        c.optJSONObject("webServer")?.let { w ->
            s.webAddr = w.optString("addr"); s.webPort = w.optInt("port")
            s.webUser = w.optString("user"); s.webPass = w.optString("password")
        }
        c.optJSONObject("transport")?.let { t ->
            s.protocol = t.optString("protocol", "tcp")
            s.poolCount = t.optInt("poolCount", 1)
            s.tcpMux = t.optBoolean("tcpMux", true)
            if (t.has("tcpMuxKeepaliveInterval")) s.tcpMuxKeepalive = t.optInt("tcpMuxKeepaliveInterval")
            if (t.has("dialServerTimeout")) s.dialTimeout = t.optInt("dialServerTimeout")
            if (t.has("dialServerKeepalive")) s.dialKeepalive = t.optInt("dialServerKeepalive")
            if (t.has("heartbeatInterval")) s.heartbeat = t.optInt("heartbeatInterval")
            if (t.has("heartbeatTimeout")) s.heartbeatTimeout = t.optInt("heartbeatTimeout")
            s.proxyUrl = t.optString("proxyURL")
            t.optJSONObject("tls")?.let { tl ->
                s.tlsEnable = tl.optBoolean("enable", true)
                s.tlsServerName = tl.optString("serverName")
            }
        }
        c.optJSONObject("auth")?.let { a ->
            s.authMethod = a.optString("method", "token")
            s.token = a.optString("token")
            a.optJSONArray("additionalScopes")?.let { arr ->
                s.additionalScopes = (0 until arr.length()).joinToString(",") { arr.optString(it) }
            }
            a.optJSONObject("oidc")?.let { o ->
                s.oidcClientID = o.optString("clientID")
                s.oidcClientSecret = o.optString("clientSecret")
                s.oidcTokenEndpointURL = o.optString("tokenEndpointURL")
                s.oidcAudience = o.optString("audience")
                s.oidcScope = o.optString("scope")
                o.optJSONObject("additionalEndpointParams")?.let { p ->
                    val lines = mutableListOf<String>()
                    p.keys().forEach { k -> lines += "$k=${p.optString(k)}" }
                    s.oidcExtraParams = lines.joinToString("\n")
                }
            }
        }
        // 未知的 common 键 → 自定义参数
        s.customParams = flattenUnknown(c, KNOWN_COMMON).joinToString("\n")

        val pxs = mutableListOf<ProxyCfg>()
        root.optJSONArray("proxies")?.let { arr ->
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { pxs += proxyFromParsed(it) }
        }
        s.importedProxies = pxs
        val vs = mutableListOf<VisitorCfg>()
        root.optJSONArray("visitors")?.let { arr ->
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { vs += visitorFromParsed(it) }
        }
        s.verIdVisitors = vs
    }

    private fun proxyFromParsed(o: org.json.JSONObject): ProxyCfg {
        val p = ProxyCfg(id = newId("px"))
        p.name = o.optString("name"); p.type = o.optString("type", "tcp")
        p.localIp = o.optString("localIP", "127.0.0.1")
        p.localPort = o.optInt("localPort"); p.remotePort = o.optInt("remotePort")
        p.customDomains = optArr(o, "customDomains")
        p.subdomain = o.optString("subdomain")
        p.locations = optArr(o, "locations")
        p.httpUser = o.optString("httpUser"); p.httpPassword = o.optString("httpPassword")
        p.hostHeaderRewrite = o.optString("hostHeaderRewrite")
        p.secretKey = o.optString("secretKey"); p.allowUsers = optArr(o, "allowUsers")
        o.optJSONObject("transport")?.let { t ->
            p.useEncryption = t.optBoolean("useEncryption")
            p.useCompression = t.optBoolean("useCompression")
            p.bandwidthLimit = t.optString("bandwidthLimit")
            p.bandwidthLimitMode = t.optString("bandwidthLimitMode")
            p.proxyProtocolVersion = t.optString("proxyProtocolVersion")
        }
        o.optJSONObject("healthCheck")?.let { h ->
            p.healthCheckType = h.optString("type")
            p.healthCheckPath = h.optString("path")
            p.healthCheckTimeout = h.optInt("timeoutSeconds", 3)
            p.healthCheckMaxFailed = h.optInt("maxFailed", 1)
            p.healthCheckInterval = h.optInt("intervalSeconds", 10)
            p.healthCheck = p.healthCheckType.isNotBlank()
        }
        o.optJSONObject("plugin")?.let { pl ->
            p.plugin = pl.optString("type")
            p.pluginParams = pl.keys().asSequence().filter { it != "type" }
                .joinToString("\n") { "$it=${pl.optString(it)}" }
        }
        o.optJSONObject("loadBalancer")?.let { lb ->
            p.loadBalancerGroup = lb.optString("group"); p.loadBalancerKey = lb.optString("groupKey")
        }
        o.optJSONObject("annotations")?.let { m -> p.annotations = m.keys().asSequence().joinToString("\n") { "$it=${m.optString(it)}" } }
        o.optJSONObject("metadatas")?.let { m -> p.pMetadatas = m.keys().asSequence().joinToString("\n") { "$it=${m.optString(it)}" } }
        p.customParams = flattenUnknown(o, KNOWN_PROXY).joinToString("\n")
        return p
    }

    private fun visitorFromParsed(o: org.json.JSONObject): VisitorCfg {
        val v = VisitorCfg()
        v.name = o.optString("name"); v.type = o.optString("type", "stcp")
        v.serverName = o.optString("serverName"); v.serverUser = o.optString("serverUser")
        v.secretKey = o.optString("secretKey")
        v.bindAddr = o.optString("bindAddr", "127.0.0.1"); v.bindPort = o.optInt("bindPort")
        v.enabled = o.optBoolean("enabled", true)
        o.optJSONObject("transport")?.let { t ->
            v.useEncryption = t.optBoolean("useEncryption"); v.useCompression = t.optBoolean("useCompression")
        }
        v.customParams = flattenUnknown(o, KNOWN_VISITOR).joinToString("\n")
        return v
    }

    private fun optArr(o: org.json.JSONObject, key: String): String =
        o.optJSONArray(key)?.let { arr -> (0 until arr.length()).joinToString(",") { arr.optString(it) } } ?: ""

    /** 把 JSON 中未被建模的标量/数组键展开为 key.path=value。 */
    private fun flattenUnknown(o: org.json.JSONObject, known: Set<String>, prefix: String = ""): List<String> {
        val out = mutableListOf<String>()
        for (k in o.keys()) {
            val full = if (prefix.isBlank()) k else "$prefix.$k"
            if (prefix.isBlank() && k in known) continue
            when (val v = o.opt(k)) {
                is org.json.JSONObject -> out += flattenUnknown(v, emptySet(), full)
                is org.json.JSONArray -> {
                    val list = (0 until v.length()).map { v.opt(it).toString() }
                    out += "$full = [" + list.joinToString(", ") { "\"${it.replace("\"", "\\\"")}\"" } + "]"
                }
                null, org.json.JSONObject.NULL -> {}
                else -> {
                    val sv = v.toString()
                    val lit = sv == "true" || sv == "false" || sv.toDoubleOrNull() != null
                    out += if (lit) "$full = $sv" else "$full = \"${sv.replace("\"", "\\\"")}\""
                }
            }
        }
        return out
    }

    /** INI 的 common 段全量回填。 */
    private fun fillCommonFromIni(s: ServerCfg, raw: String) {
        val block = commonSection(raw)
        s.serverAddr = find("server_addr", block) ?: ""
        s.serverPort = find("server_port", block)?.toIntOrNull() ?: 7000
        s.user = find("user", block) ?: ""
        s.token = find("token", block) ?: ""
        s.authMethod = if (s.token.isBlank()) "none" else "token"
        s.protocol = find("protocol", block) ?: "tcp"
        s.tlsEnable = (find("tls_enable", block) ?: "true").equals("true", true)
        s.tlsServerName = find("tls_server_name", block) ?: ""
        s.poolCount = find("pool_count", block)?.toIntOrNull() ?: 1
        s.tcpMux = (find("tcp_mux", block) ?: "true").equals("true", true)
        s.dialTimeout = find("dial_server_timeout", block)?.toIntOrNull() ?: 10
        s.heartbeat = find("heartbeat_interval", block)?.toIntOrNull() ?: 30
        s.heartbeatTimeout = find("heartbeat_timeout", block)?.toIntOrNull() ?: -1
        s.loginFailExit = (find("login_fail_exit", block) ?: "false").equals("true", true)
        s.logLevel = find("log_level", block) ?: "info"
        s.logMaxDays = find("log_max_days", block)?.toIntOrNull() ?: 3
        s.webAddr = find("admin_addr", block) ?: ""
        s.webPort = find("admin_port", block)?.toIntOrNull() ?: 0
        s.webUser = find("admin_user", block) ?: ""
        s.webPass = find("admin_pwd", block) ?: ""
        s.udpPacketSize = find("udp_packet_size", block)?.toIntOrNull() ?: 1500
        s.metadatas = Regex("""(?m)^\s*metadatas\.([\w.-]+)\s*=\s*(.+)$""").findAll(raw).map {
            it.groupValues[1].trim() + "=" + it.groupValues[2].trim()
        }.joinToString("\n")
    }

    private fun commonSection(raw: String): String {
        val m = Regex("""(?m)^\s*\[([^\]]+)]\s*$""").findAll(raw).toList()
        val c = m.firstOrNull { it.groupValues[1].trim().equals("common", true) } ?: return raw
        val start = c.range.last + 1
        val end = m.firstOrNull { it.range.first > c.range.first }?.range?.first ?: raw.length
        return raw.substring(start, end)
    }

    private fun parseIniVisitors(raw: String): MutableList<VisitorCfg> {
        val out = mutableListOf<VisitorCfg>()
        val secRe = Regex("""(?m)^\s*\[([^\]]+)]\s*$""")
        val matches = secRe.findAll(raw).toList()
        for (i in matches.indices) {
            val sec = matches[i].groupValues[1].trim()
            if (sec.equals("common", true)) continue
            val start = matches[i].range.last + 1
            val end = if (i + 1 < matches.size) matches[i + 1].range.first else raw.length
            val block = raw.substring(start, end)
            val role = find("role", block)
            if (!role.equals("visitor", true)) continue
            out += VisitorCfg(
                name = find("name", block) ?: sec,
                type = find("type", block) ?: "stcp",
                serverName = find("server_name", block) ?: "",
                serverUser = find("server_user", block) ?: "",
                secretKey = find("sk", block) ?: find("secret_key", block) ?: "",
                bindAddr = find("bind_addr", block) ?: "127.0.0.1",
                bindPort = find("bind_port", block)?.toIntOrNull() ?: 0,
                enabled = (find("enabled", block) ?: "true").equals("true", true),
            )
        }
        return out
    }

    private val KNOWN_COMMON = setOf("serverAddr", "serverPort", "user", "clientID", "loginFailExit", "dnsServer",
        "udpPacketSize", "natHoleStunServer", "start", "metadatas", "includes", "log", "webServer", "transport", "auth")

    private val KNOWN_PROXY = setOf("name", "type", "localIP", "localPort", "remotePort", "customDomains", "subdomain",
        "locations", "httpUser", "httpPassword", "hostHeaderRewrite", "secretKey", "allowUsers", "transport",
        "healthCheck", "plugin", "loadBalancer", "annotations", "metadatas")

    private val KNOWN_VISITOR = setOf("name", "type", "serverName", "serverUser", "secretKey", "bindAddr", "bindPort",
        "enabled", "transport")

    /** 解析 TOML 的 [[proxies]] 块（只取列表展示/管理需要的基础字段，其余参数随 rawConfig 原样下发）。 */
    private fun parseTomlProxies(raw: String): MutableList<ProxyCfg> {
        val out = mutableListOf<ProxyCfg>()
        val parts = raw.split(Regex("""(?m)^\s*\[\[proxies\]\]\s*$"""))
        if (parts.size <= 1) return out
        for (idx in 1 until parts.size) {
            val block = parts[idx]
            val name = find("name", block)?.takeIf { it.isNotBlank() } ?: continue
            out += ProxyCfg(
                id = newId("px"),
                name = name,
                type = find("type", block) ?: "tcp",
                localIp = find("localIP", block) ?: find("local_ip", block) ?: "127.0.0.1",
                localPort = (find("localPort", block) ?: find("local_port", block))?.toIntOrNull() ?: 0,
                remotePort = (find("remotePort", block) ?: find("remote_port", block))?.toIntOrNull() ?: 0,
                customDomains = findArray("customDomains", block).ifEmpty { findArray("custom_domains", block) }.joinToString(","),
                subdomain = find("subdomain", block)?.takeIf { it.isNotBlank() } ?: "",
            )
        }
        return out
    }

    /** 解析 INI 的 [section] 代理块（跳过 [common]）。 */
    private fun parseIniProxies(raw: String): MutableList<ProxyCfg> {
        val out = mutableListOf<ProxyCfg>()
        val secRe = Regex("""(?m)^\s*\[([^\]]+)]\s*$""")
        val matches = secRe.findAll(raw).toList()
        for (i in matches.indices) {
            val sec = matches[i].groupValues[1].trim()
            if (sec.equals("common", true)) continue
            val start = matches[i].range.last + 1
            val end = if (i + 1 < matches.size) matches[i + 1].range.first else raw.length
            val block = raw.substring(start, end)
            if ((find("role", block) ?: "").equals("visitor", true)) continue
            out += ProxyCfg(
                id = newId("px"),
                name = find("name", block)?.takeIf { it.isNotBlank() } ?: sec,
                type = find("type", block) ?: "tcp",
                localIp = find("local_ip", block) ?: find("localIP", block) ?: "127.0.0.1",
                localPort = (find("local_port", block) ?: find("localPort", block))?.toIntOrNull() ?: 0,
                remotePort = (find("remote_port", block) ?: find("remotePort", block))?.toIntOrNull() ?: 0,
                customDomains = findArray("custom_domains", block).ifEmpty {
                    listOfNotNull(find("custom_domains", block)?.takeIf { it.isNotBlank() }).toMutableList()
                }.joinToString(","),
                subdomain = find("subdomain", block)?.takeIf { it.isNotBlank() } ?: "",
                locations = find("locations", block) ?: "",
                httpUser = find("http_user", block) ?: "",
                httpPassword = find("http_pwd", block) ?: "",
                secretKey = find("sk", block) ?: find("secret_key", block) ?: "",
                useEncryption = (find("use_encryption", block) ?: "false").equals("true", true),
                useCompression = (find("use_compression", block) ?: "false").equals("true", true),
                plugin = find("plugin", block) ?: "",
            )
        }
        return out
    }

    /** 取形如 key = ["a", "b"] / key: ["a", "b"] 的字符串数组。 */
    private fun findArray(key: String, raw: String): MutableList<String> {
        val m = Regex("""["']?\b""" + Regex.escape(key) + """\b["']?\s*[=:]\s*\[([^\]]*)]""").find(raw) ?: return mutableListOf()
        return m.groupValues[1].split(',').map { it.trim().trim('"', '\'', ' ') }.filter { it.isNotBlank() }.toMutableList()
    }

    /** 从文本里取第一个 `key = value` / `"key": "value"` 的值。 */
    private fun find(key: String, raw: String): String? =
        Regex("""["']?\b${Regex.escape(key)}\b["']?\s*[=:]\s*["']?([^"'\n\r,]+)""")
            .find(raw)?.groupValues?.get(1)?.trim()

    // ---------- 持久化 ----------

    fun save() {
        runCatching {
            val px = JSONArray()
            proxies.forEach { px.put(proxyToJson(it)) }
            val arr = JSONArray()
            servers.forEach { s -> arr.put(serverToJson(s)) }
            val root = JSONObject()
                .put("version", 2)
                .put("activeId", activeId)
                .put("proxies", px)
                .put("servers", arr)
            val f = file()
            f.parentFile?.mkdirs()
            f.writeText(root.toString(2))
            rev++ // 通知 UI 重新读取模型（enabled / proxyIds 等普通字段）
        }
    }

    /** 首次访问前加载磁盘配置；进程被系统重建（如服务重启）时也必须先调用，否则内存为空会把用户配置覆盖成默认值。 */
    private var loaded = false

    fun ensureLoaded() {
        if (loaded) return
        loaded = true
        load()
    }

    fun load() {
        runCatching {
            val f = file()
            if (!f.exists()) return@runCatching
            val root = JSONObject(f.readText())
            activeId = root.optString("activeId")
            servers.clear()
            proxies.clear()

            root.optJSONArray("proxies")?.let { arr ->
                for (i in 0 until arr.length()) proxies += proxyFromJson(arr.getJSONObject(i))
            }
            val arr = root.optJSONArray("servers") ?: JSONArray()
            var anyHasEnabledKey = false
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.has("enabled")) anyHasEnabledKey = true
                servers += serverFromJson(o)
            }
            // 旧版本没有 enabled 字段（只有单一 activeId）：升级后若全部未激活，
            // 会把原来选中的那台激活，避免「升级后一个都不连、通知栏也不出现」。
            if (!anyHasEnabledKey && servers.isNotEmpty()) {
                val target = servers.firstOrNull { it.id == activeId } ?: servers.first()
                target.enabled = true
                save()
            }
            migrateLegacy()
        }.onFailure {
            android.util.Log.w("Frp2A", "ConfigStore.load failed: ${it.message}", it)
        }
    }

    /**
     * 兼容 v0.1.x 的旧结构（代理内嵌在每台服务器里）：
     * 把内嵌代理迁移进全局库，并按「同签名去重」复用，避免同一代理出现多份。
     */
    private fun migrateLegacy() {
        var changed = false
        servers.forEach { s ->
            val legacy = s.legacyProxies ?: return@forEach
            legacy.forEach { p ->
                val exist = proxies.firstOrNull { it.signature() == p.signature() }
                val real = if (exist != null) exist else {
                    if (p.id.isBlank()) p.id = newId("px")
                    proxies += p
                    p
                }
                if (!s.proxyIds.contains(real.id)) s.proxyIds += real.id
                changed = true
            }
            s.legacyProxies = null
        }
        if (changed) save()
    }

    private fun proxyToJson(p: ProxyCfg): JSONObject = JSONObject()
        .put("id", p.id).put("name", p.name).put("type", p.type).put("localIp", p.localIp)
        .put("localPort", p.localPort).put("remotePort", p.remotePort)
        .put("customDomains", p.customDomains).put("subdomain", p.subdomain)
        .put("secretKey", p.secretKey).put("enabled", p.enabled)
        .put("useEncryption", p.useEncryption).put("useCompression", p.useCompression)
        .put("localPath", p.localPath).put("stripPrefix", p.stripPrefix)
        .put("plugin", p.plugin).put("pluginParams", p.pluginParams)
        .put("healthCheck", p.healthCheck)
        .put("healthCheckType", p.healthCheckType).put("healthCheckPath", p.healthCheckPath)
        .put("healthCheckTimeout", p.healthCheckTimeout).put("healthCheckMaxFailed", p.healthCheckMaxFailed)
        .put("healthCheckInterval", p.healthCheckInterval)
        .put("bandwidthLimit", p.bandwidthLimit).put("bandwidthLimitMode", p.bandwidthLimitMode)
        .put("proxyProtocolVersion", p.proxyProtocolVersion)
        .put("httpUser", p.httpUser).put("httpPassword", p.httpPassword).put("locations", p.locations)
        .put("hostHeaderRewrite", p.hostHeaderRewrite).put("allowUsers", p.allowUsers)
        .put("annotations", p.annotations).put("pMetadatas", p.pMetadatas)
        .put("loadBalancerGroup", p.loadBalancerGroup).put("loadBalancerKey", p.loadBalancerKey)
        .put("customParams", p.customParams)

    private fun proxyFromJson(o: JSONObject) = ProxyCfg(
        id = o.optString("id").ifBlank { newId("px") },
        name = o.optString("name"), type = o.optString("type", "tcp"),
        localIp = o.optString("localIp", "127.0.0.1"),
        localPort = o.optInt("localPort"), remotePort = o.optInt("remotePort"),
        customDomains = o.optString("customDomains"), subdomain = o.optString("subdomain"),
        secretKey = o.optString("secretKey"), enabled = o.optBoolean("enabled", true),
        useEncryption = o.optBoolean("useEncryption"), useCompression = o.optBoolean("useCompression"),
        localPath = o.optString("localPath"), stripPrefix = o.optString("stripPrefix"),
        plugin = o.optString("plugin"), pluginParams = o.optString("pluginParams"),
        healthCheck = o.optBoolean("healthCheck"),
        healthCheckType = o.optString("healthCheckType"), healthCheckPath = o.optString("healthCheckPath"),
        healthCheckTimeout = o.optInt("healthCheckTimeout", 3), healthCheckMaxFailed = o.optInt("healthCheckMaxFailed", 1),
        healthCheckInterval = o.optInt("healthCheckInterval", 10),
        bandwidthLimit = o.optString("bandwidthLimit"), bandwidthLimitMode = o.optString("bandwidthLimitMode"),
        proxyProtocolVersion = o.optString("proxyProtocolVersion"),
        httpUser = o.optString("httpUser"), httpPassword = o.optString("httpPassword"), locations = o.optString("locations"),
        hostHeaderRewrite = o.optString("hostHeaderRewrite"), allowUsers = o.optString("allowUsers"),
        annotations = o.optString("annotations"), pMetadatas = o.optString("pMetadatas"),
        loadBalancerGroup = o.optString("loadBalancerGroup"), loadBalancerKey = o.optString("loadBalancerKey"),
        customParams = o.optString("customParams"),
    )

    private fun serverToJson(s: ServerCfg): JSONObject {
        val ids = JSONArray(); s.proxyIds.forEach { ids.put(it) }
        val vs = JSONArray(); s.visitors.forEach { v ->
            vs.put(JSONObject().put("name", v.name).put("type", v.type)
                .put("serverName", v.serverName).put("secretKey", v.secretKey)
                .put("bindAddr", v.bindAddr).put("bindPort", v.bindPort).put("enabled", v.enabled)
                .put("serverUser", v.serverUser).put("useEncryption", v.useEncryption)
                .put("useCompression", v.useCompression).put("customParams", v.customParams))
        }
        return JSONObject()
            .put("id", s.id).put("name", s.name).put("enabled", s.enabled).put("serverAddr", s.serverAddr)
            .put("serverPort", s.serverPort).put("authMethod", s.authMethod).put("token", s.token)
            .put("protocol", s.protocol).put("tlsEnable", s.tlsEnable)
            .put("tlsServerName", s.tlsServerName).put("logLevel", s.logLevel)
            .put("kernelVersion", s.kernelVersion).put("rawConfig", s.rawConfig).put("user", s.user).put("clientId", s.clientId)
            .put("loginFailExit", s.loginFailExit).put("tcpMux", s.tcpMux)
            .put("tcpMuxKeepalive", s.tcpMuxKeepalive)
            .put("poolCount", s.poolCount).put("heartbeat", s.heartbeat)
            .put("natHoleStunServer", s.natHoleStunServer).put("udpPacketSize", s.udpPacketSize)
            .put("includes", s.includes).put("metadatas", s.metadatas)
            .put("proxyUrl", s.proxyUrl).put("dialTimeout", s.dialTimeout)
            .put("additionalScopes", s.additionalScopes)
            .put("oidcClientID", s.oidcClientID).put("oidcClientSecret", s.oidcClientSecret)
            .put("oidcTokenEndpointURL", s.oidcTokenEndpointURL).put("oidcAudience", s.oidcAudience)
            .put("oidcScope", s.oidcScope).put("oidcExtraParams", s.oidcExtraParams)
            .put("logTo", s.logTo).put("logMaxDays", s.logMaxDays).put("logDisableColor", s.logDisableColor)
            .put("webAddr", s.webAddr).put("webPort", s.webPort).put("webUser", s.webUser).put("webPass", s.webPass)
            .put("dialKeepalive", s.dialKeepalive).put("heartbeatTimeout", s.heartbeatTimeout)
            .put("dnsServer", s.dnsServer).put("start", s.start).put("customParams", s.customParams)
            .put("configFormat", s.configFormat)
            .put("proxyIds", ids).put("visitors", vs)
    }

    private fun serverFromJson(o: JSONObject): ServerCfg {
        val s = ServerCfg(
            id = o.optString("id"), name = o.optString("name"),
            enabled = o.optBoolean("enabled", false),
            serverAddr = o.optString("serverAddr"), serverPort = o.optInt("serverPort", 7000),
            authMethod = o.optString("authMethod", "token"), token = o.optString("token"),
            protocol = o.optString("protocol", "tcp"), tlsEnable = o.optBoolean("tlsEnable", true),
            tlsServerName = o.optString("tlsServerName"), logLevel = o.optString("logLevel", "info"),
            kernelVersion = o.optString("kernelVersion", "v0.72.0"), rawConfig = o.optString("rawConfig"),
            user = o.optString("user"), clientId = o.optString("clientId"),
            loginFailExit = o.optBoolean("loginFailExit"), tcpMux = o.optBoolean("tcpMux", true),
            tcpMuxKeepalive = o.optInt("tcpMuxKeepalive", 30),
            poolCount = o.optInt("poolCount", 1), heartbeat = o.optInt("heartbeat", 30),
            natHoleStunServer = o.optString("natHoleStunServer", "stun.easyvoip.com:3478"),
            udpPacketSize = o.optInt("udpPacketSize", 1500),
            includes = o.optString("includes"), metadatas = o.optString("metadatas"),
            proxyUrl = o.optString("proxyUrl"), dialTimeout = o.optInt("dialTimeout", 10),
            additionalScopes = o.optString("additionalScopes"),
            oidcClientID = o.optString("oidcClientID"), oidcClientSecret = o.optString("oidcClientSecret"),
            oidcTokenEndpointURL = o.optString("oidcTokenEndpointURL"),
            oidcAudience = o.optString("oidcAudience"), oidcScope = o.optString("oidcScope"),
            oidcExtraParams = o.optString("oidcExtraParams"),
            logTo = o.optString("logTo"), logMaxDays = o.optInt("logMaxDays", 3),
            logDisableColor = o.optBoolean("logDisableColor", false),
            webAddr = o.optString("webAddr"), webPort = o.optInt("webPort"),
            webUser = o.optString("webUser"), webPass = o.optString("webPass"),
            dialKeepalive = o.optInt("dialKeepalive", 7200), heartbeatTimeout = o.optInt("heartbeatTimeout", -1),
            dnsServer = o.optString("dnsServer"), start = o.optString("start"),
            customParams = o.optString("customParams"), configFormat = o.optString("configFormat", "toml"),
        )
        // 旧版把 heartbeatInterval 写在顶层，内核一直按 tcpMux 默认值 -1 生效；
        // 迁移成显式 -1，避免修好键名后心跳行为突然变化
        if (s.tcpMux && s.heartbeat == 30) s.heartbeat = -1
        o.optJSONArray("proxyIds")?.let { arr ->
            for (i in 0 until arr.length()) s.proxyIds += arr.getString(i)
        }
        // 旧结构：代理内嵌在服务器里，先暂存，load 结束后由 migrateLegacy 统一搬进全局库
        o.optJSONArray("proxies")?.let { arr ->
            val legacy = ArrayList<ProxyCfg>(arr.length())
            for (i in 0 until arr.length()) legacy += proxyFromJson(arr.getJSONObject(i))
            s.legacyProxies = legacy
        }
        o.optJSONArray("visitors")?.let { arr ->
            for (i in 0 until arr.length()) {
                val v = arr.getJSONObject(i)
                s.visitors += VisitorCfg(
                    v.optString("name"), v.optString("type", "stcp"), v.optString("serverName"),
                    v.optString("secretKey"), v.optString("bindAddr", "127.0.0.1"),
                    v.optInt("bindPort"), v.optBoolean("enabled", true),
                    v.optString("serverUser"), v.optBoolean("useEncryption"), v.optBoolean("useCompression"),
                    v.optString("customParams"),
                )
            }
        }
        return s
    }
}
