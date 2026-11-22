package com.w2018.frpmate.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.w2018.frpmate.MainActivity
import com.w2018.frpmate.R
import com.w2018.frpmate.core.Prefs
import com.w2018.frpmate.core.mcp.McpHttpServer
import com.w2018.frpmate.ui.Ui

/**
 * MCP 工具服务的保活壳。
 *
 * HTTP 监听自身是纯 JVM 线程，但 Android 会随时回收没有前台服务的进程，
 * 所以用一个常驻通知把进程钉住，用户关掉通知/开关即停。
 */
class McpService : Service() {

    private val main = Handler(Looper.getMainLooper())
    private var lastError: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopServer()
                return START_NOT_STICKY
            }
            else -> startServer()
        }
        return START_STICKY
    }

    private fun startServer() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ensureChannel()
        }
        val noti = notification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTI_ID, noti, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTI_ID, noti)
        }
        // 幂等：设置页与「应用启动时补拉起」可能先后都调一次，重复 start 会先 close 再 bind，
        // 同一端口在极短时间内重绑会失败（看起来像是「端口被占用」）
        if (McpHttpServer.isRunning() &&
            McpHttpServer.port == Prefs.mcpPort &&
            McpHttpServer.lan == Prefs.mcpLan
        ) {
            return
        }
        McpHttpServer.start(Prefs.mcpPort, Prefs.mcpLan) { e ->
            lastError = e
            main.post { Ui.toast("MCP 启动失败：$e") }
        }
    }

    private fun stopServer() {
        runCatching { McpHttpServer.stop() }
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() {
        runCatching { McpHttpServer.stop() }
        super.onDestroy()
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "MCP 工具服务", NotificationManager.IMPORTANCE_MIN).apply {
                    setShowBadge(false)
                    description = "让 AI 客户端通过本机 HTTP 调用 frp 配置"
                }
            )
        }
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, McpService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val addr = if (Prefs.mcpLan) "0.0.0.0" else "127.0.0.1"
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_frp)
            .setContentTitle("MCP 工具服务运行中")
            .setContentText("$addr:${McpHttpServer.port}/mcp")
            .setContentIntent(open)
            .addAction(0, "停止服务", stop)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    companion object {
        const val CHANNEL = "mcp_server"
        const val NOTI_ID = 1003
        const val ACTION_START = "com.w2018.frpmate.action.MCP_START"
        const val ACTION_STOP = "com.w2018.frpmate.action.MCP_STOP"

        fun requestStart(ctx: Context) {
            runCatching {
                val i = Intent(ctx, McpService::class.java).setAction(ACTION_START)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i) else ctx.startService(i)
            }
        }

        fun requestStop(ctx: Context) {
            runCatching {
                ctx.startService(Intent(ctx, McpService::class.java).setAction(ACTION_STOP))
            }
            // 服务已被系统回收时 startService 仍会拉起一次，这里兜底把监听关掉
            runCatching { McpHttpServer.stop() }
        }
    }
}