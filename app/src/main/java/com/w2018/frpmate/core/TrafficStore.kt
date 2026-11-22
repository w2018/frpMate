package com.w2018.frpmate.core

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/**
 * 流量历史持久化：按自然日累计本应用的上下行字节。
 *
 * 数据源是 TrafficStats 的 UID 全生命周期累计值（rawTotals）。每次采样算出
 * 「与上次的增量」加到当天桶里，因此重启、换日都不会丢；卸载重装计数归零时
 * 自动以当前值为新基线。
 *
 * 存 files/frp/traffic.json：{ lastTx, lastRx, days: { "yyyy-MM-dd": [up, down] } }
 */
object TrafficStore {

    /** 一个统计区间。 */
    data class Bucket(val label: String, val up: Long, val down: Long) {
        val total: Long get() = up + down
    }

    private val days = LinkedHashMap<String, LongArray>() // date -> [up, down]
    private var lastTx = -1L
    private var lastRx = -1L
    private var loaded = false
    private var lastSaveAt = 0L

    /** 供 UI 观察：每次落盘后自增，触发重组。 */
    var revision by mutableStateOf(0)
        private set

    private fun file(ctx: Context): File =
        File(File(ctx.filesDir, "frp").apply { mkdirs() }, "traffic.json")

    fun ensureLoaded(ctx: Context) {
        if (loaded) return
        loaded = true
        runCatching {
            val f = file(ctx)
            if (!f.isFile) return@runCatching
            val root = JSONObject(f.readText())
            lastTx = root.optLong("lastTx", -1L)
            lastRx = root.optLong("lastRx", -1L)
            val d = root.optJSONObject("days") ?: return@runCatching
            days.clear()
            d.keys().forEach { k ->
                val arr = d.optJSONArray(k) ?: return@forEach
                days[k] = longArrayOf(arr.optLong(0), arr.optLong(1))
            }
        }
    }

    private fun save(ctx: Context) {
        runCatching {
            val d = JSONObject()
            days.forEach { (k, v) ->
                d.put(k, org.json.JSONArray().put(v[0]).put(v[1]))
            }
            val root = JSONObject()
                .put("lastTx", lastTx)
                .put("lastRx", lastRx)
                .put("days", d)
            file(ctx).writeText(root.toString())
            revision++
        }
    }

    /** 采样一次并累计到当天；throttleSaveMs 控制落盘频率。 */
    fun record(ctx: Context, throttleSaveMs: Long = 5000L) {
        ensureLoaded(ctx)
        val (tx, rx) = Traffic.rawTotals()
        if (lastTx < 0 || lastRx < 0) {
            // 首次：建立基线，不记增量
            lastTx = tx
            lastRx = rx
            save(ctx)
            return
        }
        var up = tx - lastTx
        var down = rx - lastRx
        if (up < 0 || down < 0) {
            // 计数被重置（重装/极端情况），以当前为基线，本日补记当前全部作为近似
            up = tx.coerceAtLeast(0)
            down = rx.coerceAtLeast(0)
        }
        lastTx = tx
        lastRx = rx
        if (up > 0 || down > 0) {
            val key = LocalDate.now().toString()
            val cur = days.getOrPut(key) { longArrayOf(0, 0) }
            cur[0] += up
            cur[1] += down
        }
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastSaveAt >= throttleSaveMs) {
            lastSaveAt = now
            save(ctx)
        }
    }

    /** 立即落盘（如退出、清零前）。 */
    fun flush(ctx: Context) {
        ensureLoaded(ctx)
        save(ctx)
    }

    /** 生成 今日/昨日/近7天/本月/今年/总 六个区间。 */
    fun buckets(ctx: Context): List<Bucket> {
        ensureLoaded(ctx)
        val today = LocalDate.now()
        val todayStr = today.toString()
        val yesterStr = today.minusDays(1).toString()
        val monthPrefix = todayStr.substring(0, 7)
        val yearPrefix = todayStr.substring(0, 4)
        val last7 = (0L..6L).map { today.minusDays(it).toString() }.toSet()

        fun sum(filter: (String) -> Boolean): Pair<Long, Long> {
            var u = 0L; var d = 0L
            days.forEach { (k, v) -> if (filter(k)) { u += v[0]; d += v[1] } }
            return u to d
        }

        val (tu, td) = sum { it == todayStr }
        val (yu, yd) = sum { it == yesterStr }
        val (w7u, w7d) = sum { it in last7 }
        val (mu, md) = sum { it.startsWith(monthPrefix) }
        val (yru, yrd) = sum { it.startsWith(yearPrefix) }
        val (au, ad) = sum { true }

        return listOf(
            Bucket("今日", tu, td),
            Bucket("昨日", yu, yd),
            Bucket("最近 7 天", w7u, w7d),
            Bucket("本月", mu, md),
            Bucket("今年", yru, yrd),
            Bucket("总计", au, ad),
        )
    }

    /** 最近 N 天（从旧到新）的每日合计，用于柱状趋势图。label 形如 "11-21"。 */
    fun series(ctx: Context, daysCount: Int = 7): List<Triple<String, Long, Long>> {
        ensureLoaded(ctx)
        val today = LocalDate.now()
        return (daysCount - 1 downTo 0).map { off ->
            val d = today.minusDays(off.toLong())
            val key = d.toString()
            val v = days[key] ?: longArrayOf(0, 0)
            val label = "%02d-%02d".format(d.monthValue, d.dayOfMonth)
            Triple(label, v[0], v[1])
        }
    }

    /** 清空全部历史（保留当前基线，避免把历史再记一遍）。 */
    fun clear(ctx: Context) {
        ensureLoaded(ctx)
        days.clear()
        val (tx, rx) = Traffic.rawTotals()
        lastTx = tx
        lastRx = rx
        save(ctx)
    }
}
