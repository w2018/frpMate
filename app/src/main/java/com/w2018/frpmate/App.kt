package com.w2018.frpmate

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.w2018.frpmate.core.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class App : Application() {

    override fun onCreate() {
        super.onCreate()
        instance = this
        Prefs.init(this)
        // 预建通知渠道（创建渠道不会弹权限框；渠道缺失会导致前台通知被系统静默丢弃）
        runCatching { com.w2018.frpmate.core.Notifications.createChannel(this) }
        // 全局兜底：后台线程异常不闪退，统一记到 files/frp/crash.log
        runCatching { com.w2018.frpmate.core.Crash.install(this) }
        // 配置库必须在任何进程入口都先加载：服务被系统重建时可避免内存为空把用户配置覆盖成默认值
        com.w2018.frpmate.core.ConfigStore.ensureLoaded()
        runCatching { com.w2018.frpmate.core.TrafficStore.ensureLoaded(this) }
        // 读取当前电量/充电状态，让智能省电据此定档（首启/开机后恢复正确档位）
        runCatching {
            val bi = registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
            bi?.let { com.w2018.frpmate.core.TierController.onBatteryChanged(this, it) }
        }
        // 若上次是「档三暂停」状态，进程重建后继续用轻量轮询盯电量，插电即可自动回档
        runCatching { com.w2018.frpmate.core.TierController.watchIfPaused(this) }
        // 记录应用是否在前台：省电模式后台时进一步拉长刷新周期，压低 CPU 占用
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            private var started = 0
            override fun onActivityStarted(activity: Activity) {
                started++
                foreground = true
            }
            override fun onActivityStopped(activity: Activity) {
                started = (started - 1).coerceAtLeast(0)
                if (started == 0) foreground = false
            }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
        // 预加载 native 库放到后台线程：16MB 的 Go .so 在模拟器（ARM 转译）上加载可能耗时数百毫秒，
        // 放主线程会拖住首帧渲染（表现为白屏）。失败信息由 Kernels.loadError 提供。
        //
        // 多内核机制：一个进程只能加载一种 Go 内核，所以这里只把「主内核」固定在主进程，
        // 另一个启用的内核交给 :kernel_alt 进程（KernelHostService），两边可同时运行。
        if (isMainProcess()) {
            val main = com.w2018.frpmate.core.Kernels.primaryKernel()
            com.w2018.frpmate.core.Kernels.setProcessKernel(main)
            scope.launch {
                runCatching { com.w2018.frpmate.core.Kernels.load(main) }
                // 只有真的有服务器要用另一种内核时才拉起宿主进程，避免多一个常驻通知
                val needsAlt = runCatching {
                    com.w2018.frpmate.core.ConfigStore.servers.any { s ->
                        val k = com.w2018.frpmate.core.Kernel.of(s.kernelVersion)
                        k != main && com.w2018.frpmate.core.Kernels.isEnabled(k)
                    }
                }.getOrDefault(false)
                if (needsAlt) runCatching { com.w2018.frpmate.core.Kernels.warmUpRemotes() }
            }
        }
    }

    /** 当前进程是否是应用主进程（:kernel_alt 等以冒号开头的扩展进程返回 false）。 */
    private fun isMainProcess(): Boolean {
        val name = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            runCatching { Application.getProcessName() }.getOrNull()
        } else {
            null
        } ?: return true
        return name == packageName
    }

    companion object {
        lateinit var instance: App
            private set
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /** 是否有 Activity 在前台。 */
        var foreground by mutableStateOf(false)
            private set

        fun ctx(): Context = instance.applicationContext
    }
}
