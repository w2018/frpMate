package com.w2018.frpmate.core

/**
 * 一档省电策略的参数集合。三档是内部实现，用户只看到「智能省电」一个开关。
 * 三档统一 keepalive=30s，档位只改刷新频率/重连退避/采样/日志级别/唤醒策略；
 * **任何档位都不停止连接、不停前台服务**——省电不能以断线为代价，只做链路层降频。
 */
data class TierSpec(
    val keepalive: Int,
    val tickFg: Long,
    val tickBg: Long,
    val sampleMs: Long,
    val retryBase: Long,
    val retryMax: Long,
    val alarmMs: Long,
    val watchdogMs: Long,
    val logLevel: String,
    val holdWake: Boolean,
    val noProxies: Boolean,
    val foldNotify: Boolean,
)

object PowerTiers {
    fun of(tier: Int): TierSpec = when (tier) {
        3 -> TierSpec(30, 30_000, 60_000, 60_000, 30_000, 180_000, 1_800_000, 60_000, "error", false, true, true)
        2 -> TierSpec(30, 8_000, 15_000, 30_000, 12_000, 120_000, 1_800_000, 60_000, "warn", false, false, true)
        else -> TierSpec(30, 1_000, 3_000, 5_000, 1_000, 60_000, 900_000, 30_000, "info", true, false, false)
    }

    /**
     * 纯函数：按电量/充电算出应处档位。
     *
     * 按**区间**判定（不做「必须越过某个电量点才切换」的滞留）：
     * 充电→1；未充电：>70→1；30..70→2；<30→3。
     * [current] 仅为兼容旧调用保留，不参与判定。
     */
    fun computeTier(level: Int, charging: Boolean, current: Int): Int {
        if (charging) return 1
        return when {
            level > 70 -> 1
            level >= 30 -> 2
            else -> 3
        }
    }
}
