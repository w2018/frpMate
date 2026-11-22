package com.w2018.frpmate.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.w2018.frpmate.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 日志一行：time 已转本机时区；src=源码位置；tag=运行 ID；server=所属服务器名（多实例合并日志时用于筛选）；msg=正文。 */
data class LogLine(
    val time: String,
    val level: String,
    val msg: String,
    val src: String = "",
    val tag: String = "",
    val server: String = "",
)

/**
 * 全局运行状态（多实例）：每台「已激活」的服务器各跑一个 frpc 实例，互不影响。
 * statusMap: serverId -> 该实例状态；kernels: serverId -> 该实例使用的内核。
 * 所有 UI 只读这里的状态；写操作统一走 startServer/stopServer。
 */
object AppState {

    /** 每台服务器实例的运行状态。 */
    var statusMap by mutableStateOf<Map<String, EngineStatus>>(emptyMap())
        private set

    /** 每台服务器实例的连接超时标记。 */
    var timeouts by mutableStateOf<Map<String, Boolean>>(emptyMap())
        private set

    /** 每台服务器实例使用的内核（start 时记录）。 */
    private var kernels = HashMap<String, Kernel>()

    /** 每台服务器最近一次尝试启动的时间，用于失败退避，避免连接风暴。 */
    private var retryAt = HashMap<String, Long>()
    private var failCount = HashMap<String, Int>()

    /** 每台「正在跑但没连上」的实例从什么时候开始卡住（用于卡死重建）。 */
    private var disconnectedSince = HashMap<String, Long>()

    /** 供其它屏展示的「主」服务器内核（优先激活的第一台）。 */
    var kernel by mutableStateOf(Kernel.of(ConfigStore.active()?.kernelVersion))
        private set

    var saverPaused by mutableStateOf(false)
        internal set

    /** 用户主动「一键全部停止」后置 true：暂停看门狗/自动重连/退避拉起，直到用户再次手动启动。 */
    var userStopped by mutableStateOf(false)
        private set

    var busy by mutableStateOf(false)
        private set
    var logs by mutableStateOf<List<LogLine>>(emptyList())
        private set
    var lastError by mutableStateOf<String?>(null)
        private set

    private var opSeq = 0

    // ---- 单实例时间解析常量 ----
    private val LOG_TS = java.time.format.DateTimeFormatterBuilder()
        .appendPattern("yyyy-MM-dd HH:mm:ss")
        .optionalStart()
        .appendFraction(java.time.temporal.ChronoField.NANO_OF_SECOND, 0, 9, true)
        .optionalEnd()
        .toFormatter()
    private val LOG_OUT = java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
    private val LOG_OUT_SEC = java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss")

    private val LOG_LINE = Regex("""^(\d{4}[-/]\d{2}[-/]\d{2}[ T]\d{2}:\d{2}:\d{2}(?:\.\d+)?)\s+\[([A-Z])\]\s+(?:\[([^\]]*\.go:\d+)\]\s+)?(?:\[([0-9a-fA-F]{8,32})\]\s+)?(.*)$""")
    private val SRC_RE = Regex("""^\[([^\]]+\.[a-z]+:\d+)\]\s*(.*)$""")
    private val TAG_RE = Regex("""^\[([0-9a-fA-F]{8,32})\]\s*(.*)$""")

    // ---------------- 多实例查询 ----------------

    fun statusOf(id: String): EngineStatus = statusMap[id] ?: EngineStatus.stopped()
    fun kernelOf(id: String): Kernel = kernels[id] ?: Kernel.of(ConfigStore.servers.firstOrNull { it.id == id }?.kernelVersion)
    fun isRunning(id: String): Boolean = statusOf(id).isActive
    fun connectedOf(id: String): Boolean = isConnected(statusOf(id))

    /** 是否已真正登录：有代理时要求至少一个 online；无代理时退化为内核运行中。 */
    private fun isConnected(st: EngineStatus): Boolean {
        if (st.state != EngineState.RUNNING) return false
        val px = st.proxies
        return px.isEmpty() || px.any { it.status.equals("online", true) }
    }
    fun timedOutOf(id: String): Boolean = timeouts[id] ?: false

    fun linkStateOf(id: String): EngineState {
        val base = if (statusOf(id).state == EngineState.RUNNING && !connectedOf(id)) EngineState.STARTING else statusOf(id).state
        return if (base == EngineState.STARTING && timedOutOf(id)) EngineState.ERROR else base
    }

    /** 任意一台在跑。 */
    val running: Boolean get() = statusMap.values.any { it.isActive }
    fun connected(): Boolean = statusMap.entries.any { isConnected(it.value) }

    /** 正在运行（或启动中）的服务器数量。 */
    fun runningCount(): Int = statusMap.values.count { it.isActive }

    /** 主状态（供通知等聚合展示）：优先第一台在跑的，否则第一台已激活的，否则空。 */
    val status: EngineStatus
        get() {
            val list = ConfigStore.servers
            val runId = list.firstOrNull { isRunning(it.id) }?.id
            val primary = runId ?: list.firstOrNull { it.enabled }?.id ?: list.firstOrNull()?.id
            return if (primary == null) EngineStatus.stopped() else statusOf(primary)
        }

    fun versionText(): String {
        val v = status.version.trim()
        if (v.isNotEmpty() && status.isActive) return "v" + v.removePrefix("v")
        return Kernel.of(ConfigStore.active()?.kernelVersion).id
    }

    fun serverText(): String {
        val s = ConfigStore.active()
        return if (s == null) "未配置服务器" else "${s.serverAddr}:${s.serverPort} · ${s.authMethod}"
    }

    fun uptimeSec(): Long = status.uptimeSec
    fun uptimeText(): String {
        val s = uptimeSec(); val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
        return "%02d:%02d:%02d".format(h, m, sec)
    }

    fun linkState(): EngineState = linkStateOf(
        ConfigStore.servers.firstOrNull { isRunning(it.id) }?.id
            ?: ConfigStore.servers.firstOrNull { it.enabled }?.id
            ?: ConfigStore.servers.firstOrNull()?.id ?: ""
    )

    val timedOut: Boolean
        get() {
            val id = ConfigStore.servers.firstOrNull { isRunning(it.id) }?.id ?: return false
            return timedOutOf(id)
        }

    fun workDir(): File = File(App.ctx().filesDir, "frp").apply { mkdirs() }
    fun instanceDir(serverId: String): File = File(workDir(), "inst/" + serverId.ifBlank { "default" }).apply { mkdirs() }
    fun logsDir(): File = File(workDir(), "logs").apply { mkdirs() }
    fun logDirFor(serverId: String): File = logsDir()

    // ---------------- 启动 / 停止 ----------------

    /** 启动一台服务器对应的 frpc 实例。 */
    /** 正在启动中的实例（避免 startAll 与 maintain 同时重复启动同一台）。 */
    private val starting = java.util.Collections.synchronizedSet(java.util.HashSet<String>())

    /** 每次 stop 递增，用于让「正在启动中」的协程在返回后放弃把自己的状态改回 RUNNING。 */
    private val epochs = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private fun epochOf(id: String): Int = epochs[id] ?: 0
    private fun bumpEpoch(id: String) { epochs[id] = epochOf(id) + 1 }

    fun startServer(s: ServerCfg) {
        // 任何一次「启动」都视为用户重新启用，解除一键停止的锁定
        userStopped = false
        // 正在启动或已在运行则跳过，避免重复拉起（会看到重复的 try to connect 日志）
        if (!starting.add(s.id)) return
        if (isRunning(s.id) && !timedOutOf(s.id)) { starting.remove(s.id); return }
        val myEpoch = epochOf(s.id)
        val k = Kernel.of(s.kernelVersion)
        kernels[s.id] = k
        kernel = k
        App.scope.launch {
            try {
                if (!Kernels.load(k)) {
                    setStatus(s.id, EngineStatus(EngineState.ERROR, "", 0L, "内核 ${k.id} 加载失败: ${Kernels.loadError(k)}", emptyList()))
                    return@launch
                }
                runCatching { FrpcEngine.stop(s.id, k) }
                val dir = instanceDir(s.id)
                val cfg = ConfigStore.writeServerConfig(s, dir)
                setStatus(s.id, EngineStatus(EngineState.STARTING, "", 0L, null, emptyList()))
                val r = FrpcEngine.start(s.id, s.name, cfg.absolutePath, logsDir().absolutePath, k)
                android.util.Log.i("Frp2A", "start ${s.name} ok=${r.ok} err=${r.error}")
                if (epochOf(s.id) != myEpoch) {
                    runCatching { FrpcEngine.stop(s.id, k) }
                    setStatus(s.id, EngineStatus.stopped())
                    return@launch
                }
                if (!r.ok) lastError = r.error
                setStatus(s.id, EngineStatus(if (r.ok) EngineState.RUNNING else EngineState.ERROR, r.version, 0L, r.error, emptyList()))
                if (!r.ok) failCount[s.id] = (failCount[s.id] ?: 0) + 1
                refreshLogs()
            } finally {
                starting.remove(s.id)
            }
        }
    }

    /**
     * 完整连通性检测：用服务器自身的 common 配置（含鉴权、TLS 等）**不带任何代理**去真实登录 frps，
     * 通过内核日志判断是否 login success，而不是只探测端口是否开放。
     */
    suspend fun probeServer(s: ServerCfg): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val k = Kernel.of(s.kernelVersion)
        if (!Kernels.load(k)) {
            return@withContext false to ("无法加载内核 ${k.id}：" + (Kernels.loadError(k) ?: "未知原因"))
        }
        val dir = File(workDir(), "probe").apply { mkdirs() }
        val cfgFile = File(dir, "frpc.toml")
        try {
            cfgFile.writeText(ConfigStore.probeConfigText(s))
        } catch (t: Throwable) {
            return@withContext false to ("生成探测配置失败：" + (t.message ?: t.toString()))
        }
        val logDir = logsDir().apply { mkdirs() }
        val logFile = File(logDir, "frpc.log")
        val from = if (logFile.exists()) logFile.length() else 0L
        val id = "__probe__"
        runCatching { FrpcEngine.stop(id, k) }
        val r = FrpcEngine.start(id, "probe", cfgFile.absolutePath, logDir.absolutePath, k)
        if (!r.ok) return@withContext false to ("启动探测失败：" + (r.error ?: "未知"))
        var result: Pair<Boolean, String>? = null
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            delay(400)
            val txt = readNewText(logFile, from)
            if (txt.contains("login to server success", true)) {
                result = true to "连接成功：已登录服务器，鉴权通过（未携带代理）"
                break
            }
            val errKey = listOf(
                "login to server failed", "authentication failed", "authorization failed",
                "token in login doesn't match", "connect to server error", "dial tcp",
                "no such host", "connection refused", "i/o timeout", "timeout",
            ).firstOrNull { txt.contains(it, true) }
            if (errKey != null) {
                val line = txt.lines().firstOrNull { it.contains(errKey, true) }?.trim() ?: errKey
                result = false to "连接失败：$line"
                break
            }
            val st = FrpcEngine.status(id, k)
            if (st.state == EngineState.ERROR) {
                result = false to ("连接失败：" + (st.error ?: "内核返回错误"))
                break
            }
        }
        runCatching { FrpcEngine.stop(id, k) }
        result ?: (false to "连接超时：10 秒内未收到服务器的登录结果")
    }

    /** 读取日志文件 from 偏移之后新增的文本。 */
    private fun readNewText(f: File, from: Long): String = runCatching {
        if (!f.exists()) return ""
        java.io.RandomAccessFile(f, "r").use { raf ->
            val start = from.coerceAtMost(raf.length())
            val len = (raf.length() - start).toInt().coerceAtLeast(0)
            if (len == 0) return ""
            val buf = ByteArray(len)
            raf.seek(start)
            raf.readFully(buf)
            String(buf)
        }
    }.getOrDefault("")

    fun stopServer(id: String) {
        bumpEpoch(id)
        starting.remove(id)
        val k = kernelOf(id)
        App.scope.launch {
            runCatching { FrpcEngine.stop(id, k) }
            setStatus(id, EngineStatus.stopped())
            timeouts = timeouts + (id to false)
        }
    }

    /** 启动全部「已激活」的服务器。 */
    fun startAll() {
        saverPaused = false
        ConfigStore.servers.filter { it.enabled }.forEach { startServer(it) }
    }

    /** 停止全部实例。 */
    fun stopAll() {
        // 用户主动全部停止：锁定，禁止看门狗/自动重连/退避再拉起
        userStopped = true
        // 一次点击就彻底停下：作废所有「启动中」协程，清空排队/退避，状态立即置为已停止
        starting.clear()
        ConfigStore.servers.forEach { bumpEpoch(it.id) }
        retryAt.clear()
        failCount.clear()
        startAtMap.clear()
        saverPaused = false
        val ids = (statusMap.keys + ConfigStore.servers.map { it.id }).toSet()
        statusMap = statusMap + ids.associateWith { EngineStatus.stopped() }
        timeouts = emptyMap()
        App.scope.launch {
            runCatching { FrpcEngine.stopAll() }
            statusMap = (statusMap.keys + ConfigStore.servers.map { it.id }).associateWith { EngineStatus.stopped() }
            timeouts = emptyMap()
        }
    }

    /** 兼容旧调用：启动（= 启动全部已激活）。 */
    fun start() = startAll()
    /** 兼容旧调用：停止全部。 */
    fun stop() = stopAll()

    /** 智能省电·极限档：暂停所有实例（保留 paused 标记，不做自动重连）。 */
    fun suspendAll() {
        saverPaused = true
        stopAll()
    }

    /** 从暂停恢复：重新启动所有已激活服务器。 */
    fun resumeAll() {
        if (!saverPaused) return
        saverPaused = false
        startAll()
    }

    // ---------------- 刷新 ----------------

    fun setStatus(id: String, st: EngineStatus) {
        statusMap = statusMap + (id to st)
        // 超时判定
        val now = System.currentTimeMillis()
        val curTimeout = timeouts[id] ?: false
        if (st.state == EngineState.STOPPED || st.state == EngineState.ERROR || isConnected(st)) {
            if (curTimeout) timeouts = timeouts + (id to false)
        } else if (st.state == EngineState.RUNNING || st.state == EngineState.STARTING) {
            val prev = statusMap[id]
            val startAt = if (prev == null || !prev.isActive) now else (startAtMap[id] ?: now)
            startAtMap[id] = startAt
            val to = now - startAt > 20_000L
            if (to != curTimeout) timeouts = timeouts + (id to to)
        }
    }

    private var startAtMap = HashMap<String, Long>()

    /** 拉取所有实例的状态并做自动重连/退避。 */
    fun refresh() {
        ConfigStore.servers.filter { it.enabled || isRunning(it.id) || statusMap.containsKey(it.id) }.forEach { s ->
            val k = kernelOf(s.id)
            val st = FrpcEngine.status(s.id, k)
            val prev = statusMap[s.id]
            // 连上了：清零退避；已连上后掉线：计一次失败，让自动重连退避逐步拉长，避免重连风暴
            if (isConnected(st)) {
                failCount[s.id] = 0
                retryAt.remove(s.id)
            } else if (st.state != EngineState.RUNNING && (prev?.state == EngineState.RUNNING || prev?.state == EngineState.STARTING)) {
                failCount[s.id] = (failCount[s.id] ?: 0) + 1
            }
            setStatus(s.id, st)
            if (st.state == EngineState.STOPPED || st.state == EngineState.ERROR) {
                startAtMap.remove(s.id)
            }
        }
    }

    /** 每秒由前台服务调用：刷新 + 对已激活但没在跑的实例按退避自动重启。 */
    fun maintain() {
        refresh()
        if (userStopped) return // 用户主动停止后不再自动拉起
        if (saverPaused) return
        val now = System.currentTimeMillis()
        ConfigStore.servers.filter { it.enabled }.forEach { s ->
            val st = statusOf(s.id)
            if (starting.contains(s.id)) return@forEach

            // ① 已连接：不需要重试；同时清掉「未连接起始时间」
            if (isConnected(st)) {
                retryAt.remove(s.id)
                failCount.remove(s.id)
                disconnectedSince.remove(s.id)
                return@forEach
            }

            // ② 实例还在跑但没连上（典型：i/o deadline reached 之后会话卡死）
            //    持续卡住超过 STUCK_MS 就整体 stop+start 重建会话——这正是「手动重连」做的事。
            if (st.isActive) {
                val since = disconnectedSince.getOrPut(s.id) { now }
                if (now - since >= STUCK_MS) {
                    disconnectedSince[s.id] = now
                    restartServer(s)
                }
                return@forEach
            }

            // ③ 实例没在跑：按退避自动重启。
            //    注意：这里**不再永久放弃**（旧逻辑 fc>6 就彻底停手，手机一通电话就再也连不回来）。
            disconnectedSince.remove(s.id)
            val fc = failCount[s.id] ?: 0
            val wait = minOf(300_000L, 4_000L * (1L shl minOf(fc, 7)))
            val next = retryAt[s.id] ?: 0L
            if (now >= next) {
                retryAt[s.id] = now + wait
                failCount[s.id] = fc + 1
                startServer(s)
            }
        }
    }

    /** 会话卡死判定阈值：运行中但超过这个时间仍未连上，就重建实例。 */
    private val STUCK_MS = 45_000L

    /** 停止后立刻重新启动（用于卡死会话恢复）。 */
    fun restartServer(s: ServerCfg) {
        val k = kernelOf(s.id)
        runCatching { FrpcEngine.stop(s.id, k) }
        stopServer(s.id)
        starting.remove(s.id)
        retryAt.remove(s.id)
        startServer(s)
    }

    /**
     * 网络发生变化（切换 Wi-Fi/移动网络、通话后短暂断网恢复）时调用：
     * 清空所有退避与失败计数，并对「已激活但没连上的」实例立即重试（运行中卡死的则重建）。
     */
    fun onNetworkChanged() {
        failCount.clear()
        retryAt.clear()
        if (userStopped || saverPaused) return
        ConfigStore.servers.filter { it.enabled }.forEach { s ->
            if (isConnected(statusOf(s.id))) return@forEach
            if (isRunning(s.id)) restartServer(s) else startServer(s)
        }
    }

    /** 手动重试（清除挂起/退避）。 */
    fun retryServer(s: ServerCfg) {
        failCount[s.id] = 0
        retryAt.remove(s.id)
        disconnectedSince.remove(s.id)
        startServer(s)
    }

    /** 热更新：对所有在跑的实例 reload。 */
    fun reloadConfig(): Boolean = reloadServers(ConfigStore.servers.filter { isRunning(it.id) }.map { it.id })

    /**
     * 只热重载指定服务器（在跑的那些）。
     * 用于：代理页开关某代理后，让「引用了这个代理」的服务器立刻按新配置生效（相当于关掉该代理）。
     */
    fun reloadServers(ids: Collection<String>): Boolean {
        if (ids.isEmpty()) return true
        var ok = true
        val set = ids.toHashSet()
        ConfigStore.servers.filter { set.contains(it.id) && isRunning(it.id) }.forEach { s ->
            val k = kernelOf(s.id)
            val cfg = ConfigStore.writeServerConfig(s, instanceDir(s.id))
            val r = FrpcEngine.reload(s.id, cfg.absolutePath, k)
            if (!r.ok) { ok = false; lastError = r.error }
        }
        return ok
    }

    // ---------------- 日志 ----------------

    var logServer by mutableStateOf("")
        private set

    fun selectLogServer(id: String) {
        logServer = id
        refreshLogs()
    }

    /** 可筛选的服务器（有名字的都列出来，合并日志里按名字匹配）。 */
    fun serversWithLogs(): List<Pair<String, String>> =
        ConfigStore.servers.map { it.id to it.name }

    fun clearLogs() {
        val f = File(logsDir(), "frpc.log")
        runCatching { if (f.exists()) java.io.RandomAccessFile(f, "rw").use { it.setLength(0) } }
        logs = emptyList()
    }

    fun refreshLogs(max: Int = 200) {
        val f = File(logsDir(), "frpc.log")
        if (!f.exists()) { logs = emptyList(); return }
        val names = ConfigStore.servers.map { it.name }.filter { it.isNotBlank() }
        val rows = ArrayList<Pair<String, LogLine>>()
        val tail = runCatching { f.readLines().takeLast(max) }.getOrDefault(emptyList())
        tail.forEach { line ->
            val m = LOG_LINE.find(line) ?: return@forEach
            val raw = m.groupValues[1]; val lv = m.groupValues[2]
            val hasMillis = raw.contains('.')
            val local = runCatching {
                java.time.LocalDateTime.parse(raw.replace('/', '-'), LOG_TS)
                    .atZone(java.time.ZoneOffset.UTC)
                    .withZoneSameInstant(java.time.ZoneId.systemDefault())
                    .format(if (hasMillis) LOG_OUT else LOG_OUT_SEC)
            }.getOrNull() ?: raw.takeLast(12)
            var body = m.groupValues[5]
            var src = ""; var tag = ""
            SRC_RE.find(body)?.let { src = it.groupValues[1]; body = it.groupValues[2] }
            TAG_RE.find(body)?.let { tag = it.groupValues[1]; body = it.groupValues[2] }
            // 多实例：日志正文前缀 `[服务器名] `（由内核 xlog 打上）
            var server = ""
            for (n in names) {
                if (body.startsWith("[$n]")) { server = n; body = body.removePrefix("[$n]").trimStart(); break }
            }
            rows += raw.replace('/', '-') to LogLine(local, lv, body, src, tag, server)
        }
        val filtered = if (logServer.isBlank()) rows else {
            val target = ConfigStore.servers.firstOrNull { it.id == logServer }?.name ?: ""
            rows.filter { it.second.server == target }
        }
        val multi = filtered.map { it.second.server }.filter { it.isNotBlank() }.toSet().size > 1
        logs = filtered.sortedBy { it.first }.takeLast(max).map {
            val l = it.second
            if (multi && logServer.isBlank() && l.server.isNotBlank()) l.copy(msg = "[${l.server}] ${l.msg}") else l
        }
    }
}
