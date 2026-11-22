package com.w2018.frpmate.core.mcp

import com.w2018.frpmate.BuildConfig
import com.w2018.frpmate.core.Prefs
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/**
 * 极简 MCP over HTTP 服务。
 *
 * 不引入第三方服务器（Ktor/NanoHTTPD 都会让包体再涨几 MB），只用 [ServerSocket] 实现
 * Streamable HTTP 传送所需的两个动作：POST /mcp（JSON-RPC 请求）与同路径下的通知。
 * 协议要点：
 *  - 默认只绑 127.0.0.1，用户显式开启「允许局域网」才绑 0.0.0.0；
 *  - 每个请求校验 `Authorization: Bearer <token>`（token 为空则跳过，便于本地调试）；
 *  - JSON-RPC 2.0：initialize、notifications 通知、ping、tools/list、tools/call。
 */
object McpHttpServer {

    private const val MCP_PATH = "/mcp"
    private const val PROTOCOL = "2024-11-05"

    /** 允许多少条并发的 SSE 事件流（Claude Code / DSH 一般各 1 条）。 */
    private const val MAX_SSE = 4

    /** SSE 心跳间隔：避免中间设备按空闲超时掐断长连接。 */
    private const val SSE_PING_MS = 20_000L

    @Volatile private var server: ServerSocket? = null
    @Volatile private var running = false

    /** 当前打开的 SSE 事件流数量。 */
    private val sseCount = java.util.concurrent.atomic.AtomicInteger(0)

    @Volatile var port: Int = 5678
        private set
    @Volatile var lan: Boolean = false
        private set

    /** 最近一次监听失败的原因（启动失败时给设置页显示）。 */
    @Volatile var lastError: String = ""
        private set

    fun isRunning(): Boolean = running

    /** 当前浏览器/客户端可用的地址。 */
    fun currentUrl(host: String = "127.0.0.1"): String = "http://$host:$port$MCP_PATH"

    /**
     * 启动监听。端口被占用时**不自动顺延**：用户已经在 AI 客户端里写死了这个地址，
     * 悄悄换端口只会让客户端连不上，所以直接报错让用户改端口。
     */
    @Synchronized
    fun start(wantPort: Int, wantLan: Boolean, onError: (String) -> Unit = {}) {
        stop()
        val bindHost = if (wantLan) "0.0.0.0" else "127.0.0.1"
        val bound = runCatching {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(bindHost, wantPort), 16)
            }
        }.getOrElse { e ->
            running = false
            lastError = "端口 $wantPort 无法监听（${e.message ?: "可能已被占用"}），请在「高级」里换一个端口"
            onError(lastError)
            return
        }
        server = bound
        port = wantPort
        lan = wantLan
        lastError = ""
        running = true
        thread(name = "mcp-accept", isDaemon = true) {
            while (running) {
                val client = runCatching { bound.accept() }.getOrNull() ?: break
                thread(name = "mcp-conn", isDaemon = true) { handle(client) }
            }
        }
    }

    @Synchronized
    fun stop() {
        running = false
        val s = server
        server = null
        runCatching { s?.close() }
    }

    // ---------- HTTP ----------

    private fun handle(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 8000
            val input = BufferedInputStream(s.getInputStream())
            val output = BufferedOutputStream(s.getOutputStream())
            runCatching {
                val req = readRequest(input)
                route(s, output, req)
            }.getOrElse { e ->
                runCatching { writeResponse(output, 400, "Bad Request", errorJson(-32700, e.message ?: "bad request")) }
            }
        }
    }

    private data class Req(val method: String, val path: String, val headers: Map<String, String>, val body: String)

    private fun readRequest(input: BufferedInputStream): Req {
        val head = StringBuilder()
        var prev = -1
        while (true) {
            val b = input.read()
            if (b == -1) break
            head.append(b.toChar())
            if (prev == '\n'.code && b == '\n'.code) break
            if (prev == '\r'.code && b == '\n'.code && head.endsWith("\r\n\r\n")) break
            prev = b
        }
        val lines = head.toString().split("\r\n").filter { it.isNotBlank() }
        val first = lines.firstOrNull()?.split(" ") ?: emptyList()
        val method = first.getOrNull(0)?.uppercase() ?: "GET"
        val path = first.getOrNull(1)?.substringBefore('?') ?: "/"
        val headers = lines.drop(1).mapNotNull { l ->
            val i = l.indexOf(':')
            if (i <= 0) null else l.substring(0, i).trim().lowercase() to l.substring(i + 1).trim()
        }.toMap()
        val len = headers["content-length"]?.toIntOrNull() ?: 0
        val buf = ByteArray(len.coerceIn(0, 4 * 1024 * 1024))
        var read = 0
        while (read < buf.size) {
            val r = input.read(buf, read, buf.size - read)
            if (r <= 0) break
            read += r
        }
        return Req(method, path, headers, String(buf, 0, read, Charsets.UTF_8))
    }

    private fun route(socket: Socket, out: BufferedOutputStream, req: Req) {
        if (req.method == "OPTIONS") {
            writeResponse(out, 204, "No Content", "")
            return
        }
        if (req.path != MCP_PATH && req.path != "$MCP_PATH/" && req.path != "/") {
            writeResponse(out, 404, "Not Found", errorJson(-32601, "未知路径 ${req.path}，请使用 $MCP_PATH"))
            return
        }
        // Bearer 校验：token 为空时跳过（用户可能只想本机调试）
        val token = Prefs.mcpToken.trim()
        if (token.isNotEmpty()) {
            val got = req.headers["authorization"]?.removePrefix("Bearer ")?.trim()
            if (got != token) {
                writeResponse(out, 401, "Unauthorized", errorJson(-32600, "鉴权失败：Authorization: Bearer <密钥> 不正确"))
                return
            }
        }
        // Streamable HTTP 客户端会先 GET 打开 SSE 事件流；返回 405 会被判定为“服务不可用”
        if (req.method == "GET") {
            serveSse(socket, out)
            return
        }
        if (req.method != "POST") {
            writeResponse(out, 405, "Method Not Allowed", errorJson(-32600, "$MCP_PATH 只支持 POST（或用 GET 打开事件流）"))
            return
        }
        val body = req.body.trim()
        if (body.isEmpty()) {
            writeResponse(out, 400, "Bad Request", errorJson(-32700, "请求体为空"))
            return
        }
        // 客户端可能把多条请求打包成数组，这里逐条处理并回数组
        val resp: String = if (body.startsWith("[")) {
            val arr = runCatching { JSONArray(body) }.getOrNull()
                ?: return writeResponse(out, 400, "Bad Request", errorJson(-32700, "JSON 解析失败"))
            val items = JSONArray()
            for (i in 0 until arr.length()) {
                val one = dispatch(arr.optJSONObject(i))
                if (one != null) items.put(one)
            }
            if (items.length() == 0) return writeResponse(out, 202, "Accepted", "")
            items.toString()
        } else {
            val obj = runCatching { JSONObject(body) }.getOrNull()
                ?: return writeResponse(out, 400, "Bad Request", errorJson(-32700, "JSON 解析失败"))
            dispatch(obj)?.toString() ?: return writeResponse(out, 202, "Accepted", "")
        }
        writeResponse(out, 200, "OK", resp)
    }

    /** GET /mcp：按 MCP Streamable HTTP 规范开一条 SSE 事件流并保持，客户端据此认定服务器可用。 */
    private fun serveSse(socket: Socket, out: BufferedOutputStream) {
        if (sseCount.incrementAndGet() > MAX_SSE) {
            sseCount.decrementAndGet()
            writeResponse(out, 503, "Service Unavailable", errorJson(-32603, "事件流连接过多"))
            return
        }
        try {
            socket.soTimeout = 0
            val head = buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Type: text/event-stream; charset=utf-8\r\n")
                append("Cache-Control: no-cache, no-transform\r\n")
                append("Connection: keep-alive\r\n")
                append("Access-Control-Allow-Origin: *\r\n")
                append("X-Accel-Buffering: no\r\n")
                append("\r\n")
            }
            out.write(head.toByteArray(Charsets.UTF_8))
            out.write(": connected\n\n".toByteArray(Charsets.UTF_8))
            out.flush()
            while (running && !socket.isClosed) {
                Thread.sleep(SSE_PING_MS)
                out.write(": ping ${System.currentTimeMillis()}\n\n".toByteArray(Charsets.UTF_8))
                out.flush()
            }
        } catch (_: Exception) {
            // 客户端关闭连接或服务停止，正常退出
        } finally {
            sseCount.decrementAndGet()
            runCatching { socket.close() }
        }
    }

    private fun writeResponse(out: BufferedOutputStream, code: Int, text: String, json: JSONObject) =
        writeResponse(out, code, text, json.toString())

    private fun writeResponse(out: BufferedOutputStream, code: Int, text: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val head = buildString {
            append("HTTP/1.1 $code $text\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Headers: Content-Type, Authorization, Mcp-Session-Id\r\n")
            append("Access-Control-Allow-Methods: POST, GET, OPTIONS\r\n")
            append("Connection: close\r\n\r\n")
        }
        runCatching {
            out.write(head.toByteArray(Charsets.US_ASCII))
            if (bytes.isNotEmpty()) out.write(bytes)
            out.flush()
        }
    }

    // ---------- JSON-RPC ----------

    private fun dispatch(req: JSONObject?): JSONObject? {
        if (req == null) return errorJson(-32600, "不是合法的 JSON-RPC 对象")
        val method = req.optString("method")
        val hasId = req.has("id") && !req.isNull("id")
        val id = if (hasId) req.opt("id") else null
        val params = req.optJSONObject("params") ?: JSONObject()

        // 通知（无 id）：不返回任何内容
        if (method.startsWith("notifications/")) return null

        fun ok(result: JSONObject): JSONObject = JSONObject()
            .put("jsonrpc", "2.0").put("id", id ?: JSONObject.NULL).put("result", result)

        return when (method) {
            "initialize" -> ok(
                JSONObject()
                    .put("protocolVersion", PROTOCOL)
                    .put(
                        "capabilities",
                        JSONObject().put("tools", JSONObject().put("listChanged", false)),
                    )
                    .put(
                        "serverInfo",
                        JSONObject().put("name", "frpmate").put("version", BuildConfig.VERSION_NAME),
                    )
            )

            "ping" -> ok(JSONObject())

            "tools/list" -> ok(JSONObject().put("tools", McpTools.toolsJson()))

            "tools/call" -> {
                val name = params.optString("name")
                if (name.isBlank()) errorJson(-32602, "tools/call 缺少 name")
                else {
                    val args = params.optJSONObject("arguments") ?: JSONObject()
                    val r = McpTools.call(name, args)
                    val okCall = r.optBoolean("ok", false)
                    val text = r.optString("text")
                    McpCallLog.add(name, okCall, text)
                    ok(
                        JSONObject()
                            .put("content", JSONArray().put(JSONObject().put("type", "text").put("text", text)))
                            .put("isError", !okCall)
                    )
                }
            }

            else -> errorJson(-32601, "不支持的 method：$method")
        }
    }

    private fun errorJson(code: Int, message: String): JSONObject = JSONObject()
        .put("jsonrpc", "2.0")
        .put("id", JSONObject.NULL)
        .put("error", JSONObject().put("code", code).put("message", message))
}