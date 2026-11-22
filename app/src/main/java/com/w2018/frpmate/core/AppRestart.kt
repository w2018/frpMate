package com.w2018.frpmate.core

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.w2018.frpmate.MainActivity

/**
 * 重启应用。
 *
 * 用在「内核启用/停用」这类进程级配置变更上：哪个内核跑在哪个进程是在启动时决定的，
 * 改完必须重新拉起进程才会按新布局加载。
 */
object AppRestart {

    fun restart(ctx: Context, delayMs: Long = 400L) {
        val app = ctx.applicationContext
        // 先把两边内核的实例都停掉，并关掉 :kernel_alt 宿主进程，
        // 否则只杀主进程会留下一个还在跑旧内核的僵尸进程
        runCatching { FrpcEngine.stopAll() }
        runCatching { app.stopService(Intent(app, KernelHostService::class.java)) }
        val launch = Intent(app, MainActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TASK or
                Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        )
        val pi = PendingIntent.getActivity(
            app, 0x5311, launch,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val am = app.getSystemService(AlarmManager::class.java)
        val at = System.currentTimeMillis() + delayMs
        // Android 12+ 精确闹钟需要额外权限；拿不到就退回非精确闹钟，能拉起即可
        val exactOk = runCatching { am?.setExact(AlarmManager.RTC, at, pi) }.isSuccess
        if (!exactOk) runCatching { am?.set(AlarmManager.RTC, at, pi) }
        android.os.Process.killProcess(android.os.Process.myPid())
    }
}