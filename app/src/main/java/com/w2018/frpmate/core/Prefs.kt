package com.w2018.frpmate.core

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf

/**
 * 应用设置（轻量键值）。配置库见 [ConfigStore]。
 *
 * 所有字段都挂在 Compose 可观察状态上：UI 写入后立即重组，
 * 不需要调用方额外 refresh；写入同时落盘到 SharedPreferences。
 */
object Prefs {
    const val FILE = "frpmate_prefs"
    private lateinit var sp: SharedPreferences

    private val bStates = HashMap<String, MutableState<Boolean>>()
    private val sStates = HashMap<String, MutableState<String>>()
    private val iStates = HashMap<String, MutableState<Int>>()
    private val lStates = HashMap<String, MutableState<Long>>()

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        // 旧版「省电模式」布尔开关迁移为「智能省电」总开关：老用户观感不变，仍按电量自动省电
        if (!sp.contains("power_tier") && sp.getBoolean("power_save", false)) {
            sp.edit().putBoolean("tier_auto", true).apply()
        }
        // 日志页默认筛选调整：旧默认是「精简 + 换行」开启，新默认只保留等级「全部」。
        // 做一次性迁移，让已安装用户也切到新默认；之后用户手动改动仍会被记住。
        if (!sp.contains("logs_default_v3")) {
            sp.edit()
                .putBoolean("log_compact", false)
                .putBoolean("log_wrap", false)
                .putBoolean("log_desc", false)
                .putBoolean("logs_default_v3", true)
                .apply()
        }
    }

    /** 清空内存缓存，让后续读取重新从 SharedPreferences 取值（恢复旧版整包 xml 后用）。 */
    fun reread() {
        bStates.clear()
        sStates.clear()
        iStates.clear()
        lStates.clear()
    }

    private fun b(key: String, def: Boolean): MutableState<Boolean> =
        bStates.getOrPut(key) { mutableStateOf(sp.getBoolean(key, def)) }

    private fun s(key: String, def: String): MutableState<String> =
        sStates.getOrPut(key) { mutableStateOf(sp.getString(key, def) ?: def) }

    private fun i(key: String, def: Int): MutableState<Int> =
        iStates.getOrPut(key) { mutableStateOf(sp.getInt(key, def)) }

    private fun l(key: String, def: Long): MutableState<Long> =
        lStates.getOrPut(key) { mutableStateOf(sp.getLong(key, def)) }

    // ---------- 服务器 / 传输 ----------
    var serverAddr: String
        get() = s("server_addr", "").value
        set(v) { s("server_addr", "").value = v; sp.edit().putString("server_addr", v).apply() }

    var serverPort: Int
        get() = i("server_port", 7000).value
        set(v) { i("server_port", 7000).value = v; sp.edit().putInt("server_port", v).apply() }

    var authMethod: String
        get() = s("auth_method", "token").value
        set(v) { s("auth_method", "token").value = v; sp.edit().putString("auth_method", v).apply() }

    var token: String
        get() = s("token", "").value
        set(v) { s("token", "").value = v; sp.edit().putString("token", v).apply() }

    var logLevel: String
        get() = s("log_level", "info").value
        set(v) { s("log_level", "info").value = v; sp.edit().putString("log_level", v).apply() }

    var tlsEnable: Boolean
        get() = b("tls_enable", true).value
        set(v) { b("tls_enable", true).value = v; sp.edit().putBoolean("tls_enable", v).apply() }

    var protocol: String
        get() = s("protocol", "tcp").value
        set(v) { s("protocol", "tcp").value = v; sp.edit().putString("protocol", v).apply() }

    // ---------- 运行 ----------
    var autoStart: Boolean
        get() = b("auto_start", false).value
        set(v) { b("auto_start", false).value = v; sp.edit().putBoolean("auto_start", v).apply() }

    var keepAlive: Boolean
        get() = b("keep_alive", true).value
        set(v) { b("keep_alive", true).value = v; sp.edit().putBoolean("keep_alive", v).apply() }

    var reconnect: Boolean
        get() = b("reconnect", true).value
        set(v) { b("reconnect", true).value = v; sp.edit().putBoolean("reconnect", v).apply() }

    // ---------- 智能省电（内部三档，用户只看到 tierAuto 一个开关） ----------
    /** 内部实际生效档位 1/2/3，由电量自动驱动，用户不直接设置。 */
    var powerTier: Int
        get() = i("power_tier", 1).value
        set(v) { i("power_tier", 1).value = v; sp.edit().putInt("power_tier", v).apply() }

    /** 「智能省电」总开关（用户唯一可见的开关）：开启后按电量自动升降档。 */
    var tierAuto: Boolean
        get() = b("tier_auto", false).value
        set(v) { b("tier_auto", false).value = v; sp.edit().putBoolean("tier_auto", v).apply() }

    /** 待用户确认「进入极限省电（暂停 frp）」。 */
    var pendingTierPrompt: Boolean
        get() = b("pending_tier_prompt", false).value
        set(v) { b("pending_tier_prompt", false).value = v; sp.edit().putBoolean("pending_tier_prompt", v).apply() }

    /** 上次弹「进入极限」确认的时间，防骚扰。 */
    var lastTierPromptAt: Long
        get() = l("last_tier_prompt_at", 0L).value
        set(v) { l("last_tier_prompt_at", 0L).value = v; sp.edit().putLong("last_tier_prompt_at", v).apply() }

    /** 兼容旧读取点：省电语义 = 智能省电已开启。 */
    val powerSave: Boolean get() = tierAuto

    // ---------- 通知 ----------
    /** 通知样式：big | inbox | compact */
    var notifyStyle: String
        get() = s("notify_style", "big").value
        set(v) { s("notify_style", "big").value = v; sp.edit().putString("notify_style", v).apply() }

    /** 通知级别：low | default | high */
    var notifyLevel: String
        get() = s("notify_level", "default").value
        set(v) { s("notify_level", "default").value = v; sp.edit().putString("notify_level", v).apply() }

    var notifyEnabled: Boolean
        get() = b("notify_enabled", true).value
        set(v) { b("notify_enabled", true).value = v; sp.edit().putBoolean("notify_enabled", v).apply() }

    var notifyShowServer: Boolean
        get() = b("nf_server", true).value
        set(v) { b("nf_server", true).value = v; sp.edit().putBoolean("nf_server", v).apply() }

    var notifyShowUptime: Boolean
        get() = b("nf_uptime", true).value
        set(v) { b("nf_uptime", true).value = v; sp.edit().putBoolean("nf_uptime", v).apply() }

    var notifyShowTraffic: Boolean
        get() = b("nf_traffic", true).value
        set(v) { b("nf_traffic", true).value = v; sp.edit().putBoolean("nf_traffic", v).apply() }

    var notifyShowProxies: Boolean
        get() = b("nf_proxies", true).value
        set(v) { b("nf_proxies", true).value = v; sp.edit().putBoolean("nf_proxies", v).apply() }

    var notifySound: Boolean
        get() = b("nf_sound", true).value
        set(v) { b("nf_sound", true).value = v; sp.edit().putBoolean("nf_sound", v).apply() }

    var notifyVibrate: Boolean
        get() = b("nf_vibrate", false).value
        set(v) { b("nf_vibrate", false).value = v; sp.edit().putBoolean("nf_vibrate", v).apply() }

    var notifyRunningOnly: Boolean
        get() = b("nf_running_only", false).value
        set(v) { b("nf_running_only", false).value = v; sp.edit().putBoolean("nf_running_only", v).apply() }

    // ---------- 外观 ----------
    var darkTheme: Boolean
        get() = b("dark_theme", false).value
        set(v) { b("dark_theme", false).value = v; sp.edit().putBoolean("dark_theme", v).apply() }

    /** 日志页：长行是否自动换行（默认关闭=单行显示，需横向拖动查看超出部分）。 */
    var logWrap: Boolean
        get() = b("log_wrap", false).value
        set(v) { b("log_wrap", false).value = v; sp.edit().putBoolean("log_wrap", v).apply() }

    /** 日志页：精简模式（隐藏源码位置与运行 ID 等噪声，默认关闭=显示完整日志）。 */
    var logCompact: Boolean
        get() = b("log_compact", false).value
        set(v) { b("log_compact", false).value = v; sp.edit().putBoolean("log_compact", v).apply() }

    /** 日志页：倒序显示（最新在最上）。默认关闭=按时间正序（与截图一致的「全部」以外全灰默认）。 */
    var logDesc: Boolean
        get() = b("log_desc", false).value
        set(v) { b("log_desc", false).value = v; sp.edit().putBoolean("log_desc", v).apply() }

    // ---------- 合规 / 更新 / 通知细节 ----------
    /** 首次使用必须同意隐私政策与免责声明后才能进入主界面。 */
    var consentAccepted: Boolean
        get() = b("consent_accepted", false).value
        set(v) { b("consent_accepted", false).value = v; sp.edit().putBoolean("consent_accepted", v).apply() }

    /** 是否已经引导过「忽略电池优化」，避免每次开启常驻都弹系统页。 */
    var batteryAsked: Boolean
        get() = b("battery_asked", false).value
        set(v) { b("battery_asked", false).value = v; sp.edit().putBoolean("battery_asked", v).apply() }
    /** 界面语言：当前只提供简体中文，保留字段便于以后扩展。 */
    var language: String
        get() = s("language", "zh-CN").value
        set(v) { s("language", "zh-CN").value = v; sp.edit().putString("language", v).apply() }

    /** 通知操作按钮：复制地址 / 打开应用；「断开·启动」始终存在。 */
    var notifyActionCopy: Boolean
        get() = b("notify_action_copy", true).value
        set(v) { b("notify_action_copy", true).value = v; sp.edit().putBoolean("notify_action_copy", v).apply() }

    var notifyActionOpen: Boolean
        get() = b("notify_action_open", true).value
        set(v) { b("notify_action_open", true).value = v; sp.edit().putBoolean("notify_action_open", v).apply() }

    /**
     * 启用的内核（逗号分隔的 Kernel.id）。两个内核各跑在独立进程里，因此可以同时启用；
     * 至少保留一个，改这项后需要重启应用才会按新进程布局加载。
     */
    var enabledKernels: String
        get() = s("enabled_kernels", "v0.72.0,v0.53.2").value
        set(v) { s("enabled_kernels", "v0.72.0,v0.53.2").value = v; sp.edit().putString("enabled_kernels", v).apply() }

    /** 上次检查更新时间 / 发现的最新版本。 */
    var lastUpdateCheck: Long
        get() = l("last_update_check", 0L).value
        set(v) { l("last_update_check", 0L).value = v; sp.edit().putLong("last_update_check", v).apply() }

    var latestVersion: String
        get() = s("latest_version", "").value
        set(v) { s("latest_version", "").value = v; sp.edit().putString("latest_version", v).apply() }

    var latestReleaseUrl: String
        get() = s("latest_release_url", "").value
        set(v) { s("latest_release_url", "").value = v; sp.edit().putString("latest_release_url", v).apply() }

    // ---------- 备份分组 ----------
    /**
     * 备份/恢复用的设置分组。**新增设置项必须登记到这里的某个组**，否则备份不会包含它。
     * 组名同时是界面上的勾选项与 zip 里的键名。
     */
    val BACKUP_GROUPS: LinkedHashMap<String, List<String>> = linkedMapOf(
        "run" to listOf("auto_start", "keep_alive", "reconnect", "tier_auto"),
        "kernel" to listOf("enabled_kernels"),
        "notify" to listOf(
            "notify_style", "notify_level", "notify_enabled",
            "nf_server", "nf_uptime", "nf_traffic", "nf_proxies",
            "nf_sound", "nf_vibrate", "nf_running_only",
            "notify_action_copy", "notify_action_open",
        ),
        "ui" to listOf("dark_theme", "log_wrap", "log_compact", "log_desc", "language"),
        "mcp" to listOf("mcp_enabled", "mcp_port", "mcp_lan", "mcp_token"),
        "backup" to listOf(
            "dav_url", "dav_user", "dav_pass", "dav_dir",
            "auto_backup", "backup_freq", "backup_wifi_only", "backup_keep",
        ),
    )

    /** 分组的中文名（界面展示用）。 */
    val BACKUP_GROUP_NAMES: Map<String, String> = linkedMapOf(
        "run" to "运行设置（自启/常驻/重连/智能省电）",
        "kernel" to "内核设置（启用的 frp 内核）",
        "notify" to "通知设置（样式/级别/内容/声音/动作）",
        "ui" to "界面设置（主题/日志显示/语言）",
        "mcp" to "MCP 工具设置（开关/端口/局域网/密钥）",
        "backup" to "备份设置（WebDAV 地址与自动备份）",
    )

    /** 分组的默认值：从未被写过的键也要导出，否则备份里缺项、恢复时就等于没覆盖。 */
    val BACKUP_DEFAULTS: Map<String, Any> = mapOf(
        "auto_start" to false, "keep_alive" to true, "reconnect" to true, "tier_auto" to false,
        "enabled_kernels" to "v0.72.0,v0.53.2",
        "notify_style" to "big", "notify_level" to "default", "notify_enabled" to true,
        "nf_server" to true, "nf_uptime" to true, "nf_traffic" to true, "nf_proxies" to true,
        "nf_sound" to true, "nf_vibrate" to false, "nf_running_only" to false,
        "notify_action_copy" to true, "notify_action_open" to true,
        "dark_theme" to false, "log_wrap" to true, "log_compact" to true, "log_desc" to true,
        "language" to "zh-CN",
        "mcp_enabled" to false, "mcp_port" to 5678, "mcp_lan" to false, "mcp_token" to "",
        "dav_url" to "https://dav.jianguoyun.com/dav/", "dav_user" to "", "dav_pass" to "",
        "dav_dir" to "frpmate", "auto_backup" to true, "backup_freq" to "daily",
        "backup_wifi_only" to true, "backup_keep" to 5,
    )

    /** 导出指定分组的当前值（直接读 SharedPreferences，保证拿到最新写入值）。 */
    fun exportGroups(groups: Collection<String>): org.json.JSONObject {
        val out = org.json.JSONObject()
        BACKUP_GROUPS.forEach { (g, keys) ->
            if (groups.contains(g)) {
                val one = org.json.JSONObject()
                keys.forEach { k -> one.put(k, sp.all[k] ?: BACKUP_DEFAULTS[k] ?: return@forEach) }
                out.put(g, one)
            }
        }
        return out
    }

    /** 把导出的分组值写回本机（同时刷新内存状态，界面立即更新）。返回写入的键数量。 */
    fun importGroups(root: org.json.JSONObject): Int {
        var n = 0
        val groups = root.keys().asSequence().toList()
        groups.forEach { g ->
            val one = root.optJSONObject(g) ?: return@forEach
            val keys = BACKUP_GROUPS[g] ?: return@forEach
            keys.forEach { k ->
                if (!one.has(k)) return@forEach
                if (applyRaw(k, one.get(k))) n++
            }
        }
        return n
    }

    private fun applyRaw(key: String, v: Any?): Boolean {
        val e = sp.edit()
        when (v) {
            is Boolean -> e.putBoolean(key, v)
            is Number -> {
                val d = v.toDouble()
                if (d == d.toInt().toDouble()) e.putInt(key, v.toInt()) else e.putLong(key, v.toLong())
            }
            is String -> e.putString(key, v)
            else -> return false
        }
        e.apply()
        bStates[key]?.let { if (v is Boolean) it.value = v }
        sStates[key]?.let { if (v is String) it.value = v }
        iStates[key]?.let { if (v is Number) it.value = v.toInt() }
        lStates[key]?.let { if (v is Number) it.value = v.toLong() }
        return true
    }

    // ---------- WebDAV 备份 ----------
    var davUrl: String
        get() = s("dav_url", "https://dav.jianguoyun.com/dav/").value
        set(v) { s("dav_url", "https://dav.jianguoyun.com/dav/").value = v; sp.edit().putString("dav_url", v).apply() }

    var davUser: String
        get() = s("dav_user", "").value
        set(v) { s("dav_user", "").value = v; sp.edit().putString("dav_user", v).apply() }

    var davPass: String
        get() = s("dav_pass", "").value
        set(v) { s("dav_pass", "").value = v; sp.edit().putString("dav_pass", v).apply() }

    var davDir: String
        get() = s("dav_dir", "frpmate").value
        set(v) { s("dav_dir", "frpmate").value = v; sp.edit().putString("dav_dir", v).apply() }

    var autoBackup: Boolean
        get() = b("auto_backup", true).value
        set(v) { b("auto_backup", true).value = v; sp.edit().putBoolean("auto_backup", v).apply() }

    /** daily | weekly | change */
    var backupFreq: String
        get() = s("backup_freq", "daily").value
        set(v) { s("backup_freq", "daily").value = v; sp.edit().putString("backup_freq", v).apply() }

    var backupWifiOnly: Boolean
        get() = b("backup_wifi_only", true).value
        set(v) { b("backup_wifi_only", true).value = v; sp.edit().putBoolean("backup_wifi_only", v).apply() }

    var backupKeep: Int
        get() = i("backup_keep", 5).value
        set(v) { i("backup_keep", 5).value = v; sp.edit().putInt("backup_keep", v).apply() }

    var lastBackupAt: Long
        get() = l("last_backup_at", 0L).value
        set(v) { l("last_backup_at", 0L).value = v; sp.edit().putLong("last_backup_at", v).apply() }

    // ---------- MCP 工具服务 ----------
    /** MCP 总开关：关闭时不监听任何端口。 */
    var mcpEnabled: Boolean
        get() = b("mcp_enabled", false).value
        set(v) { b("mcp_enabled", false).value = v; sp.edit().putBoolean("mcp_enabled", v).apply() }

    var mcpPort: Int
        get() = i("mcp_port", 5678).value
        set(v) { i("mcp_port", 5678).value = v; sp.edit().putInt("mcp_port", v).apply() }

    /** 是否允许局域网访问（默认只监听 127.0.0.1）。 */
    var mcpLan: Boolean
        get() = b("mcp_lan", false).value
        set(v) { b("mcp_lan", false).value = v; sp.edit().putBoolean("mcp_lan", v).apply() }

    /** Bearer 密钥；空表示不校验（不建议）。 */
    var mcpToken: String
        get() = s("mcp_token", "").value
        set(v) { s("mcp_token", "").value = v; sp.edit().putString("mcp_token", v).apply() }
}