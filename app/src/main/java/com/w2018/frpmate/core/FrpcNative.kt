package com.w2018.frpmate.core

import org.json.JSONObject

/**
 * 代理运行状态。
 *
 * JNI 入口按内核分发见 [Kernels]：每个内核有自己的 JNI 类（FrpcNativeV72 / FrpcNativeV53）
 * 与独立 .so，因此同一进程可以按服务器配置选择内核。
 */
data class ProxyState(
    val name: String,
    val type: String,
    val status: String,
    val err: String?,
    val remoteAddr: String?,
)

enum class EngineState {
    STOPPED, STARTING, RUNNING, ERROR;

    companion object {
        fun of(raw: String?): EngineState = when (raw) {
            "starting" -> STARTING
            "running" -> RUNNING
            "error" -> ERROR
            else -> STOPPED
        }
    }
}

data class EngineStatus(
    val state: EngineState,
    val version: String,
    val uptimeSec: Long,
    val error: String?,
    val proxies: List<ProxyState>,
) {
    val isActive: Boolean get() = state == EngineState.RUNNING || state == EngineState.STARTING

    companion object {
        fun stopped(version: String = "") = EngineStatus(EngineState.STOPPED, version, 0L, null, emptyList())
    }
}

data class OpResult(val ok: Boolean, val error: String?, val version: String)

/** 对 JNI 的薄封装，负责 JSON 解析与野指针防护（C 侧已在桥里 FrpcFree）。 */
object FrpcEngine {

    /** 当前引擎正在使用的内核；由 AppState 在 start() 时按服务器配置切换。 */
    var current: Kernel = Kernel.DEFAULT
        private set

    fun use(kernel: Kernel) {
        current = kernel
    }

    @Synchronized
    fun available(kernel: Kernel = current): Boolean = Kernels.load(kernel)

    fun loadError(kernel: Kernel = current): String? = Kernels.loadError(kernel)

    @Synchronized
    fun version(kernel: Kernel = current): String = runCatching {
        if (!Kernels.load(kernel)) "" else Kernels.bridge(kernel).nativeVersion()
    }.getOrDefault("")

    /** 启动一个实例（id 唯一；name 作为日志前缀，便于按服务器筛选日志）。 */
    @Synchronized
    fun start(id: String, name: String, configPath: String, logDir: String, kernel: Kernel = current): OpResult = runCatching {
        if (!Kernels.load(kernel)) {
            return OpResult(false, "内核 ${kernel.id} 未加载: ${Kernels.loadError(kernel)}", "")
        }
        parseOp(Kernels.bridge(kernel).nativeStart(id, name, configPath, logDir))
    }.getOrElse { OpResult(false, it.message ?: it.toString(), "") }

    @Synchronized
    fun stop(id: String, kernel: Kernel = current): OpResult = runCatching {
        if (!Kernels.load(kernel)) return OpResult(false, "内核 ${kernel.id} 未加载", "")
        parseOp(Kernels.bridge(kernel).nativeStop(id))
    }.getOrElse { OpResult(false, it.message ?: it.toString(), "") }

    /** 停止全部内核里的全部实例（App 退出 / 一键全停）。 */
    @Synchronized
    fun stopAll(): OpResult = runCatching {
        var ok = true
        var err: String? = null
        for (k in Kernel.entries) {
            if (Kernels.isLoaded(k)) {
                val r = runCatching { parseOp(Kernels.bridge(k).nativeStopAll()) }.getOrNull()
                if (r != null && !r.ok) { ok = false; err = r.error }
            }
        }
        OpResult(ok, err, "")
    }.getOrElse { OpResult(false, it.message ?: it.toString(), "") }

    @Synchronized
    fun reload(id: String, configPath: String, kernel: Kernel = current): OpResult = runCatching {
        if (!Kernels.load(kernel)) return OpResult(false, "内核 ${kernel.id} 未加载", "")
        parseOp(Kernels.bridge(kernel).nativeReload(id, configPath))
    }.getOrElse { OpResult(false, it.message ?: it.toString(), "") }

    /**
     * 用指定内核自己的 parser + validation 校验配置文件（不启动服务）。
     * 这是唯一可信的校验：TOML/YAML/JSON/INI 的语法由 frp 自己判断。
     */
    @Synchronized
    fun validate(configPath: String, kernel: Kernel = current): OpResult = runCatching {
        if (!Kernels.load(kernel)) return OpResult(false, "内核 ${kernel.id} 未加载", "")
        parseOp(Kernels.bridge(kernel).nativeValidate(configPath))
    }.getOrElse { OpResult(false, it.message ?: it.toString(), "") }

    /**
     * 用内核解析器把配置文件解析成完整 JSON（common / proxies / visitors 全字段），
     * 失败返回 null。这是导入配置的权威解析来源，覆盖 TOML/JSON/YAML/INI。
     */
    @Synchronized
    fun parse(configPath: String, kernel: Kernel = current): JSONObject? = runCatching {
        if (!Kernels.load(kernel)) return null
        val o = JSONObject(Kernels.bridge(kernel).nativeParse(configPath))
        if (o.optBoolean("ok")) o else null
    }.getOrNull()

    @Synchronized
    fun status(id: String, kernel: Kernel = current): EngineStatus = runCatching {
        if (!Kernels.load(kernel)) return EngineStatus.stopped()
        val json = JSONObject(Kernels.bridge(kernel).nativeStatus(id))
        val arr = json.optJSONArray("proxies")
        val list = ArrayList<ProxyState>(arr?.length() ?: 0)
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                list += ProxyState(
                    name = o.optString("name"),
                    type = o.optString("type"),
                    status = normPhase(o.optString("status")),
                    err = o.optString("err").ifBlank { null },
                    remoteAddr = o.optString("remoteAddr").ifBlank { null },
                )
            }
        }
        EngineStatus(
            state = EngineState.of(json.optString("state")),
            version = json.optString("version"),
            uptimeSec = json.optLong("uptimeSec"),
            error = json.optString("error").ifBlank { null },
            proxies = list,
        )
    }.getOrElse { EngineStatus(EngineState.ERROR, "", 0, it.message, emptyList()) }

    /**
     * frp 的 WorkingStatus.Phase 是内部措辞（"running" / "start error" / "wait start"），
     * 这里归一到 UI 使用的 online / error / starting / unknown。
     */
    private fun normPhase(phase: String): String = when {
        phase.equals("running", true) || phase.equals("online", true) -> "online"
        phase.contains("error", true) || phase.contains("fail", true) -> "error"
        phase.contains("wait", true) || phase.contains("start", true) -> "starting"
        phase.isBlank() -> "unknown"
        else -> phase
    }

    private fun parseOp(raw: String): OpResult = runCatching {
        val o = JSONObject(raw)
        OpResult(o.optBoolean("ok"), o.optString("error").ifBlank { null }, o.optString("version"))
    }.getOrElse { OpResult(false, "无法解析 native 返回: ${raw.take(120)}", "") }
}