package com.w2018.frpmate.core.mcp

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * MCP 工具调用日志（页面「最近调用日志」用）。
 * 只留最近 [MAX] 条，纯内存，不落盘。
 */
object McpCallLog {

    data class Entry(
        val time: String,
        val tool: String,
        val ok: Boolean,
        val summary: String,
    )

    private const val MAX = 200
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    var entries by mutableStateOf<List<Entry>>(emptyList())
        private set

    fun add(tool: String, ok: Boolean, summary: String) {
        // 工具返回多是多行 JSON：压成单行再截断，页面上才能一眼扫完
        val oneLine = summary.replace(Regex("\\s+"), " ").trim()
        val e = Entry(fmt.format(Date()), tool, ok, oneLine.take(160))
        entries = (listOf(e) + entries).take(MAX)
    }

    fun clear() {
        entries = emptyList()
    }
}