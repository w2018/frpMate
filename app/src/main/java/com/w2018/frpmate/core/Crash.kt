package com.w2018.frpmate.core

import android.content.Context
import android.os.Looper
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * 全局兜底（防闪退）：
 * 1. 捕获未处理异常并写入 files/frp/crash.log，方便排查；
 * 2. 后台线程的异常直接吞掉——网络抖动、native 调用偶发异常不该让整个 App 闪退；
 * 3. 主线程异常仍交给系统默认处理，因为主线程状态已损坏，强行继续会白屏。
 */
object Crash {

    private const val TAG = "Frp2A"

    fun install(ctx: Context) {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            val text = dump(e)
            runCatching { append(ctx, text) }
            Log.e(TAG, "uncaught on ${t.name}", e)
            val isMain = t === Looper.getMainLooper().thread
            if (isMain) {
                prev?.uncaughtException(t, e)
            }
            // 后台线程：吞掉，保活进程（服务/通知继续工作）
        }
    }

    private fun dump(e: Throwable): String {
        val sw = StringWriter()
        PrintWriter(sw).use { e.printStackTrace(it) }
        return sw.toString()
    }

    private fun append(ctx: Context, text: String) {
        val dir = File(ctx.filesDir, "frp").apply { mkdirs() }
        val f = File(dir, "crash.log")
        // 超过 256KB 就截断，避免无限增长
        if (f.isFile && f.length() > 256 * 1024) f.writeText("")
        f.appendText("\n==== ${System.currentTimeMillis()} ====\n$text")
    }
}
