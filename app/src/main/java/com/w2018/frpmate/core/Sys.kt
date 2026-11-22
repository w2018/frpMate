package com.w2018.frpmate.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

/** 系统能力与权限探测：通知、电池优化、浏览器打开链接。 */
object Sys {

    fun notificationsEnabled(ctx: Context): Boolean =
        NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    /** 通知渠道是否被用户关掉（Android 8+）。 */
    fun channelEnabled(ctx: Context, channelId: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java) ?: return true
        val ch = nm.getNotificationChannel(channelId) ?: return true
        return ch.importance != android.app.NotificationManager.IMPORTANCE_NONE
    }

    fun batteryIgnored(ctx: Context): Boolean {
        val pm = ctx.getSystemService(PowerManager::class.java) ?: return true
        return pm.isIgnoringBatteryOptimizations(ctx.packageName)
    }

    /** 打开「忽略电池优化」系统对话框；部分定制 ROM 无此页，忽略失败即可。 */
    fun requestIgnoreBattery(ctx: Context): Boolean = runCatching {
        val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            .setData(Uri.parse("package:${ctx.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
        true
    }.getOrElse {
        runCatching {
            ctx.startActivity(
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }.getOrElse { false }
    }

    /** 应用通知设置页（用于「通知被关闭」的引导）。 */
    fun openAppNotificationSettings(ctx: Context) {
        runCatching {
            val i = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
        }
    }

    /** 本机局域网 IPv4（用于「允许局域网访问」时展示连接地址）；找不到返回 null。 */
    fun localIpv4(ctx: Context): String? {
        val fallback = runCatching {
            java.net.NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .asSequence()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList().asSequence() }
                .filterIsInstance<java.net.Inet4Address>()
                .firstOrNull()
                ?.hostAddress
        }.getOrNull()
        if (fallback != null) return fallback
        // 兜底：部分 ROM 上 NetworkInterface 拿不到地址，改用 WifiManager（需要 ACCESS_WIFI_STATE，缺失时静默失败）
        return runCatching {
            val wm = ctx.applicationContext.getSystemService(android.net.wifi.WifiManager::class.java)
            @Suppress("DEPRECATION")
            val ip = wm?.connectionInfo?.ipAddress ?: return null
            if (ip == 0) null else "${ip and 0xff}.${(ip shr 8) and 0xff}.${(ip shr 16) and 0xff}.${(ip shr 24) and 0xff}"
        }.getOrNull()
    }

    /** 用浏览器打开链接。 */
    fun openUrl(ctx: Context, url: String) {
        runCatching {
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}