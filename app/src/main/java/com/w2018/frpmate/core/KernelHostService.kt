package com.w2018.frpmate.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

/**
 * 第二个 frp 内核的宿主服务。
 *
 * Manifest 里声明成 `android:process=":kernel_alt"`，因此它跑在独立进程里：
 * 该进程只加载一种 Go 内核，主进程通过 [IKernelHost] 调用它。
 * 这样 v0.72.0 与 v0.53.2 可以同时运行（一个进程里两个 Go runtime 会互相破坏堆）。
 *
 * 保活：主进程用 startForegroundService 拉起本服务，服务随即 startForeground（静默低优先级
 * 渠道），避免 App 退到后台后该进程被 LMKD 回收导致旧内核实例中断。
 */
class KernelHostService : Service() {

    companion object {
        const val EXTRA_KERNEL = "kernel_id"
        const val ACTION_ENSURE = "com.w2018.frpmate.action.ENSURE_KERNEL_HOST"
        const val CHANNEL = "kernel_host"
        const val NOTI_ID = 1002

        /** 宿主进程启动时（Application.onCreate 之前不可用）由 onBind/onStartCommand 决定的受控内核。 */
        fun kernelFrom(intent: Intent?): Kernel? =
            intent?.getStringExtra(EXTRA_KERNEL)?.let { Kernel.of(it) }
    }

    @Volatile private var kernel: Kernel = Kernel.V53
    @Volatile private var runningCount = 0

    override fun onCreate() {
        super.onCreate()
        runCatching { ensureChannel(this) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        kernelFrom(intent)?.let { prepare(it) }
        // 立即进入前台：主进程是前台服务时被允许拉起本进程的前台服务
        runCatching { startAsForeground() }
        return START_STICKY
    }

    override fun onBind(intent: Intent): IBinder {
        kernelFrom(intent)?.let { prepare(it) }
        return binder
    }

    override fun onUnbind(intent: Intent?): Boolean {
        // 主进程解绑且没有在跑的实例时自行退出，避免留下空进程
        if (runningCount == 0) stopSelf()
        return false
    }

    override fun onDestroy() {
        runCatching { Kernels.localBridge(kernel).nativeStopAll() }
        super.onDestroy()
    }

    private fun prepare(k: Kernel) {
        if (k == kernel && Kernels.isLoaded(k)) return
        kernel = k
        // 本进程只允许加载这一种内核
        Kernels.setProcessKernel(k)
        if (!Kernels.load(k)) {
            android.util.Log.e("KernelHost", "加载内核 ${k.id} 失败: ${Kernels.loadError(k)}")
        }
    }

    private val binder = object : IKernelHost.Stub() {
        override fun kernelTag(): String = kernel.id

        override fun start(id: String, name: String, configPath: String, logDir: String): String {
            val r = Kernels.localBridge(kernel).nativeStart(id, name, configPath, logDir)
            if (r.contains("\"ok\":true")) runningCount++
            startAsForeground()
            return r
        }

        override fun stop(id: String): String {
            val r = Kernels.localBridge(kernel).nativeStop(id)
            runningCount = (runningCount - 1).coerceAtLeast(0)
            if (runningCount == 0) runCatching { stopForegroundCompat() }
            return r
        }

        override fun stopAll(): String {
            runningCount = 0
            runCatching { stopForegroundCompat() }
            return Kernels.localBridge(kernel).nativeStopAll()
        }

        override fun status(id: String): String = Kernels.localBridge(kernel).nativeStatus(id)

        override fun reload(id: String, configPath: String): String =
            Kernels.localBridge(kernel).nativeReload(id, configPath)

        override fun validate(configPath: String): String = Kernels.localBridge(kernel).nativeValidate(configPath)

        override fun parse(configPath: String): String = Kernels.localBridge(kernel).nativeParse(configPath)

        override fun version(): String = Kernels.localBridge(kernel).nativeVersion()
    }

    private fun startAsForeground() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTI_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTI_ID, notification())
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun notification(): Notification {
        ensureChannel(this)
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, com.w2018.frpmate.MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(com.w2018.frpmate.R.drawable.ic_stat_frp)
            .setContentTitle("frpmate")
            .setContentText("${kernel.id} 内核进程运行中")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setSilent(true)
            .setOngoing(true)
            .setShowWhen(false)
            .setContentIntent(open)
            .build()
    }

    private fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) != null) return
        val ch = NotificationChannel(CHANNEL, "内核进程", NotificationManager.IMPORTANCE_MIN)
        ch.description = "运行第二个 frp 内核所需的后台进程"
        ch.setShowBadge(false)
        ch.setSound(null, null)
        ch.enableVibration(false)
        nm.createNotificationChannel(ch)
    }
}