package com.w2018.frpmate.core

import android.content.Context
import com.w2018.frpmate.service.FrpcService

/**
 * 把「档位变化」落到运行态：
 * - 进档三（极限）：不是 0 代理，而是真正暂停 frp（FrpcStop + 停前台服务），最省电；
 * - 从档三回弹：清暂停标记并重新拉起。
 * 档一↔档二只改刷新频率，不动连接。
 */
object PowerSaver {
    fun apply(ctx: Context, tier: Int) {
        val prev = Prefs.powerTier
        if (tier == prev) return
        // 先写档位，后续 guard（watchdog/自动重连）能立即看到 tier==3
        Prefs.powerTier = tier
        when {
            tier == 3 && AppState.running -> {
                AppState.saverPaused = true
                FrpcService.requestPause(ctx)
                // 服务已停，ticker 不再跑：靠进程内轮询保证插电/电量回升能自动回档
                TierController.startPausedWatch(ctx)
            }
            prev == 3 && AppState.saverPaused -> {
                AppState.saverPaused = false
                TierController.stopPausedWatch()
                FrpcService.requestStart(ctx)
            }
            tier < 3 -> TierController.stopPausedWatch()
        }
    }
}
