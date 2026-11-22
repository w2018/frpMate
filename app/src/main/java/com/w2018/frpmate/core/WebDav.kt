package com.w2018.frpmate.core

import com.w2018.frpmate.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 最小 WebDAV 客户端（坚果云/通用）：只做我们需要的四件事
 *   test()      连接测试：目录不存在则自动逐级 MKCOL 创建，再 PROPFIND 校验
 *   ensureDir() 逐级创建远程目录
 *   upload()    PUT 上传文件到远程目录
 *   list()      PROPFIND depth=1 列出远程文件（供后续远程恢复用）
 *
 * 用 OkHttp 而不是 HttpURLConnection：后者对 MKCOL/PROPFIND 这类非标准方法会抛
 * ProtocolException（setRequestMethod 只接受标准方法白名单）。
 */
object WebDav {

    data class Result(val ok: Boolean, val message: String)

    data class RemoteItem(val name: String, val size: Long, val lastModified: String)

    private const val TAG = "WebDav"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    /** 拼出远程目录 URL：base 允许以 / 结尾，dir 允许带或不带 /。 */
    fun dirUrl(baseUrl: String, dir: String): String {
        val b = baseUrl.trim().trimEnd('/')
        val d = dir.trim().trim('/')
        return if (d.isEmpty()) b else "$b/$d"
    }

    /** 把路径段做百分号编码（保留 / : 等结构字符）。 */
    private fun encode(path: String): String = path.replace(" ", "%20")

    private fun auth(user: String, pass: String) = Credentials.basic(user, pass, Charsets.UTF_8)

    private fun Request.Builder.basic(user: String, pass: String) = apply {
        header("Authorization", auth(user, pass))
        header("User-Agent", "frpmate/${BuildConfig.VERSION_NAME}")
    }

    private suspend fun propfind(url: String, user: String, pass: String, depth: String = "0"): Result = withContext(Dispatchers.IO) {
        val body =
            """<?xml version="1.0" encoding="utf-8"?>
            <d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getcontentlength/><d:getlastmodified/></d:prop></d:propfind>"""
        val req = Request.Builder()
            .url(url)
            .method("PROPFIND", body.toRequestBody("application/xml; charset=utf-8".toMediaType()))
            .header("Depth", depth)
            .basic(user, pass)
            .build()
        runCatching {
            client.newCall(req).execute().use { r ->
                val code = r.code
                when {
                    code in 200..299 -> Result(true, "连接成功（HTTP $code）")
                    code == 401 || code == 403 -> Result(false, "账号或应用密码不正确（HTTP $code）")
                    code == 404 -> Result(false, "远程目录不存在（HTTP 404）")
                    code >= 500 -> Result(false, "服务器错误（HTTP $code），请稍后重试")
                    else -> Result(false, "连接失败（HTTP $code）")
                }
            }
        }.getOrElse { Result(false, "网络错误：${it.message ?: it.javaClass.simpleName}") }
    }

    /** 逐级 MKCOL；已存在（405/301/409）视为成功。 */
    private suspend fun mkcol(url: String, user: String, pass: String): Result = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(url)
            .method("MKCOL", ByteArray(0).toRequestBody(null))
            .basic(user, pass)
            .build()
        runCatching {
            client.newCall(req).execute().use { r ->
                when (r.code) {
                    in 200..299 -> Result(true, "已创建")
                    // 405 Method Not Allowed = 目录已存在；301/302 = 需要斜杠
                    405, 301, 302, 409 -> Result(true, "已存在")
                    401, 403 -> Result(false, "鉴权失败（HTTP ${r.code}）")
                    else -> Result(false, "创建目录失败（HTTP ${r.code}）")
                }
            }
        }.getOrElse { Result(false, "网络错误：${it.message ?: it.javaClass.simpleName}") }
    }

    /** 逐级创建远程目录（a、a/b、a/b/c），已存在的层级自动跳过。 */
    suspend fun ensureDir(baseUrl: String, dir: String, user: String, pass: String): Result {
        val base = baseUrl.trim().trimEnd('/')
        val segs = dir.trim().trim('/').split('/').filter { it.isNotBlank() }
        if (segs.isEmpty()) return Result(true, "已使用根目录")
        var acc = base
        for (s in segs) {
            acc = "$acc/${encode(s)}"
            val r = mkcol(acc, user, pass)
            if (!r.ok) return Result(false, "${r.message}（$s）")
        }
        return Result(true, "远程目录已就绪：${segs.joinToString("/")}")
    }

    /** 测试连接：先确保目录存在，再 PROPFIND 深度 0 校验可访问。 */
    suspend fun test(baseUrl: String, dir: String, user: String, pass: String): Result {
        if (baseUrl.isBlank()) return Result(false, "请先填写服务器地址")
        if (user.isBlank() || pass.isBlank()) return Result(false, "请先填写账号与应用密码")
        val ensured = ensureDir(baseUrl, dir, user, pass)
        if (!ensured.ok) return ensured
        val probe = propfind(dirUrl(baseUrl, dir) + "/", user, pass, "0")
        return if (probe.ok) Result(true, "连接成功！${ensured.message}") else probe
    }

    /** 上传文件到远程目录（目录不存在时自动创建）。 */
    suspend fun upload(baseUrl: String, dir: String, user: String, pass: String, file: File): Result {
        if (baseUrl.isBlank() || user.isBlank() || pass.isBlank()) return Result(false, "WebDAV 未配置")
        val ensured = ensureDir(baseUrl, dir, user, pass)
        if (!ensured.ok) return ensured
        return withContext(Dispatchers.IO) {
            val url = dirUrl(baseUrl, dir) + "/" + encode(file.name)
            val req = Request.Builder()
                .url(url)
                .put(file.readBytes().toRequestBody("application/zip".toMediaType()))
                .basic(user, pass)
                .build()
            runCatching {
                client.newCall(req).execute().use { r ->
                    if (r.code in 200..299) Result(true, "已上传 ${file.name}（HTTP ${r.code}）")
                    else Result(false, "上传失败（HTTP ${r.code}）")
                }
            }.getOrElse { Result(false, "上传失败：${it.message}") }
        }
    }

    /** 列出远程目录下的文件（用于远程备份列表）。 */
    suspend fun list(baseUrl: String, dir: String, user: String, pass: String): Result2 = withContext(Dispatchers.IO) {
        val url = dirUrl(baseUrl, dir) + "/"
        val body =
            """<?xml version="1.0" encoding="utf-8"?>
            <d:propfind xmlns:d="DAV:"><d:prop><d:getcontentlength/><d:getlastmodified/></d:prop></d:propfind>"""
        val req = Request.Builder()
            .url(url)
            .method("PROPFIND", body.toRequestBody("application/xml; charset=utf-8".toMediaType()))
            .header("Depth", "1")
            .basic(user, pass)
            .build()
        runCatching {
            client.newCall(req).execute().use { r ->
                if (r.code !in 200..299) return@withContext Result2(false, "列表失败（HTTP ${r.code}）", emptyList())
                val xml = r.body?.string() ?: ""
                val items = Regex("<[^>]*:?response[^>]*>(.*?)</[^>]*:?response>", RegexOption.DOT_MATCHES_ALL)
                    .findAll(xml).mapNotNull { m ->
                        val blk = m.groupValues[1]
                        val href = Regex("<[^>]*:?href[^>]*>(.*?)</[^>]*:?href>").find(blk)?.groupValues?.get(1)?.trim() ?: return@mapNotNull null
                        val name = href.trimEnd('/').substringAfterLast('/')
                        if (name.isBlank() || href.endsWith("/")) return@mapNotNull null
                        val size = Regex("<[^>]*:?getcontentlength[^>]*>(\\d+)").find(blk)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                        val lm = Regex("<[^>]*:?getlastmodified[^>]*>(.*?)</").find(blk)?.groupValues?.get(1)?.trim() ?: ""
                        RemoteItem(name, size, lm)
                    }.toList()
                Result2(true, "共 ${items.size} 个文件", items)
            }
        }.getOrElse { Result2(false, "列表失败：${it.message}", emptyList()) }
    }

    /** 从远程目录下载文件到 dest（覆盖写）。 */
    suspend fun download(
        baseUrl: String,
        dir: String,
        user: String,
        pass: String,
        name: String,
        dest: File,
    ): Result = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank() || user.isBlank() || pass.isBlank()) return@withContext Result(false, "WebDAV 未配置")
        val url = dirUrl(baseUrl, dir) + "/" + encode(name)
        val req = Request.Builder().url(url).get().basic(user, pass).build()
        runCatching {
            client.newCall(req).execute().use { r ->
                if (r.code !in 200..299) return@withContext Result(false, "下载失败（HTTP ${r.code}）")
                val body = r.body ?: return@withContext Result(false, "下载失败：响应为空")
                dest.parentFile?.mkdirs()
                dest.outputStream().use { out -> body.byteStream().copyTo(out) }
                Result(true, "已下载 ${dest.name}（${dest.length() / 1024} KB）")
            }
        }.getOrElse {
            dest.delete()
            Result(false, "下载失败：${it.message ?: it.javaClass.simpleName}")
        }
    }

    /** 删除远程文件。 */
    suspend fun remove(baseUrl: String, dir: String, user: String, pass: String, name: String): Result =
        withContext(Dispatchers.IO) {
            if (baseUrl.isBlank() || user.isBlank() || pass.isBlank()) return@withContext Result(false, "WebDAV 未配置")
            val url = dirUrl(baseUrl, dir) + "/" + encode(name)
            val req = Request.Builder().url(url).delete().basic(user, pass).build()
            runCatching {
                client.newCall(req).execute().use { r ->
                    if (r.code in 200..299 || r.code == 404) Result(true, "已删除 $name")
                    else Result(false, "删除失败（HTTP ${r.code}）")
                }
            }.getOrElse { Result(false, "删除失败：${it.message}") }
        }

    data class Result2(val ok: Boolean, val message: String, val items: List<RemoteItem>)
}