package com.w2018.frpmate.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** 一条本地备份记录。 */
data class BackupItem(
    val file: File,
    val time: String,
    val sizeText: String,
    val serverCount: Int,
    val proxyCount: Int,
)

/**
 * 备份内容选择（立即备份弹窗 / 自动备份共用）。
 *
 * - [configs]：服务器 + 全局代理库 + visitors（configs.json，含手写原文）
 * - [settingsGroups]：勾选的设置分组，见 [Prefs.BACKUP_GROUPS]（运行/内核/通知/界面/MCP/备份）
 * - [logs]：运行日志
 * - [upload]：顺带上传到 WebDAV
 */
data class BackupOptions(
    val configs: Boolean = true,
    val settingsGroups: Set<String> = emptySet(),
    val logs: Boolean = false,
    val upload: Boolean = false,
) {
    val settings: Boolean get() = settingsGroups.isNotEmpty()
}

/** 恢复结果：服务器数量、写入的设置键数、是否从旧版整包 xml 恢复。 */
data class RestoreResult(
    val servers: Int,
    val settingsKeys: Int = 0,
    val legacySettings: Boolean = false,
    val kernelTouched: Boolean = false,
    val mcpTouched: Boolean = false,
) {
    val ok: Boolean get() = servers >= 0
}

/**
 * 备份与恢复：本地 zip + 可选的 WebDAV 上传。
 * 备份内容可选：configs.json（服务器/代理）、应用设置（shared_prefs）、运行日志。
 */
/** 远程（WebDAV）目录里的一条备份。 */
data class RemoteBackup(
    val name: String,
    val sizeText: String,
    val lastModified: String,
)

object Backup {
    private const val DIR = "backups"
    private val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
    private val pretty = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

    val items = mutableStateListOf<BackupItem>()

    /** 远程（WebDAV）目录里的备份；由 [refreshRemote] 拉取。 */
    val remote = mutableStateListOf<RemoteBackup>()

    /** 远程列表加载中。 */
    var remoteLoading by mutableStateOf(false)
        private set

    /** 远程列表最近一次的错误/提示文案（空表示正常）。 */
    var remoteError by mutableStateOf("")
        private set

    fun dir(ctx: Context): File = File(ctx.filesDir, "frp/$DIR").apply { mkdirs() }

    /** 是否已配置 WebDAV（地址、账号、密码都不为空）。 */
    fun cloudReady(): Boolean =
        Prefs.davUrl.isNotBlank() && Prefs.davUser.isNotBlank() && Prefs.davPass.isNotBlank()

    /** 拉取远程备份列表（只保留 backup-*.zip，按文件名倒序）。 */
    suspend fun refreshRemote(ctx: Context) {
        if (!cloudReady()) {
            remote.clear(); remoteError = "尚未配置 WebDAV"
            return
        }
        remoteLoading = true
        remoteError = ""
        try {
            val r = WebDav.list(Prefs.davUrl, Prefs.davDir, Prefs.davUser, Prefs.davPass)
            if (!r.ok) {
                remote.clear()
                remoteError = r.message
            } else {
                val list = r.items
                    .filter { it.name.endsWith(".zip", ignoreCase = true) && !it.name.startsWith(".") }
                    .sortedByDescending { it.name }
                remote.clear()
                remote.addAll(list.map { RemoteBackup(it.name, human(it.size), it.lastModified) })
                remoteError = ""
            }
        } finally {
            remoteLoading = false
        }
    }

    /** 下载一个远程备份到本地备份目录；成功返回本地文件。 */
    suspend fun downloadRemote(ctx: Context, name: String): File? {
        if (!cloudReady()) return null
        val dest = File(dir(ctx), name)
        val r = WebDav.download(Prefs.davUrl, Prefs.davDir, Prefs.davUser, Prefs.davPass, name, dest)
        if (!r.ok) {
            remoteError = r.message
            return null
        }
        refresh(ctx)
        return dest
    }

    /** 删除远程备份。 */
    suspend fun deleteRemote(ctx: Context, name: String): Boolean {
        if (!cloudReady()) return false
        val r = WebDav.remove(Prefs.davUrl, Prefs.davDir, Prefs.davUser, Prefs.davPass, name)
        if (!r.ok) remoteError = r.message
        else refreshRemote(ctx)
        return r.ok
    }

    fun refresh(ctx: Context) {
        val list = dir(ctx).listFiles { f -> f.isFile && f.name.endsWith(".zip") } ?: emptyArray()
        items.clear()
        list.sortedByDescending { it.lastModified() }.forEach { f ->
            val (servers, proxies) = peekCounts(f)
            items.add(BackupItem(f, pretty.format(Date(f.lastModified())), human(f.length()), servers, proxies))
        }
    }

    /** 创建备份；opts.upload 为真时顺带上传到 WebDAV（失败不影响本地备份）。 */
    suspend fun create(ctx: Context, opts: BackupOptions = BackupOptions()): BackupItem? =
        withContext(Dispatchers.IO) {
            ConfigStore.save()
            val frp = File(ctx.filesDir, "frp")
            val cfg = File(frp, "configs.json")
            if (opts.configs && !cfg.exists()) return@withContext null

            val out = File(dir(ctx), "backup-${stamp.format(Date())}.zip")
            ZipOutputStream(out.outputStream().buffered()).use { zos ->
                if (opts.configs) {
                    zos.putNextEntry(ZipEntry("configs.json"))
                    cfg.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }
                if (opts.settings) {
                    val json = Prefs.exportGroups(opts.settingsGroups)
                    zos.putNextEntry(ZipEntry("settings/settings.json"))
                    zos.write(json.toString(2).toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
                if (opts.logs) {
                    File(frp, "logs/frpc.log").takeIf { it.exists() }?.let { f ->
                        zos.putNextEntry(ZipEntry("logs/frpc.log"))
                        f.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
                val count = ConfigStore.servers.size
                val px = ConfigStore.proxies.size
                zos.putNextEntry(ZipEntry("meta.txt"))
                val meta = buildString {
                    appendLine("frpmate backup")
                    appendLine("time=${pretty.format(Date())}")
                    appendLine("configs=$count")
                    appendLine("proxies=$px")
                    appendLine("include.configs=${opts.configs}")
                    appendLine("include.settings=${opts.settings}")
                    if (opts.settings) appendLine("settings.groups=${opts.settingsGroups.joinToString(",")}")
                    appendLine("include.logs=${opts.logs}")
                }
                zos.write(meta.toByteArray())
                zos.closeEntry()
            }

            // 立即备份也上传云端（用户勾选了 upload 才上传）
            if (opts.upload && Prefs.davUrl.isNotBlank()) {
                WebDav.upload(Prefs.davUrl, Prefs.davDir, Prefs.davUser, Prefs.davPass, out)
            }

            Prefs.lastBackupAt = System.currentTimeMillis()
            prune(ctx)
            refresh(ctx)
            items.firstOrNull { it.file == out }
        }

    /** 超出「保留份数」时删除最旧的。 */
    fun prune(ctx: Context) {
        val keep = Prefs.backupKeep.coerceAtLeast(1)
        (dir(ctx).listFiles { f -> f.name.startsWith("backup-") } ?: emptyArray())
            .sortedByDescending { it.lastModified() }
            .drop(keep)
            .forEach { it.delete() }
    }

    /** 距离上次备份是否已到期（daily 24h / weekly 7d / change 看配置是否变更）。 */
    fun isDue(now: Long = System.currentTimeMillis()): Boolean {
        if (!Prefs.autoBackup) return false
        val last = Prefs.lastBackupAt
        return when (Prefs.backupFreq) {
            "weekly" -> now - last >= 7L * 24 * 3600 * 1000
            "change" -> configChangedSince(last)
            else -> now - last >= 24L * 3600 * 1000
        }
    }

    private fun configChangedSince(last: Long): Boolean {
        val cfg = File(AppState.workDir(), "configs.json")
        return !cfg.exists() || cfg.lastModified() > last
    }

    fun wifiConnected(ctx: Context): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
        val n = cm.activeNetwork ?: return false
        val cap = cm.getNetworkCapabilities(n) ?: return false
        return cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    /**
     * 自动备份：到期 + （仅 Wi-Fi 时校验网络）→ 创建并上传。
     * 由 App 启动与前台服务每小时各触发一次，返回是否真的执行了备份。
     */
    suspend fun autoBackupIfDue(ctx: Context): Boolean {
        if (!isDue()) return false
        if (Prefs.backupWifiOnly && !wifiConnected(ctx)) return false
        // 自动备份要覆盖「新增功能」：配置 + 全部设置分组 + 上传
        create(
            ctx,
            BackupOptions(
                configs = true,
                settingsGroups = Prefs.BACKUP_GROUPS.keys.toSet(),
                upload = cloudReady(),
            ),
        ) ?: return false
        return true
    }

    /** 把备份恢复到本机：服务器/代理、勾选过的设置分组、日志。失败返回 servers = -1。 */
    suspend fun restore(ctx: Context, zip: File, applySettings: Boolean = true): RestoreResult = withContext(Dispatchers.IO) {
        try {
            val target = File(ctx.filesDir, "frp/configs.json")
            var hasConfigs = false
            var keys = 0
            var legacy = false
            var kernelTouched = false
            var mcpTouched = false
            ZipFile(zip).use { z ->
                z.getEntry("configs.json")?.let { entry ->
                    z.getInputStream(entry).use { ins -> target.outputStream().use { ins.copyTo(it) } }
                    hasConfigs = true
                }
                z.getEntry("settings/settings.json")?.let { e ->
                    if (!applySettings) return@let
                    val text = z.getInputStream(e).bufferedReader().readText()
                    val obj = runCatching { org.json.JSONObject(text) }.getOrNull()
                    if (obj != null) {
                        keys = Prefs.importGroups(obj)
                        kernelTouched = obj.has("kernel")
                        mcpTouched = obj.has("mcp")
                    }
                }
                // 兼容旧版备份：整包 shared_prefs xml，只能下次冷启动生效
                if (keys == 0 && applySettings) {
                    z.getEntry("settings/${Prefs.FILE}.xml")?.let { st ->
                        val dst = File(ctx.filesDir, "shared_prefs/${Prefs.FILE}.xml")
                        dst.parentFile?.mkdirs()
                        z.getInputStream(st).use { ins -> dst.outputStream().use { ins.copyTo(it) } }
                        legacy = true
                        Prefs.reread()
                    }
                }
            }
            if (hasConfigs) ConfigStore.load()
            RestoreResult(
                servers = if (hasConfigs) ConfigStore.servers.size else -1,
                settingsKeys = keys,
                legacySettings = legacy,
                kernelTouched = kernelTouched,
                mcpTouched = mcpTouched,
            )
        } catch (t: Throwable) {
            RestoreResult(-1)
        }
    }

    fun delete(ctx: Context, file: File): Boolean {
        val ok = file.delete()
        refresh(ctx)
        return ok
    }

    fun human(bytes: Long): String = when {
        bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
        bytes >= 1024 -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }

    private fun peekCounts(f: File): Pair<Int, Int> {
        return try {
            ZipFile(f).use { z ->
                val e = z.getEntry("configs.json") ?: return 0 to 0
                val text = z.getInputStream(e).bufferedReader().readText()
                val servers = Regex("\"id\"\\s*:").findAll(text).count()
                val proxies = Regex("\"type\"\\s*:\\s*\"(tcp|udp|http|https|stcp|sudp|xtcp)\"").findAll(text).count()
                servers to proxies
            }
        } catch (t: Throwable) {
            0 to 0
        }
    }
}