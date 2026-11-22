package com.w2018.frpmate.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * 用 GitHub Releases API 检测新版本（仓库 w2018/frpMate）。
 * 无需 token 即可读公开仓库，但有速率限制（未授权 60 次/小时，够用）。
 */
object Updater {

    private const val API = "https://api.github.com/repos/w2018/frpMate/releases/latest"
    const val RELEASES_PAGE = "https://github.com/w2018/frpMate/releases"

    data class ReleaseInfo(
        val tag: String,
        val name: String,
        val body: String,
        val htmlUrl: String,
        val publishedAt: String,
        val apkUrl: String?,
    )

    data class Result(
        val ok: Boolean,
        val message: String,
        val release: ReleaseInfo? = null,
        val hasUpdate: Boolean = false,
    )

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    suspend fun check(currentVersion: String): Result = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "frpmate/$currentVersion")
            .build()
        runCatching {
            client.newCall(req).execute().use { r ->
                if (r.code == 404) return@withContext Result(false, "仓库还没有发布任何 Release")
                if (r.code == 403) return@withContext Result(false, "GitHub API 限流，请稍后再试")
                if (!r.isSuccessful) return@withContext Result(false, "检查失败（HTTP ${r.code}）")
                val json = JSONObject(r.body?.string() ?: "{}")
                val tag = json.optString("tag_name").ifBlank { "unknown" }
                val apk = json.optJSONArray("assets")?.let { arr ->
                    (0 until arr.length()).map { arr.getJSONObject(it) }
                        .firstOrNull { it.optString("name").endsWith(".apk", true) }
                        ?.optString("browser_download_url")
                        ?.takeIf { it.isNotBlank() }
                }
                val info = ReleaseInfo(
                    tag = tag,
                    name = json.optString("name").ifBlank { tag },
                    body = json.optString("body"),
                    htmlUrl = json.optString("html_url").ifBlank { RELEASES_PAGE },
                    publishedAt = json.optString("published_at").take(10),
                    apkUrl = apk,
                )
                Prefs.lastUpdateCheck = System.currentTimeMillis()
                Prefs.latestVersion = tag
                Prefs.latestReleaseUrl = info.htmlUrl
                val newer = compare(tag, currentVersion) > 0
                Result(
                    ok = true,
                    message = if (newer) "发现新版本 $tag" else "已是最新版本（$currentVersion）",
                    release = info,
                    hasUpdate = newer,
                )
            }
        }.getOrElse { Result(false, "网络错误：${it.message ?: it.javaClass.simpleName}") }
    }

    /** 语义化版本比较（忽略前缀 v 与非数字后缀），返回 a 与 b 的大小关系。 */
    fun compare(a: String, b: String): Int {
        fun parts(s: String) = s.trim().removePrefix("v").removePrefix("V")
            .split('.', '-', '+')
            .map { p -> p.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
        val pa = parts(a)
        val pb = parts(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val x = pa.getOrElse(i) { 0 }
            val y = pb.getOrElse(i) { 0 }
            if (x != y) return if (x > y) 1 else -1
        }
        return 0
    }
}