package com.w2018.frpmate.core

import android.util.Log

/**
 * 可用的 frpc 内核。每个内核在 frp-source/bridge 下编译成独立的 .so（文件名带 [tag]），
 * 由独立的 JNI 类承接（FrpcNativeV72 / FrpcNativeV53），因此两个内核可以同时被加载，
 * 服务器配置里各自指定用哪个内核。
 *
 * 新增内核时：build.ps1 里把版本加进 -FrpVersion，Kotlin 侧补一个 FrpcNativeVxx + bridge 实现。
 */
enum class Kernel(
    val id: String,
    val tag: String,
    /** 旧版内核（frp < 0.55）：兼容老服务端与 INI 配置，个别新字段不支持。 */
    val legacy: Boolean,
    val note: String,
) {
    V72("v0.72.0", "v72", false, "推荐，适配新版服务端"),
    V53("v0.53.2", "v53", true, "兼容老服务端，支持 .ini 配置");

    val shortLabel: String get() = id.removePrefix("v")

    companion object {
        val DEFAULT = V72

        /** 兼容历史数据（可能存的是 "v0.72.0"、标签或空）。 */
        fun of(id: String?): Kernel = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

/** 一个内核的 JNI 能力集合，屏蔽各版本类名差异。 */
interface KernelBridge {
    val coreLib: String
    val jniLib: String
    /** 启动一个实例：id 唯一标识实例，name 会作为日志前缀（按服务器筛选日志用）。 */
    fun nativeStart(id: String, name: String, configPath: String, logDir: String): String
    fun nativeStop(id: String): String
    fun nativeStopAll(): String
    fun nativeStatus(id: String): String
    fun nativeReload(id: String, configPath: String): String
    /** 用内核自己的解析/校验逻辑检查配置文件，返回 JSON {"ok":bool,"error":str}。 */
    fun nativeValidate(configPath: String): String
    /** 用内核解析器把配置文件解析成完整 JSON（common/proxies/visitors 全字段）。 */
    fun nativeParse(configPath: String): String
    fun nativeVersion(): String
}

/** 内核 v0.72.0 的 JNI 入口：符号为 Java_com_w2018_frpmate_core_FrpcNativeV72_native*。 */
class FrpcNativeV72 private constructor() {
    companion object {
        @JvmStatic
        external fun nativeStart(id: String, name: String, configPath: String, logDir: String): String

        @JvmStatic
        external fun nativeStop(id: String): String

        @JvmStatic
        external fun nativeStopAll(): String

        @JvmStatic
        external fun nativeStatus(id: String): String

        @JvmStatic
        external fun nativeReload(id: String, configPath: String): String

        @JvmStatic
        external fun nativeValidate(configPath: String): String

        @JvmStatic
        external fun nativeParse(configPath: String): String

        @JvmStatic
        external fun nativeVersion(): String
    }
}

/** 内核 v0.53.2 的 JNI 入口：符号为 Java_com_w2018_frpmate_core_FrpcNativeV53_native*。 */
class FrpcNativeV53 private constructor() {
    companion object {
        @JvmStatic
        external fun nativeStart(id: String, name: String, configPath: String, logDir: String): String

        @JvmStatic
        external fun nativeStop(id: String): String

        @JvmStatic
        external fun nativeStopAll(): String

        @JvmStatic
        external fun nativeStatus(id: String): String

        @JvmStatic
        external fun nativeReload(id: String, configPath: String): String

        @JvmStatic
        external fun nativeValidate(configPath: String): String

        @JvmStatic
        external fun nativeParse(configPath: String): String

        @JvmStatic
        external fun nativeVersion(): String
    }
}

private object BridgeV72 : KernelBridge {
    override val coreLib = "frpc_core_v72"
    override val jniLib = "frp_jni_v72"
    override fun nativeStart(id: String, name: String, configPath: String, logDir: String) =
        FrpcNativeV72.nativeStart(id, name, configPath, logDir)
    override fun nativeStop(id: String) = FrpcNativeV72.nativeStop(id)
    override fun nativeStopAll() = FrpcNativeV72.nativeStopAll()
    override fun nativeStatus(id: String) = FrpcNativeV72.nativeStatus(id)
    override fun nativeReload(id: String, configPath: String) = FrpcNativeV72.nativeReload(id, configPath)
    override fun nativeValidate(configPath: String) = FrpcNativeV72.nativeValidate(configPath)
    override fun nativeParse(configPath: String) = FrpcNativeV72.nativeParse(configPath)
    override fun nativeVersion() = FrpcNativeV72.nativeVersion()
}

private object BridgeV53 : KernelBridge {
    override val coreLib = "frpc_core_v53"
    override val jniLib = "frp_jni_v53"
    override fun nativeStart(id: String, name: String, configPath: String, logDir: String) =
        FrpcNativeV53.nativeStart(id, name, configPath, logDir)
    override fun nativeStop(id: String) = FrpcNativeV53.nativeStop(id)
    override fun nativeStopAll() = FrpcNativeV53.nativeStopAll()
    override fun nativeStatus(id: String) = FrpcNativeV53.nativeStatus(id)
    override fun nativeReload(id: String, configPath: String) = FrpcNativeV53.nativeReload(id, configPath)
    override fun nativeValidate(configPath: String) = FrpcNativeV53.nativeValidate(configPath)
    override fun nativeParse(configPath: String) = FrpcNativeV53.nativeParse(configPath)
    override fun nativeVersion() = FrpcNativeV53.nativeVersion()
}

/** 动态库加载状态：每个内核独立加载，互不影响。 */
object Kernels {
    private const val TAG = "Kernels"

    private val loaded = HashSet<Kernel>()
    private val errors = HashMap<Kernel, String>()

    /**
     * 本进程「有权加载」的内核：
     *  - 主进程：设置里启用的那个主内核（默认 v0.72.0）；
     *  - 宿主进程（:kernel_alt）：启动时指定的那个内核。
     * 其它内核一律通过 [RemoteKernelBridge] 交给宿主进程，因此两个版本可以同时运行；
     * 同一进程里仍然只能有一个 Go 运行时（两个会互相破坏堆，表现为随机 SIGABRT）。
     */
    @Volatile private var processKernel: Kernel? = null

    private val remotes = HashMap<Kernel, RemoteKernelBridge>()

    /** 设定本进程允许加载的内核（主进程与宿主进程各自设定）。 */
    fun setProcessKernel(kernel: Kernel) {
        processKernel = kernel
    }

    fun processKernel(): Kernel? = processKernel

    /** 不经进程路由的本进程内核桥（宿主进程内部使用）。 */
    fun localBridge(kernel: Kernel): KernelBridge = when (kernel) {
        Kernel.V72 -> BridgeV72
        Kernel.V53 -> BridgeV53
    }

    private fun isLocal(kernel: Kernel): Boolean {
        val cur = processKernel ?: return true
        return cur == kernel
    }

    @Synchronized
    private fun remote(kernel: Kernel): RemoteKernelBridge =
        remotes.getOrPut(kernel) { RemoteKernelBridge(kernel) }

    fun bridge(kernel: Kernel): KernelBridge = if (isLocal(kernel)) localBridge(kernel) else remote(kernel)

    /** 设置里启用的内核（逗号分隔）；两个内核各跑一个进程，可以同时启用。 */
    fun enabledList(): List<Kernel> = Kernel.entries.filter { isEnabled(it) }

    fun isEnabled(kernel: Kernel): Boolean =
        Prefs.enabledKernels.split(',').map { it.trim() }.any { it == kernel.id }

    /** 主进程负责加载的那个内核：优先默认内核，其次任意一个启用的。 */
    fun primaryKernel(): Kernel =
        if (isEnabled(Kernel.DEFAULT)) Kernel.DEFAULT else (enabledList().firstOrNull() ?: Kernel.DEFAULT)

    /** 切换启用状态；返回 false 表示这一改动会让所有内核都被关闭（被拒绝）。 */
    fun setEnabled(kernel: Kernel, on: Boolean): Boolean {
        val cur = enabledList().map { it.id }.toMutableList()
        if (on) {
            if (!cur.contains(kernel.id)) cur += kernel.id
        } else {
            if (cur.size <= 1 && cur.contains(kernel.id)) return false
            cur.remove(kernel.id)
        }
        Prefs.enabledKernels = cur.joinToString(",")
        return true
    }

    /** 当前进程已加载的内核（远端内核视为「已连接」）。 */
    fun activeKernel(): Kernel? = processKernel

    @Synchronized
    fun load(kernel: Kernel): Boolean {
        if (!isEnabled(kernel)) {
            errors[kernel] = "内核 ${kernel.id} 已在设置 → frp 内核 中关闭；需要时请重新打开"
            return false
        }
        if (!isLocal(kernel)) {
            // 远端内核：确保宿主进程已连接即视为可用
            val r = remote(kernel)
            val ok = r.ensureBound()
            if (!ok) errors[kernel] = r.error() ?: "内核进程未连接"
            else errors.remove(kernel)
            return ok
        }
        if (loaded.contains(kernel)) return true
        val b = localBridge(kernel)
        return try {
            // 顺序不能反：frp_jni 依赖 frpc_core
            System.loadLibrary(b.coreLib)
            System.loadLibrary(b.jniLib)
            loaded += kernel
            errors.remove(kernel)
            true
        } catch (t: Throwable) {
            errors[kernel] = t.message ?: t.toString()
            Log.e(TAG, "加载内核 ${kernel.id} 失败（${b.coreLib}/${b.jniLib}）", t)
            false
        }
    }

    fun isLoaded(kernel: Kernel): Boolean =
        if (isLocal(kernel)) loaded.contains(kernel) else remotes[kernel]?.isBound() == true

    fun loadError(kernel: Kernel): String? = errors[kernel] ?: if (!isLocal(kernel)) remotes[kernel]?.error() else null

    /** 主进程启动时预绑定远端内核（可选，避免第一次启动实例时等待）。 */
    fun warmUpRemotes() {
        if (processKernel == null) return
        enabledList().filter { it != processKernel }.forEach { k ->
            runCatching { remote(k).ensureBound(6000L) }
        }
    }
}