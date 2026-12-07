package com.w2018.frpmate.core

import android.content.Context
import android.content.Intent
import android.os.BatteryManager

/**
 * 电量状态机（全自动）：读取电量/充电状态，算出应处档位并交给 [PowerSaver]。
 * 用户没有手选档位；「智能省电」关闭时强制回档一。
 *
 * 注意：切档只改变刷新/退避/采样等频率参数，**不会停止连接或停止前台服务**。
 */
object TierController {
    @Volatile var level = 100
    @Volatile var charging = true

    fun onBatteryChanged(ctx: Context, intent: Intent) {
        val l = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        if (l >= 0) level = (l * 100 / scale).coerceIn(0, 100)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        apply(ctx)
    }

    /**
     * 主动刷新电量与充电状态（前台服务每个 tick 调一次）。
     *
     * 只依赖系统广播会漏掉两种变化：①插拔充电器时电量没变（广播可能被合并）；
     * ②后台 tick 间隔变长导致广播延迟。用 BatteryManager 直接读一次，保证「区间一变就切档」。
     */
    fun refresh(ctx: Context) {
        val bm = ctx.getSystemService(BatteryManager::class.java) ?: return
        val l = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (l in 0..100) level = l
        charging = bm.isCharging
        apply(ctx)
    }

    fun apply(ctx: Context) {
        if (!Prefs.tierAuto) {
            if (Prefs.powerTier != 1) PowerSaver.apply(ctx, 1)
            return
        }
        val target = PowerTiers.computeTier(level, charging, Prefs.powerTier)
        if (target == Prefs.powerTier) return
        PowerSaver.apply(ctx, target)
    }
}
