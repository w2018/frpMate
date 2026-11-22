package com.w2018.frpmate.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.w2018.frpmate.core.AppState
import com.w2018.frpmate.core.EngineState
import com.w2018.frpmate.core.PowerTiers
import com.w2018.frpmate.core.Prefs
import com.w2018.frpmate.core.TierController

/**
 * 静态注册的省电相关广播接收器：
 * - ACTION_POWER_CONNECTED / DISCONNECTED：插拔电触发重新算档（服务停了也能收到，用于档三自动回弹）。
 * - ACTION_ALARM_TICK：AlarmManager 兜底心跳，进程/服务被系统清掉后把连接拉回来。
 */
class PowerTierReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_POWER_CONNECTED -> {
                TierController.charging = true
                TierController.apply(ctx)
            }
            Intent.ACTION_POWER_DISCONNECTED -> {
                TierController.charging = false
                TierController.apply(ctx)
            }
            ACTION_ALARM_TICK -> {
                if (Prefs.powerTier == 3 || AppState.saverPaused) {
                    AlarmWatchdog.cancel(ctx)
                    return
                }
                // 短暂唤醒 CPU，保证刷新/重连这一下能真正执行
                runCatching {
                    ctx.getSystemService(android.os.PowerManager::class.java)?.let { pm ->
                        pm.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "frp2a:alarm").apply {
                            setReferenceCounted(false)
                            acquire(3000L)
                        }
                    }
                }
                AppState.refresh()
                if (AppState.status.state == EngineState.STOPPED && Prefs.reconnect && !AppState.saverPaused) {
                    FrpcService.requestStart(ctx)
                }
                AlarmWatchdog.schedule(ctx)
            }
        }
    }

    companion object {
        const val ACTION_ALARM_TICK = "com.w2018.frpmate.action.ALARM_TICK"
    }
}

/** Doze 兜底闹钟：按当前档位周期触发一次 [PowerTierReceiver.ACTION_ALARM_TICK]。 */
object AlarmWatchdog {
    private const val REQ = 100

    private fun pi(ctx: Context): PendingIntent {
        val i = Intent(ctx, PowerTierReceiver::class.java).setAction(PowerTierReceiver.ACTION_ALARM_TICK)
        return PendingIntent.getBroadcast(
            ctx, REQ, i,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    fun schedule(ctx: Context) {
        val spec = PowerTiers.of(Prefs.powerTier)
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        runCatching {
            am.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                System.currentTimeMillis() + spec.alarmMs,
                pi(ctx),
            )
        }
    }

    fun cancel(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        runCatching { am.cancel(pi(ctx)) }
    }
}
