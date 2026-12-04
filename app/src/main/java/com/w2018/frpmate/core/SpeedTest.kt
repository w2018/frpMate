package com.w2018.frpmate.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.Locale
import kotlin.math.max

/** 一次网络测速的结果。速率单位 Byte/s，-1 表示该项失败。 */
data class SpeedResult(
    val ok: Boolean,
    val error: String? = null,
    val latencyMs: Int = -1,
    val downBps: Double = -1.0,
    val upBps: Double = -1.0,
    val proxyName: String = "",
    val host: String = "",
    val remotePort: Int = 0,
)

/**
 * frps 公网回环测速：
 *  ① 选一个 type=tcp 且带 remotePort、localIP=127.0.0.1、本地端口空闲的代理；
 *  ② 在该本地端口起一个临时 mini HTTP（只绑 127.0.0.1）；
 *  ③ 通过「手机 → 公网 frps → 手机本地」这条真实隧道下载/上传 1MB 测吞吐；
 *  ④ 测完无条件关闭 mini HTTP 与临时实例。
 * 延时单独用 5 次 TCP connect 到 serverAddr:serverPort 取平均。
 *
 * 若该服务器本应用实例正在运行则直接借它的在线代理；否则用**临时唯一代理名**起一个
 * 只含目标代理的最小实例，避免与别处同名代理冲突；若某个代理 remotePort 被占用，
 * 自动换下一个可用代理重试。
 */
object SpeedTest {
    private const val PAYLOAD_SIZE = 1024 * 1024
    private const val WARMUP_SIZE = 64 * 1024
    private const val SKIP_BYTES = 128L * 1024
    private const val BLOCK = 64 * 1024
    private const val CONNECT_TIMEOUT = 15_000
    private const val LATENCY_TRIES = 5
    private const val LATENCY_TIMEOUT = 3_000
    private const val TEMP_ID = "__speed__"
    private const val REGISTER_TIMEOUT = 12_000L

    private val payload: ByteArray by lazy {
        ByteArray(PAYLOAD_SIZE).also { java.util.Random(20261204L).nextBytes(it) }
    }

    /** 可用于测速的代理候选（tcp + remotePort + 本地回环）。 */
    fun testableProxies(server: ServerCfg): List<ProxyCfg> = ConfigStore.proxiesFor(server).filter {
        it.type.equals("tcp", true) &&
            it.remotePort in 1..65535 && it.localPort in 1..65535 &&
            (it.localIp.isBlank() || it.localIp == "127.0.0.1" || it.localIp.equals("localhost", true))
    }

    fun isPortFree(port: Int): Boolean = runCatching {
        ServerSocket(port, 1, InetAddress.getByName("127.0.0.1")).use { true }
    }.getOrDefault(false)

    suspend fun run(ctx: Context, server: ServerCfg): SpeedResult = withContext(Dispatchers.IO) {
        val host = server.serverAddr.trim()
        if (host.isBlank()) return@withContext SpeedResult(false, "服务器地址为空")
        val candidates = testableProxies(server)
        if (candidates.isEmpty())
            return@withContext SpeedResult(false, "没有可测速的 tcp 代理（需 type=tcp、带 remotePort、localIP=127.0.0.1）")
        val free = candidates.filter { isPortFree(it.localPort) }
        if (free.isEmpty())
            return@withContext SpeedResult(
                false, "代理本地端口（${candidates.joinToString("/") { it.localPort.toString() }}）均被占用，无法临时启用测速服务"
            )

        // ① 延时（无论如何都先测）
        val latency = measureLatency(host, server.serverPort)
        if (latency < 0)
            return@withContext SpeedResult(false, "无法连接 frps（$host:${server.serverPort}）")

        val k = Kernel.of(server.kernelVersion)
        if (!Kernels.load(k))
            return@withContext SpeedResult(false, "内核 ${k.id} 加载失败：" + (Kernels.loadError(k) ?: "未知"), latencyMs = latency)

        val useExisting = AppState.isRunning(server.id)
        var mini: MiniHttp? = null
        var chosen: ProxyCfg? = null
        try {
            if (useExisting) {
                val st = FrpcEngine.status(server.id, k)
                chosen = free.firstOrNull { p -> st.proxies.any { it.name == p.name && it.status == "online" } }
                    ?: return@withContext SpeedResult(
                        false, "服务器运行中，但没有「已在线且本地端口空闲」的 tcp 代理可用于测速", latencyMs = latency
                    )
            } else {
                var lastErr = "无法在 frps 上注册测速代理"
                for (cand in free) {
                    val err = registerTemp(server, cand, k)
                    if (err == null) { chosen = cand; break }
                    lastErr = err
                    runCatching { FrpcEngine.stop(TEMP_ID, k) }
                }
                if (chosen == null)
                    return@withContext SpeedResult(false, lastErr, latencyMs = latency)
            }

            val px = chosen!!
            // ② 起 mini HTTP，③ 打公网
            mini = MiniHttp(px.localPort).also { it.start() }
            delay(200)
            val down = runCatching { measureDownload(host, px.remotePort) }.getOrDefault(-1.0)
            val up = runCatching { measureUpload(host, px.remotePort) }.getOrDefault(-1.0)
            SpeedResult(true, null, latency, down, up, px.name, host, px.remotePort)
        } catch (t: Throwable) {
            SpeedResult(false, "测速失败：" + (t.message ?: t.toString()), latencyMs = latency)
        } finally {
            runCatching { mini?.stop() }
            if (!useExisting) runCatching { FrpcEngine.stop(TEMP_ID, k) }
        }
    }

    /** 起一个只含指定代理的临时实例并等它 online；成功返回 null，失败返回错误文案。
     *  注意：必须沿用配置里的原代理名——frps 可能按用户面板校验代理名，随意改名会被拒。 */
    private suspend fun registerTemp(server: ServerCfg, proxy: ProxyCfg, k: Kernel): String? {
        val dir = AppState.instanceDir(TEMP_ID).apply { mkdirs() }
        val cfg = File(dir, "frpc.toml")
        cfg.writeText(ConfigStore.toToml(server, dir, includeProxies = true, proxyOverride = listOf(proxy), skipVisitors = true))
        runCatching { FrpcEngine.stop(TEMP_ID, k) }
        val r = FrpcEngine.start(TEMP_ID, proxy.name, cfg.absolutePath, AppState.logsDir().absolutePath, k)
        if (!r.ok) return "启动测速实例失败：" + (r.error ?: "未知")
        return awaitProxy(TEMP_ID, proxy.name, k, REGISTER_TIMEOUT)
    }

    private suspend fun awaitProxy(id: String, name: String, k: Kernel, timeoutMs: Long): String? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val st = FrpcEngine.status(id, k)
            if (st.state == EngineState.ERROR) return "实例错误：" + (st.error ?: "未知")
            val px = st.proxies.firstOrNull { it.name == name }
            if (px != null) {
                if (px.status == "online") return null
                if (px.status == "error") return "代理注册失败：" + (px.err ?: name)
            }
            delay(300)
        }
        return "代理 $name 未在 frps 就绪（remotePort 可能被占用或 token/代理名冲突）"
    }

    private fun measureLatency(host: String, port: Int): Int {
        val samples = ArrayList<Long>(LATENCY_TRIES)
        repeat(LATENCY_TRIES) {
            val t0 = System.nanoTime()
            val ok = runCatching {
                Socket().use { it.connect(InetSocketAddress(host, port), LATENCY_TIMEOUT) }
            }.isSuccess
            if (ok) samples.add((System.nanoTime() - t0) / 1_000_000L)
        }
        return if (samples.isEmpty()) -1 else (samples.sum() / samples.size).toInt()
    }

    private fun measureDownload(host: String, port: Int): Double {
        runCatching {
            val w = (URL("http://$host:$port/warmup.bin").openConnection(Proxy.NO_PROXY) as HttpURLConnection)
                .apply { connectTimeout = CONNECT_TIMEOUT; readTimeout = CONNECT_TIMEOUT }
            try { w.inputStream.use { drain(it) } } finally { w.disconnect() }
        }
        val c = (URL("http://$host:$port/payload.bin").openConnection(Proxy.NO_PROXY) as HttpURLConnection)
            .apply { connectTimeout = CONNECT_TIMEOUT; readTimeout = CONNECT_TIMEOUT }
        try {
            if (c.responseCode != 200) error("HTTP ${c.responseCode}")
            val ins = c.inputStream
            var skipped = 0L
            val sb = ByteArray(16 * 1024)
            while (skipped < SKIP_BYTES) {
                val want = minOf((SKIP_BYTES - skipped).toInt(), sb.size)
                val n = ins.read(sb, 0, want)
                if (n < 0) break
                skipped += n
            }
            val t0 = System.nanoTime()
            var got = 0L
            val b = ByteArray(BLOCK)
            while (true) {
                val n = ins.read(b)
                if (n < 0) break
                got += n
            }
            val dt = max(1L, System.nanoTime() - t0)
            return got * 1e9 / dt
        } finally {
            c.disconnect()
        }
    }

    private fun measureUpload(host: String, port: Int): Double {
        runCatching {
            val w = (URL("http://$host:$port/warmup").openConnection(Proxy.NO_PROXY) as HttpURLConnection).apply {
                requestMethod = "POST"; doOutput = true
                setFixedLengthStreamingMode(WARMUP_SIZE.toLong())
                connectTimeout = CONNECT_TIMEOUT; readTimeout = CONNECT_TIMEOUT
            }
            w.outputStream.use { os -> os.write(ByteArray(WARMUP_SIZE)); os.flush() }
            runCatching { w.responseCode }
            w.disconnect()
        }
        val c = (URL("http://$host:$port/upload").openConnection(Proxy.NO_PROXY) as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true
            setRequestProperty("Content-Type", "application/octet-stream")
            setFixedLengthStreamingMode(PAYLOAD_SIZE.toLong())
            connectTimeout = CONNECT_TIMEOUT; readTimeout = CONNECT_TIMEOUT
        }
        var sent = 0L
        var t0 = 0L
        c.outputStream.use { os ->
            os.write(payload, 0, SKIP_BYTES.toInt())
            os.flush()
            t0 = System.nanoTime()
            var off = SKIP_BYTES.toInt()
            while (off < PAYLOAD_SIZE) {
                val n = minOf(BLOCK, PAYLOAD_SIZE - off)
                os.write(payload, off, n)
                sent += n
                off += n
            }
            os.flush()
        }
        val code = runCatching { c.responseCode }.getOrDefault(-1)
        val dt = max(1L, System.nanoTime() - t0)
        runCatching { c.inputStream?.close() }
        c.disconnect()
        if (code != 200) error("HTTP $code")
        return sent * 1e9 / dt
    }

    private fun drain(ins: InputStream) {
        val b = ByteArray(BLOCK)
        while (true) {
            val n = ins.read(b)
            if (n < 0) return
        }
    }

    fun rateText(bps: Double): String = when {
        bps <= 0 -> "失败"
        bps >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB/s", bps / 1024 / 1024)
        else -> String.format(Locale.US, "%.0f KB/s", bps / 1024)
    }

    /** 极简 HTTP 服务，只绑 127.0.0.1，仅供测速。 */
    private class MiniHttp(private val port: Int) {
        @Volatile private var ss: ServerSocket? = null

        fun start() {
            val s = ServerSocket(port, 16, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 1000 }
            ss = s
            Thread {
                while (ss != null && !s.isClosed) {
                    val c = runCatching { s.accept() }.getOrNull() ?: continue
                    Thread { handle(c) }.apply { isDaemon = true }.start()
                }
            }.apply { isDaemon = true }.start()
        }

        fun stop() {
            val s = ss
            ss = null
            runCatching { s?.close() }
        }

        private fun handle(c: Socket) {
            runCatching {
                c.soTimeout = 15_000
                val input = c.getInputStream()
                val out = BufferedOutputStream(c.getOutputStream())
                val requestLine = readLine(input) ?: return
                val parts = requestLine.split(" ")
                val method = parts.getOrElse(0) { "" }
                val path = parts.getOrElse(1) { "/" }.substringBefore('?')
                var contentLength = 0L
                while (true) {
                    val line = readLine(input) ?: break
                    if (line.isEmpty()) break
                    if (line.startsWith("Content-Length:", true))
                        contentLength = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                }
                when {
                    method == "GET" && path == "/warmup.bin" -> writeBytes(out, ByteArray(WARMUP_SIZE))
                    method == "POST" && path == "/warmup" -> { skipInput(input, contentLength); writeOk(out) }
                    method == "GET" && path == "/payload.bin" -> writeBytes(out, payload)
                    method == "POST" && path == "/upload" -> { skipInput(input, contentLength); writeOk(out) }
                    else -> {
                        val msg = "not found".toByteArray()
                        out.write(("HTTP/1.1 404 Not Found\r\nContent-Length: ${msg.size}\r\nConnection: close\r\n\r\n").toByteArray())
                        out.write(msg)
                    }
                }
                out.flush()
                runCatching { c.shutdownOutput() }
            }
            runCatching { c.close() }
        }

        private fun writeBytes(out: BufferedOutputStream, data: ByteArray) {
            out.write(
                ("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\n" +
                    "Content-Length: ${data.size}\r\nConnection: close\r\n\r\n").toByteArray()
            )
            out.write(data)
        }

        private fun writeOk(out: BufferedOutputStream) {
            val body = "ok".toByteArray()
            out.write(("HTTP/1.1 200 OK\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n").toByteArray())
            out.write(body)
        }

        private fun skipInput(input: InputStream, len: Long) {
            var left = len
            val b = ByteArray(BLOCK)
            while (left > 0) {
                val n = input.read(b, 0, minOf(left, b.size.toLong()).toInt())
                if (n < 0) return
                left -= n
            }
        }

        private fun readLine(input: InputStream): String? {
            val sb = StringBuilder()
            while (true) {
                val v = input.read()
                if (v < 0) return if (sb.isEmpty()) null else sb.toString()
                if (v == '\n'.code) break
                if (v == '\r'.code) continue
                sb.append(v.toChar())
            }
            return sb.toString()
        }
    }
}
