package com.w2018.frpmate.core

import android.net.TrafficStats
import android.os.SystemClock

/**
 * 上下行流量与实时速度：用 TrafficStats 取本应用 UID 的累计字节。
 * - sinceStart()：本次运行累计（减去启动基线）
 * - speed()：按两次采样的字节差 / 时间差算实时速度（B/s）
 * - rawTotals()：UID 全生命周期累计（供 TrafficStore 做持久化）
 */
object Traffic {
    private var baseRx = 0L
    private var baseTx = 0L
    private var uid = -1

    // 速度采样
    private var lastAt = 0L
    private var lastTxRaw = 0L
    private var lastRxRaw = 0L
    private var lastUpSpeed = 0L
    private var lastDownSpeed = 0L

    fun reset() {
        uid = android.os.Process.myUid()
        baseRx = uidRx()
        baseTx = uidTx()
        lastAt = 0L
        lastUpSpeed = 0L
        lastDownSpeed = 0L
    }

    private fun uidRx(): Long = TrafficStats.getUidRxBytes(uid).takeIf { it > 0 } ?: 0L
    private fun uidTx(): Long = TrafficStats.getUidTxBytes(uid).takeIf { it > 0 } ?: 0L

    /** 返回 (上行, 下行) 字节数（本次运行累计）。 */
    fun sinceStart(): Pair<Long, Long> {
        if (uid < 0) reset()
        return ((uidTx() - baseTx).coerceAtLeast(0L)) to ((uidRx() - baseRx).coerceAtLeast(0L))
    }

    /** 返回 (上行, 下行) 字节/秒。约每 300ms 以上调用一次结果才刷新。 */
    fun speed(): Pair<Long, Long> {
        if (uid < 0) reset()
        val tx = uidTx()
        val rx = uidRx()
        val now = SystemClock.elapsedRealtime()
        if (lastAt == 0L) {
            lastAt = now
            lastTxRaw = tx
            lastRxRaw = rx
            return 0L to 0L
        }
        val dt = now - lastAt
        if (dt < 300) return lastUpSpeed to lastDownSpeed
        val up = (((tx - lastTxRaw).coerceAtLeast(0L)) * 1000 / dt)
        val down = (((rx - lastRxRaw).coerceAtLeast(0L)) * 1000 / dt)
        lastAt = now
        lastTxRaw = tx
        lastRxRaw = rx
        lastUpSpeed = up
        lastDownSpeed = down
        return up to down
    }

    /** UID 全生命周期累计 (上行 tx, 下行 rx)。 */
    fun rawTotals(): Pair<Long, Long> {
        if (uid < 0) reset()
        return uidTx() to uidRx()
    }

    fun human(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format("%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format("%.1f MB", mb)
        return String.format("%.2f GB", mb / 1024.0)
    }

    /** 速度格式化：自动切换 B/s · KB/s · MB/s · GB/s。 */
    fun humanSpeed(bps: Long): String {
        if (bps < 1024) return "$bps B/s"
        val kb = bps / 1024.0
        if (kb < 1024) return String.format("%.1f KB/s", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format("%.1f MB/s", mb)
        return String.format("%.2f GB/s", mb / 1024.0)
    }
}
