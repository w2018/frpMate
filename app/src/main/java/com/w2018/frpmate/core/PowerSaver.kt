package com.w2018.frpmate.core

import android.content.Context

/**
 * 把「档位变化」落到运行态。
 *
 * 省电只做「降频」，**绝不为了省电而断开连接或停掉前台服务**：
 * 档位只影响刷新周期 / 重连退避 / 采样频率 / 日志级别 / 通知精简，
 * 连接本身始终保持在线上。进档三也一样保持在线。
 */
object PowerSaver {
    fun apply(ctx: Context, tier: Int) {
        if (tier == Prefs.powerTier) return
        Prefs.powerTier = tier.coerceIn(1, 3)
    }
}
