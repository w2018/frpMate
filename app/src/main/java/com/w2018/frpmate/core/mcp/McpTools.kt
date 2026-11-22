package com.w2018.frpmate.core.mcp

import com.w2018.frpmate.App
import com.w2018.frpmate.core.AppState
import com.w2018.frpmate.core.ConfigStore
import com.w2018.frpmate.core.FrpcEngine
import com.w2018.frpmate.core.Kernel
import com.w2018.frpmate.core.Kernels
import com.w2018.frpmate.core.ProxyCfg
import com.w2018.frpmate.core.ServerCfg
import com.w2018.frpmate.core.VisitorCfg
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * MCP 的 8 个工具实现。
 *
 * 全部复用 APP 现有数据模型与调用路径：配置写 [ConfigStore]，运行控制走 [AppState]，
 * 校验走内核自己的 parser/validation（[FrpcEngine]）。不另存一套配置。
 */
object McpTools {

    // ---------- 工具定义（tools/list） ----------

    private fun schema(props: Map<String, JSONObject>, required: List<String> = emptyList()): JSONObject {
        val p = JSONObject()
        props.forEach { (k, v) -> p.put(k, v) }
        return JSONObject()
            .put("type", "object")
            .put("properties", p)
            .put("required", JSONArray(required))
            .put("additionalProperties", true)
    }

    private fun str(desc: String): JSONObject = JSONObject().put("type", "string").put("description", desc)
    private fun bool(desc: String): JSONObject = JSONObject().put("type", "boolean").put("description", desc)
    private fun int(desc: String): JSONObject = JSONObject().put("type", "integer").put("description", desc)

    private fun def(name: String, desc: String, s: JSONObject): JSONObject =
        JSONObject().put("name", name).put("description", desc).put("inputSchema", s)

    val defs: List<JSONObject> by lazy {
        listOf(
            def(
                "frp_list_configs",
                "读取本机配置：服务器列表（地址/端口/内核/是否激活/代理数）与全局代理库。可选按 serverId 看单台详情。",
                schema(
                    mapOf(
                        "serverId" to str("只返回这一台服务器的详情；不填返回全部服务器摘要"),
                        "include" to JSONObject().put("type", "array")
                            .put("description", "附加内容：proxies（代理明细）/ library（全局代理库）/ visitors（访问者）")
                            .put("items", JSONObject().put("type", "string")),
                    )
                ),
            ),
            def(
                "frp_add_config",
                "新增一台服务器配置。两种用法：①传 content + format 直接导入原文（toml/ini/json/yaml，由内核解析器全量解析）；" +
                    "②传结构化字段（serverAddr/serverPort/kernelVersion/auth/proxies...）。返回新服务器 id 与代理导入成功/失败清单。",
                schema(
                    mapOf(
                        "content" to str("原始配置文本；给了它就不用再给结构化字段"),
                        "format" to str("原文格式：toml / ini / json / yaml，默认 toml"),
                        "name" to str("服务器名称"),
                        "serverAddr" to str("服务器地址"),
                        "serverPort" to int("服务器端口，默认 7000"),
                        "kernelVersion" to str("内核：v0.72.0 或 v0.53.2，默认 v0.72.0"),
                        "authMethod" to str("鉴权方式：token / oidc / none，默认 token"),
                        "token" to str("token 鉴权用的密钥"),
                        "user" to str("用户前缀（代理名会变成 user.proxyName）"),
                        "tlsEnable" to bool("是否启用 TLS"),
                        "oidc" to JSONObject().put("type", "object").put(
                            "description",
                            "OIDC 参数：clientID/clientSecret/tokenEndpointURL/audience/scope/additionalEndpointParams",
                        ),
                        "proxies" to JSONObject().put("type", "array")
                            .put("description", "代理列表：name/type/localIP/localPort/remotePort/customDomains/subdomain/secretKey...")
                            .put("items", JSONObject().put("type", "object")),
                        "visitors" to JSONObject().put("type", "array")
                            .put("description", "访问者列表：name/type/serverName/secretKey/bindAddr/bindPort...")
                            .put("items", JSONObject().put("type", "object")),
                        "enabled" to bool("是否立即激活（默认 false，激活不等于连接）"),
                    )
                ),
            ),
            def(
                "frp_update_config",
                "改写一台服务器：传 serverId + patch（只覆盖给出的字段）或 content+format 整段替换；" +
                    "也可以用 setProxies 重设这台服务器启用的代理、setKernel 换内核、setEnabled 改激活状态。运行中的会自动热重载。",
                schema(
                    mapOf(
                        "serverId" to str("要改的服务器 id（必填）"),
                        "patch" to JSONObject().put("type", "object").put("description", "要覆盖的字段，键名同 frp_add_config 的结构化字段"),
                        "content" to str("整段替换用的原文配置"),
                        "format" to str("原文格式"),
                        "setProxies" to JSONObject().put("type", "array").put("description", "这台服务器启用的代理 id 列表")
                            .put("items", JSONObject().put("type", "string")),
                        "setKernel" to str("切换到指定内核：v0.72.0 / v0.53.2"),
                        "setEnabled" to bool("改激活状态"),
                        "name" to str("改服务器名称"),
                    ),
                    required = listOf("serverId"),
                ),
            ),
            def(
                "frp_delete_config",
                "删除一台服务器或一条代理。必须传 confirm=true 才会执行；删代理会同时从所有引用它的服务器里移除。",
                schema(
                    mapOf(
                        "target" to str("server 或 proxy"),
                        "id" to str("服务器 id 或代理 id"),
                        "confirm" to bool("确认删除，必须为 true"),
                    ),
                    required = listOf("target", "id", "confirm"),
                ),
            ),
            def(
                "frp_test_config",
                "测试一台服务器：mode=probe（默认）会带完整鉴权真实登录一次 frps（不带代理），" +
                    "返回是否登录成功与内核原始日志行；mode=validate 只做本地配置校验。",
                schema(
                    mapOf(
                        "serverId" to str("要测试的服务器 id（必填）"),
                        "mode" to str("probe（默认真实登录）或 validate（只校验配置）"),
                    ),
                    required = listOf("serverId"),
                ),
            ),
            def(
                "frp_start_server",
                "启动连接。传 serverId 启动一台；传 all=true 启动所有已激活服务器。会同时拉起前台服务，保证后台不被回收。",
                schema(mapOf("serverId" to str("要启动的服务器 id"), "all" to bool("启动全部已激活服务器"))),
            ),
            def(
                "frp_stop_server",
                "停止连接。传 serverId 停一台；传 all=true 停全部（会记住是用户主动停止，不会被自动重连拉起）。",
                schema(mapOf("serverId" to str("要停止的服务器 id"), "all" to bool("停止全部"))),
            ),
            def(
                "frp_get_status",
                "读取运行状态：每台服务器是 stopped/starting/running/error、是否已连接、运行时长、代理在线状态与错误信息。",
                schema(mapOf("serverId" to str("只看这一台；不填返回全部"))),
            ),
        )
    }

    fun toolsJson(): JSONArray = JSONArray().also { arr -> defs.forEach { arr.put(it) } }

    // ---------- 调用入口 ----------

    fun call(name: String, a: JSONObject): JSONObject = runCatching {
        when (name) {
            "frp_list_configs" -> listConfigs(a)
            "frp_add_config" -> addConfig(a)
            "frp_update_config" -> updateConfig(a)
            "frp_delete_config" -> deleteConfig(a)
            "frp_test_config" -> testConfig(a)
            "frp_start_server" -> startServer(a)
            "frp_stop_server" -> stopServer(a)
            "frp_get_status" -> getStatus(a)
            else -> fail("未知工具：$name")
        }
    }.getOrElse { fail(it.message ?: it.toString()) }

    private fun ok(text: String): JSONObject = JSONObject().put("ok", true).put("text", text)
    private fun fail(text: String): JSONObject = JSONObject().put("ok", false).put("text", text)

    private fun serverById(id: String): ServerCfg? = ConfigStore.servers.firstOrNull { it.id == id }
    private fun kernelOf(s: ServerCfg): Kernel = Kernel.of(s.kernelVersion)

    // ---------- 序列化 ----------

    private fun proxyJson(p: ProxyCfg): JSONObject = JSONObject()
        .put("id", p.id).put("name", p.name).put("type", p.type)
        .put("localIP", p.localIp).put("localPort", p.localPort).put("remotePort", p.remotePort)
        .put("customDomains", p.customDomains).put("subdomain", p.subdomain)
        .put("enabled", p.enabled)
        .put("useEncryption", p.useEncryption).put("useCompression", p.useCompression)
        .put("healthCheck", p.healthCheck)
        .put("useCount", ConfigStore.useCount(p.id))

    private fun visitorJson(v: VisitorCfg): JSONObject = JSONObject()
        .put("name", v.name).put("type", v.type)
        .put("serverName", v.serverName).put("bindAddr", v.bindAddr).put("bindPort", v.bindPort)
        .put("enabled", v.enabled)

    private fun serverJson(s: ServerCfg, detail: Boolean, withProxies: Boolean): JSONObject {
        val o = JSONObject()
            .put("id", s.id).put("name", s.name)
            .put("serverAddr", s.serverAddr).put("serverPort", s.serverPort)
            .put("kernelVersion", s.kernelVersion)
            .put("kernelEnabled", Kernels.isEnabled(kernelOf(s)))
            .put("enabled", s.enabled)
            .put("authMethod", s.authMethod)
            .put("protocol", s.protocol).put("tlsEnable", s.tlsEnable)
            .put("proxyCount", ConfigStore.proxiesFor(s).size)
        if (detail) {
            o.put("user", s.user).put("clientId", s.clientId)
                // OIDC 是真实会被服务端校验的鉴权方式，AI 必须能看到它才判断得出「为什么登录失败」
                .put("oidc", JSONObject().put("clientID", s.oidcClientID)
                    .put("clientSecret", if (s.oidcClientSecret.isBlank()) "" else "已设置")
                    .put("tokenEndpointURL", s.oidcTokenEndpointURL)
                    .put("audience", s.oidcAudience).put("scope", s.oidcScope)
                    .put("additionalEndpointParams", s.oidcExtraParams))
                .put("loginFailExit", s.loginFailExit).put("tcpMux", s.tcpMux)
                .put("heartbeatSeconds", s.heartbeat).put("configFormat", s.configFormat)
                .put("hasRawConfig", s.rawConfig.isNotBlank())
                .put("proxyIds", JSONArray().also { arr -> s.proxyIds.forEach { arr.put(it) } })
                .put("visitors", JSONArray().also { arr -> s.visitors.forEach { arr.put(visitorJson(it)) } })
        }
        if (withProxies) {
            o.put("proxies", JSONArray().also { arr -> ConfigStore.proxiesFor(s).forEach { arr.put(proxyJson(it)) } })
        }
        return o
    }

    // ---------- 1. list ----------

    private fun listConfigs(a: JSONObject): JSONObject {
        val include = a.optJSONArray("include")?.let { arr -> (0 until arr.length()).map { arr.optString(it) } } ?: emptyList()
        val id = a.optString("serverId").ifBlank { "" }
        if (id.isNotBlank()) {
            val s = serverById(id) ?: return fail("找不到 serverId=$id 的服务器")
            return ok(serverJson(s, detail = true, withProxies = true).toString(2))
        }
        val root = JSONObject()
        root.put("servers", JSONArray().also { arr ->
            ConfigStore.servers.forEach { s ->
                arr.put(serverJson(s, detail = false, withProxies = include.contains("proxies")))
            }
        })
        if (include.contains("library") || include.contains("proxies")) {
            root.put("library", JSONArray().also { arr -> ConfigStore.proxies.forEach { arr.put(proxyJson(it)) } })
        }
        root.put("activeId", ConfigStore.activeId)
        root.put("kernelsEnabled", JSONArray().also { arr -> Kernels.enabledList().forEach { arr.put(it.id) } })
        return ok(root.toString(2))
    }

    // ---------- 2. add ----------

    private fun addConfig(a: JSONObject): JSONObject {
        val content = a.optString("content")
        val draft: ServerCfg
        if (content.isNotBlank()) {
            val fmt = a.optString("format").ifBlank { "toml" }.lowercase()
            // 给 AI 的原文必须能过内核 parser：否则 parseConfig 会退化成正则兜底，
            // 悄悄生成一台「0 个代理」的空服务器，AI 会误以为导入成功。
            rawError(content, fmt)?.let { return fail(it) }
            draft = ConfigStore.parseConfig(content, "mcp-import.$fmt")
                ?: return fail("配置解析失败：内核没有读出任何内容")
            draft.name = a.optString("name").ifBlank {
                // 默认名带上「用户@地址」，多台服务器时一眼能分清是哪个账号/入口
                if (draft.user.isNotBlank() && draft.serverAddr.isNotBlank()) "${draft.user}@${draft.serverAddr}"
                else draft.serverAddr.ifBlank { "MCP 导入的服务器" }
            }
        } else {
            draft = ConfigStore.newServerDraft()
            draft.name = a.optString("name").ifBlank { "AI 新增服务器" }
            draft.serverAddr = a.optString("serverAddr")
            if (draft.serverAddr.isBlank()) return fail("缺少 serverAddr（或改用 content 导入原文）")
            draft.serverPort = a.optInt("serverPort", 7000)
            draft.kernelVersion = a.optString("kernelVersion").ifBlank { Kernel.DEFAULT.id }
            if (!Kernels.isEnabled(Kernel.of(draft.kernelVersion))) {
                return fail("内核 ${draft.kernelVersion} 已在设置中关闭，请先用 frp_list_configs 看可用内核，或改 kernelVersion")
            }
            draft.authMethod = a.optString("authMethod").ifBlank { "token" }
            draft.token = a.optString("token")
            draft.user = a.optString("user")
            if (a.has("tlsEnable")) draft.tlsEnable = a.optBoolean("tlsEnable")
            a.optJSONObject("oidc")?.let { o ->
                draft.oidcClientID = o.optString("clientID")
                draft.oidcClientSecret = o.optString("clientSecret")
                draft.oidcTokenEndpointURL = o.optString("tokenEndpointURL")
                draft.oidcAudience = o.optString("audience")
                draft.oidcScope = o.optString("scope")
                o.optJSONObject("additionalEndpointParams")?.let { p ->
                    draft.oidcExtraParams = p.keys().asSequence().joinToString("\n") { "$it=${p.optString(it)}" }
                }
            }
            val px = mutableListOf<ProxyCfg>()
            a.optJSONArray("proxies")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val p = ConfigStore.newProxyDraft()
                    fillProxy(p, o)
                    px += p
                }
            }
            draft.importedProxies = px
            val vs = mutableListOf<VisitorCfg>()
            a.optJSONArray("visitors")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val v = VisitorCfg()
                    v.name = o.optString("name").ifBlank { "visitor-" + (i + 1) }
                    v.type = o.optString("type", "stcp")
                    v.serverName = o.optString("serverName")
                    v.secretKey = o.optString("secretKey")
                    v.bindAddr = o.optString("bindAddr", "127.0.0.1")
                    v.bindPort = o.optInt("bindPort")
                    vs += v
                }
            }
            draft.verIdVisitors = vs
            if (a.has("enabled")) draft.enabled = a.optBoolean("enabled")
        }
        val rep = ConfigStore.commitServer(draft)
        val out = JSONObject()
            .put("serverId", draft.id)
            .put("name", draft.name)
            .put("success", rep.success)
            .put("failed", rep.failures.size)
            .put("failures", JSONArray().also { arr ->
                rep.failures.forEach { (n, r) -> arr.put(JSONObject().put("proxy", n).put("reason", r)) }
            })
        return ok(out.toString(2))
    }

    private fun fillProxy(p: ProxyCfg, o: JSONObject) {
        p.name = o.optString("name").ifBlank { "proxy" }
        p.type = o.optString("type", "tcp")
        p.localIp = o.optString("localIP", o.optString("localIp", "127.0.0.1"))
        p.localPort = o.optInt("localPort")
        p.remotePort = o.optInt("remotePort")
        p.customDomains = o.optString("customDomains")
        p.subdomain = o.optString("subdomain")
        p.secretKey = o.optString("secretKey")
        if (o.has("useEncryption")) p.useEncryption = o.optBoolean("useEncryption")
        if (o.has("useCompression")) p.useCompression = o.optBoolean("useCompression")
        if (o.has("enabled")) p.enabled = o.optBoolean("enabled")
        o.optString("localPath").takeIf { it.isNotBlank() }?.let { p.localPath = it }
        o.optString("httpUser").takeIf { it.isNotBlank() }?.let { p.httpUser = it }
        o.optString("httpPassword").takeIf { it.isNotBlank() }?.let { p.httpPassword = it }
        o.optString("allowUsers").takeIf { it.isNotBlank() }?.let { p.allowUsers = it }
        o.optJSONObject("healthCheck")?.let { h ->
            p.healthCheck = true
            p.healthCheckType = h.optString("type", "tcp")
            p.healthCheckPath = h.optString("path")
            p.healthCheckTimeout = h.optInt("timeoutSeconds", 3)
            p.healthCheckMaxFailed = h.optInt("maxFailed", 1)
            p.healthCheckInterval = h.optInt("intervalSeconds", 10)
        }
    }

    /** 用内核 parser 校验原文；通过返回 null，失败返回可直接给 AI 的错误文案。 */
    private fun rawError(content: String, fmt: String): String? {
        val dir = File(App.ctx().filesDir, "frp/mcp").apply { mkdirs() }
        val f = File(dir, "mcp-check.$fmt")
        runCatching { f.writeText(content) }.getOrElse { return "临时文件写入失败：${it.message}" }
        // .ini 只有旧内核认识，其它格式用主内核（新版 parser 更严格）
        val k = if (fmt == "ini") Kernel.V53 else Kernel.DEFAULT
        val enabled = Kernels.isEnabled(k)
        val r = if (enabled) FrpcEngine.validate(f.absolutePath, k) else null
        runCatching { f.delete() }
        if (!enabled) return null
        return if (r != null && r.ok) null else "配置校验未通过（${k.id}）：${r?.error ?: "无法解析"}"
    }

    // ---------- 3. update ----------

    private fun updateConfig(a: JSONObject): JSONObject {
        val id = a.optString("serverId").ifBlank { return fail("缺少 serverId") }
        val s = serverById(id) ?: return fail("找不到 serverId=$id 的服务器")
        val content = a.optString("content")
        if (content.isNotBlank()) {
            val fmt = a.optString("format").ifBlank { s.configFormat }.lowercase()
            rawError(content, fmt)?.let { return fail(it) }
            val parsed = ConfigStore.parseConfig(content, "mcp-import.$fmt")
                ?: return fail("配置解析失败：内核没有读出任何内容")
            copyServer(parsed, s)
        }
        a.optJSONObject("patch")?.let { p ->
            if (p.has("name")) s.name = p.optString("name")
            if (p.has("serverAddr")) s.serverAddr = p.optString("serverAddr")
            if (p.has("serverPort")) s.serverPort = p.optInt("serverPort", s.serverPort)
            if (p.has("kernelVersion")) {
                val kv = p.optString("kernelVersion")
                if (!Kernels.isEnabled(Kernel.of(kv))) return fail("内核 $kv 已在设置中关闭")
                s.kernelVersion = kv
            }
            if (p.has("authMethod")) s.authMethod = p.optString("authMethod")
            if (p.has("token")) s.token = p.optString("token")
            if (p.has("user")) s.user = p.optString("user")
            if (p.has("tlsEnable")) s.tlsEnable = p.optBoolean("tlsEnable")
            p.optJSONObject("oidc")?.let { o ->
                if (o.has("clientID")) s.oidcClientID = o.optString("clientID")
                if (o.has("clientSecret")) s.oidcClientSecret = o.optString("clientSecret")
                if (o.has("tokenEndpointURL")) s.oidcTokenEndpointURL = o.optString("tokenEndpointURL")
                if (o.has("audience")) s.oidcAudience = o.optString("audience")
                if (o.has("scope")) s.oidcScope = o.optString("scope")
            }
        }
        a.optString("name").takeIf { it.isNotBlank() }?.let { s.name = it }
        a.optString("setKernel").takeIf { it.isNotBlank() }?.let { kv ->
            if (!Kernels.isEnabled(Kernel.of(kv))) return fail("内核 $kv 已在设置中关闭")
            s.kernelVersion = kv
        }
        a.optBoolean("setEnabled", s.enabled).let { if (a.has("setEnabled")) s.enabled = it }
        a.optJSONArray("setProxies")?.let { arr ->
            val ids = (0 until arr.length()).map { arr.optString(it) }
            val missing = ids.filter { ConfigStore.proxyById(it) == null }
            if (missing.isNotEmpty()) return fail("代理不存在：" + missing.joinToString(", "))
            s.proxyIds.clear()
            s.proxyIds.addAll(ids)
        }
        ConfigStore.save()
        val reloaded = if (AppState.isRunning(id)) AppState.reloadConfig() else false
        val out = serverJson(s, detail = true, withProxies = true)
        out.put("reloaded", reloaded)
        return ok(out.toString(2))
    }

    private fun copyServer(src: ServerCfg, dst: ServerCfg) {
        dst.name = src.name
        dst.serverAddr = src.serverAddr
        dst.serverPort = src.serverPort
        dst.kernelVersion = src.kernelVersion
        dst.authMethod = src.authMethod
        dst.token = src.token
        dst.user = src.user
        dst.clientId = src.clientId
        dst.tlsEnable = src.tlsEnable
        dst.tlsServerName = src.tlsServerName
        dst.protocol = src.protocol
        dst.tcpMux = src.tcpMux
        dst.poolCount = src.poolCount
        dst.heartbeat = src.heartbeat
        dst.oidcClientID = src.oidcClientID
        dst.oidcClientSecret = src.oidcClientSecret
        dst.oidcTokenEndpointURL = src.oidcTokenEndpointURL
        dst.oidcAudience = src.oidcAudience
        dst.oidcScope = src.oidcScope
        dst.oidcExtraParams = src.oidcExtraParams
        dst.customParams = src.customParams
        dst.configFormat = src.configFormat
        dst.rawConfig = src.rawConfig
        dst.proxyIds.clear()
        dst.proxyIds.addAll(src.proxyIds)
        dst.visitors.clear()
        dst.visitors.addAll(src.visitors)
    }

    // ---------- 4. delete ----------

    private fun deleteConfig(a: JSONObject): JSONObject {
        val target = a.optString("target").ifBlank { return fail("缺少 target（server / proxy）") }
        val id = a.optString("id").ifBlank { return fail("缺少 id") }
        if (!a.optBoolean("confirm", false)) {
            return fail("删除需要确认：请带上 confirm=true 重新调用")
        }
        return when (target) {
            "server" -> {
                val s = serverById(id) ?: return fail("找不到 serverId=$id")
                val name = s.name
                AppState.stopServer(id)
                ConfigStore.removeServer(id)
                ok("已删除服务器「$name」（代理仍在全局代理库里，可给其它服务器用）")
            }
            "proxy" -> {
                val p = ConfigStore.proxyById(id) ?: return fail("找不到 proxyId=$id")
                val name = p.name
                val affected = ConfigStore.useCount(id)
                ConfigStore.removeProxy(id)
                ok("已删除代理「$name」，同时从 $affected 台服务器移除")
            }
            else -> fail("target 只能是 server 或 proxy")
        }
    }

    // ---------- 5. test ----------

    private fun testConfig(a: JSONObject): JSONObject {
        val id = a.optString("serverId").ifBlank { return fail("缺少 serverId") }
        val s = serverById(id) ?: return fail("找不到 serverId=$id")
        val mode = a.optString("mode").ifBlank { "probe" }
        if (mode == "validate") {
            val dir = AppState.instanceDir(id)
            val f = ConfigStore.writeServerConfig(s, dir)
            val r = FrpcEngine.validate(f.absolutePath, kernelOf(s))
            return ok(JSONObject()
                .put("mode", "validate").put("ok", r.ok)
                .put("message", r.error ?: "配置通过内核校验")
                .put("kernelVersion", kernelOf(s).id).toString(2))
        }
        val (good, msg) = runBlocking { AppState.probeServer(s) }
        return ok(JSONObject()
            .put("mode", "probe").put("ok", good)
            .put("message", msg)
            .put("kernelVersion", kernelOf(s).id).toString(2))
    }

    // ---------- 6/7. start / stop ----------

    private fun startServer(a: JSONObject): JSONObject {
        if (a.optBoolean("all", false)) {
            AppState.startAll()
            com.w2018.frpmate.service.FrpcService.requestStart(App.ctx())
            return ok("已启动全部已激活服务器")
        }
        val id = a.optString("serverId").ifBlank { return fail("缺少 serverId（或传 all=true）") }
        val s = serverById(id) ?: return fail("找不到 serverId=$id")
        if (!Kernels.isEnabled(kernelOf(s))) {
            return fail("该服务器用的内核 ${kernelOf(s).id} 已在设置中关闭；请换内核或先开启该内核")
        }
        com.w2018.frpmate.service.FrpcService.requestStart(App.ctx())
        // 启动即激活：与首页开关保持一致，否则看门狗会把「未激活」的实例当成不需要运行
        s.enabled = true
        ConfigStore.save()
        AppState.startServer(s)
        return ok("已请求启动「${s.name}」，可用 frp_get_status 查看结果")
    }

    private fun stopServer(a: JSONObject): JSONObject {
        if (a.optBoolean("all", false)) {
            AppState.stopAll()
            com.w2018.frpmate.service.FrpcService.requestStop(App.ctx())
            return ok("已停止全部连接（主动停止后不会被自动重连拉起）")
        }
        val id = a.optString("serverId").ifBlank { return fail("缺少 serverId（或传 all=true）") }
        val s = serverById(id) ?: return fail("找不到 serverId=$id")
        // 「停止」在 app 里的语义 = 取消激活 + 停止实例：只调 stopServer 会被看门狗的自动重连
        // 在 4 秒内重新拉起，AI 会以为命令失败。取消激活同时让首页开关变成关闭态，和 UI 一致。
        s.enabled = false
        ConfigStore.save()
        AppState.stopServer(id)
        return ok("已停止「${s.name}」（已取消激活，不会被自动重连拉起）")
    }

    // ---------- 8. status ----------

    private fun getStatus(a: JSONObject): JSONObject {
        val id = a.optString("serverId").ifBlank { "" }
        fun one(s: ServerCfg): JSONObject {
            val st = AppState.statusOf(s.id)
            return JSONObject()
                .put("id", s.id).put("name", s.name)
                .put("kernelVersion", s.kernelVersion)
                .put("enabled", s.enabled)
                .put("connected", AppState.connectedOf(s.id))
                .put("state", st.state.name.lowercase())
                .put("uptimeSec", st.uptimeSec)
                .put("error", st.error ?: "")
                .put("proxies", JSONArray().also { arr ->
                    st.proxies.forEach { p ->
                        arr.put(JSONObject().put("name", p.name).put("type", p.type)
                            .put("status", p.status).put("err", p.err ?: "").put("remoteAddr", p.remoteAddr ?: ""))
                    }
                })
        }
        if (id.isNotBlank()) {
            val s = serverById(id) ?: return fail("找不到 serverId=$id")
            return ok(one(s).toString(2))
        }
        return ok(JSONObject()
            .put("runningCount", AppState.runningCount())
            .put("connected", AppState.connected())
            .put("servers", JSONArray().also { arr -> ConfigStore.servers.forEach { arr.put(one(it)) } })
            .toString(2))
    }
}