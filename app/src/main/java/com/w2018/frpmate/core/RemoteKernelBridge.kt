package com.w2018.frpmate.core

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.w2018.frpmate.App
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 远端内核桥：把 [KernelBridge] 的调用转成 AIDL 调用，交给跑在 `:kernel_alt` 进程里的
 * [KernelHostService]。这样本进程不用加载第二个 Go 运行时，两个内核可以同时运行。
 *
 * 连接策略：
 *  - 第一次调用 start/stop/stopAll/reload/validate/parse/version 时绑定宿主进程并等待（默认 5s）；
 *  - status 是每秒轮询的热路径，未连接时直接返回 stopped，绝不在主线程上等绑定。
 */
class RemoteKernelBridge(private val kernel: Kernel) : KernelBridge {

    private companion object {
        const val TAG = "RemoteKernel"
    }

    override val coreLib: String get() = "frpc_core_${kernel.tag}"
    override val jniLib: String get() = "frp_jni_${kernel.tag}"

    @Volatile private var host: IKernelHost? = null
    @Volatile private var lastError: String? = null
    @Volatile private var bindStarted = false
    private val bound = CountDownLatch(1)

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            host = IKernelHost.Stub.asInterface(binder)
            lastError = null
            runCatching { bound.countDown() }
            Log.i(TAG, "已连接内核宿主进程（${kernel.id}）")
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            host = null
            lastError = "内核进程连接已断开"
        }

        override fun onBindingDied(name: ComponentName?) {
            host = null
            lastError = "内核进程已退出"
        }

        override fun onNullBinding(name: ComponentName?) {
            lastError = "内核进程启动失败（可能内核未安装或加载异常）"
            runCatching { bound.countDown() }
        }
    }

    fun isBound(): Boolean = host != null

    fun error(): String? = lastError ?: if (host == null) "内核进程未连接" else null

    /**
     * 确保宿主进程已连接。[waitMs] <= 0 时只触发绑定、不等待（用于 status 等热路径）。
     */
    @Synchronized
    fun ensureBound(waitMs: Long = 5000L): Boolean {
        if (host != null) return true
        val ctx = runCatching { App.ctx() }.getOrNull()
        if (ctx == null) {
            lastError = "应用未初始化"
            return false
        }
        if (!bindStarted) {
            bindStarted = true
            val i = Intent(ctx, KernelHostService::class.java)
                .setAction(KernelHostService.ACTION_ENSURE)
                .putExtra(KernelHostService.EXTRA_KERNEL, kernel.id)
            // 先以前台服务方式拉起（保活），再绑定取回 Binder
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i)
                else ctx.startService(i)
            }.onFailure { lastError = "拉起内核进程失败: ${it.message}" }
            runCatching { ctx.bindService(i, conn, Context.BIND_AUTO_CREATE) }
                .onFailure { lastError = "绑定内核进程失败: ${it.message}" }
        }
        if (waitMs <= 0L) return host != null
        val done = runCatching { bound.await(waitMs, TimeUnit.MILLISECONDS) }.getOrDefault(false)
        if (!done && host == null && lastError == null) lastError = "内核进程连接超时"
        return host != null
    }

    /** 需要立即拿到结果的调用：先确保连接。 */
    private fun call(block: (IKernelHost) -> String): String {
        if (!ensureBound()) return opError(lastError ?: "内核进程未连接")
        val h = host ?: return opError("内核进程未连接")
        return runCatching { block(h) }.getOrElse {
            lastError = it.message
            opError(it.message ?: it.toString())
        }
    }

    private fun opError(msg: String): String =
        JSONObject().put("ok", false).put("error", msg).put("version", "").toString()

    override fun nativeStart(id: String, name: String, configPath: String, logDir: String): String =
        call { it.start(id, name, configPath, logDir) }

    override fun nativeStop(id: String): String = call { it.stop(id) }

    override fun nativeStopAll(): String {
        // 未连接说明该内核本来就没有实例在跑
        if (host == null && !ensureBound(1500L)) return JSONObject().put("ok", true).toString()
        val h = host ?: return JSONObject().put("ok", true).toString()
        return runCatching { h.stopAll() }.getOrElse { opError(it.message ?: it.toString()) }
    }

    override fun nativeStatus(id: String): String {
        // 热路径：不等待绑定，未连接直接当 stopped
        val h = host ?: return """{"state":"stopped","version":"","uptimeSec":0,"proxies":[]}"""
        return runCatching { h.status(id) }.getOrElse {
            """{"state":"stopped","version":"","uptimeSec":0,"proxies":[]}"""
        }
    }

    override fun nativeReload(id: String, configPath: String): String = call { it.reload(id, configPath) }

    override fun nativeValidate(configPath: String): String = call { it.validate(configPath) }

    override fun nativeParse(configPath: String): String = call { it.parse(configPath) }

    override fun nativeVersion(): String {
        val h = host ?: return ""
        return runCatching { h.version() }.getOrDefault("")
    }
}