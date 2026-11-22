package com.w2018.frpmate.core

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.w2018.frpmate.MainActivity
import com.w2018.frpmate.R
import com.w2018.frpmate.service.FrpcService
import com.w2018.frpmate.service.NotifyActionReceiver

/** 通知里要展示的单个服务器实例信息。 */
data class NoticeServer(
    val name: String,
    val addr: String,
    val connected: Boolean,
    /** 在线代理数 / 代理总数 */
    val onlineProxies: Int,
    val totalProxies: Int,
)

/**
 * 前台服务常驻通知。
 *
 * 设计要点：
 * - **按实例逐台呈现**：同时连多台时每一台都有一行，不再只显示聚合后的「第一台」；
 * - 通知样式/级别/显示项/动作按钮全部来自设置页，每一个开关都必须真的有对应效果；
 * - 智能省电档位会精简内容（档二去掉时长/流量，档三只留摘要）。
 */
object Notifications {

    const val ID = 1001
    const val CHANNEL_BASE = "conn"

    /** 档位/声音/震动组合出的渠道 id（Android 8+ 声音与震动只能挂在渠道上）。 */
    fun channelId(level: String, sound: Boolean, vibrate: Boolean): String =
        "conn_${level}_${if (sound) "s" else "q"}${if (vibrate) "v" else "n"}"

    fun createChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java) ?: return
        for (level in listOf("low", "default", "high")) {
            for (sound in listOf(true, false)) {
                for (vibrate in listOf(true, false)) {
                    val id = channelId(level, sound, vibrate)
                    if (nm.getNotificationChannel(id) != null) continue
                    val name = when (level) {
                        "low" -> "连接状态（低优先级）"
                        "high" -> "连接状态（高优先级）"
                        else -> "连接状态"
                    } + (if (sound) " · 响铃" else " · 静音") + (if (vibrate) " · 震动" else "")
                    val ch = android.app.NotificationChannel(
                        id,
                        name,
                        when (level) {
                            "high" -> android.app.NotificationManager.IMPORTANCE_HIGH
                            "low" -> android.app.NotificationManager.IMPORTANCE_LOW
                            else -> android.app.NotificationManager.IMPORTANCE_DEFAULT
                        },
                    )
                    ch.setShowBadge(false)
                    if (!sound) ch.setSound(null, null)
                    if (vibrate) ch.enableVibration(true) else ch.enableVibration(false)
                    nm.createNotificationChannel(ch)
                }
            }
        }
    }

    private fun styleName(): String = Prefs.notifyStyle

    fun build(
        ctx: Context,
        stateText: String,
        /** 是否至少有一台真正连上（用于「仅在运行中显示」判定） */
        anyConnected: Boolean,
        /** 内核已启动（含连接中），用于控制按钮显示「断开」还是「启动」 */
        active: Boolean,
        /** 逐台服务器信息，顺序即展示顺序 */
        servers: List<NoticeServer>,
        uptime: String,
        traffic: String?,
        powerMark: String = "",
        tier: Int = 1,
    ): Notification {
        val open = PendingIntent.getActivity(
            ctx, 1,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val toggle = PendingIntent.getService(
            ctx, 2,
            Intent(ctx, FrpcService::class.java).setAction(
                if (active) FrpcService.ACTION_STOP else FrpcService.ACTION_START
            ),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val disabled = !Prefs.notifyEnabled
        val quiet = disabled || (Prefs.notifyRunningOnly && !anyConnected)
        val level = if (quiet) "low" else Prefs.notifyLevel
        val channel = channelId(level, !quiet && Prefs.notifySound, !quiet && Prefs.notifyVibrate)
        val t = tier.coerceIn(1, 3)

        val connectedCount = servers.count { it.connected }
        val title = when {
            disabled || quiet -> "${powerMark}frp $stateText"
            connectedCount > 1 -> "${powerMark}frp 已连接 · $connectedCount 台"
            anyConnected -> "${powerMark}frp 已连接"
            else -> "${powerMark}frp $stateText"
        }

        val b = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_stat_frp)
            .setContentTitle(title)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            // 「操作按钮」多选：断开/启动 是基础项，复制地址/打开应用按设置追加
            .addAction(0, if (active) "断开" else "启动", toggle)

        val firstServer = servers.firstOrNull()
        if (!quiet) {
            if (Prefs.notifyActionCopy && !firstServer?.addr.isNullOrBlank()) {
                val copy = PendingIntent.getBroadcast(
                    ctx, 3,
                    Intent(ctx, NotifyActionReceiver::class.java)
                        .setAction(NotifyActionReceiver.ACTION_COPY_SERVER)
                        .putExtra(NotifyActionReceiver.EXTRA_SERVER, firstServer!!.addr),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                b.addAction(0, "复制地址", copy)
            }
            if (Prefs.notifyActionOpen) {
                val openApp = PendingIntent.getBroadcast(
                    ctx, 4,
                    Intent(ctx, NotifyActionReceiver::class.java)
                        .setAction(NotifyActionReceiver.ACTION_OPEN_APP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                b.addAction(0, "打开应用", openApp)
            }
        }

        // 逐台一行：档二最多 3 行，档三只留摘要
        val perServer = if (t >= 3) emptyList() else servers.map { s ->
            val who = if (Prefs.notifyShowServer) "${s.name} · ${s.addr}" else s.addr
            val st = when {
                s.connected && s.totalProxies > 0 && Prefs.notifyShowProxies -> "已连接 · 代理 ${s.onlineProxies}/${s.totalProxies}"
                s.connected -> "已连接"
                else -> "连接中/失败"
            }
            "$who · $st"
        }.let { if (t >= 2) it.take(3) else it }

        val extra = ArrayList<String>()
        if (t < 2) {
            if (Prefs.notifyShowUptime && uptime.isNotBlank()) extra += "运行时长  $uptime"
            if (Prefs.notifyShowTraffic && !traffic.isNullOrBlank()) extra += "实时流量  $traffic"
        }

        val lines = ArrayList<String>()
        lines += perServer
        lines += extra
        if (t >= 3) {
            if (Prefs.notifyShowServer && firstServer != null) lines += "服务器  ${firstServer.name}"
            lines += "⚡ 智能省电 3 级 · 已暂停后台刷新"
        }
        val summary = buildString {
            append(stateText)
            if (servers.isNotEmpty()) append(" · ${servers.size} 台")
            val px = servers.sumOf { it.totalProxies }
            if (px > 0 && Prefs.notifyShowProxies) append(" · $px 个代理")
        }

        when {
            disabled -> {
                b.setContentText(stateText)
                b.setStyle(NotificationCompat.BigTextStyle().bigText(
                    (listOf(stateText) + perServer).joinToString("\n")
                ))
            }
            quiet -> b.setContentText("已停止 · 打开应用可重新连接")
            styleName() == "compact" -> {
                // 单行：台数 + 首台名称，长内容交给展开
                val one = when {
                    servers.isEmpty() -> stateText
                    connectedCount > 1 -> "$connectedCount 台已连接 · ${servers.first().name}"
                    else -> "${servers.first().name} · ${if (firstServer?.connected == true) "已连接" else stateText}"
                }
                b.setContentText(one)
                b.setStyle(NotificationCompat.BigTextStyle().bigText((listOf(one) + extra).joinToString("\n")))
            }
            styleName() == "inbox" -> b.setStyle(
                NotificationCompat.InboxStyle().also { s -> lines.forEach { s.addLine(it) } }
                    .setSummaryText(summary)
            )
            else -> b.setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    if (lines.isEmpty()) stateText else lines.joinToString("\n")
                )
            ).setContentText(lines.firstOrNull() ?: stateText)
        }

        when (level) {
            "high" -> b.setPriority(NotificationCompat.PRIORITY_HIGH)
            "low" -> b.setPriority(NotificationCompat.PRIORITY_LOW)
            else -> b.setPriority(NotificationCompat.PRIORITY_DEFAULT)
        }
        if (quiet) b.setSilent(true)
        return b.build()
    }
}