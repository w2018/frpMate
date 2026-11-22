package com.w2018.frpmate.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.w2018.frpmate.core.AppState
import com.w2018.frpmate.core.Backup
import com.w2018.frpmate.core.BackupItem
import com.w2018.frpmate.core.BackupOptions
import com.w2018.frpmate.core.Prefs
import com.w2018.frpmate.core.WebDav
import com.w2018.frpmate.ui.ConfirmRequest
import com.w2018.frpmate.ui.Ui
import com.w2018.frpmate.ui.components.FrpButton
import com.w2018.frpmate.ui.components.FrpCard
import com.w2018.frpmate.ui.components.FrpChip
import com.w2018.frpmate.ui.components.FrpInput
import com.w2018.frpmate.ui.components.FrpSwitch
import com.w2018.frpmate.ui.components.SectionTitle
import com.w2018.frpmate.ui.components.SwitchRow
import com.w2018.frpmate.ui.theme.Dimens
import com.w2018.frpmate.ui.theme.LocalFrpPalette
import com.w2018.frpmate.ui.theme.MonoFamily
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BackupScreen(onBack: () -> Unit, onRestore: () -> Unit, onRestoreRemote: (String) -> Unit = {}) {
    val p = LocalFrpPalette.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var davUrl by remember { mutableStateOf(Prefs.davUrl) }
    var davUser by remember { mutableStateOf(Prefs.davUser) }
    var davPass by remember { mutableStateOf(Prefs.davPass) }
    var davDir by remember { mutableStateOf(Prefs.davDir) }
    var showPass by remember { mutableStateOf(false) }
    var autoBackup by remember { mutableStateOf(Prefs.autoBackup) }
    var freq by remember { mutableStateOf(Prefs.backupFreq) }
    var wifiOnly by remember { mutableStateOf(Prefs.backupWifiOnly) }
    var keep by remember { mutableStateOf(Prefs.backupKeep) }
    var progress by remember { mutableStateOf(-1) }
    var tip by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var testing by remember { mutableStateOf(false) }
    var pickOpen by remember { mutableStateOf(false) }
    // WebDAV 服务器 / 自动备份默认折叠：常用操作（立即备份、恢复、列表）不需要滚过一整屏表单
    var davOpen by remember { mutableStateOf(false) }
    var autoOpen by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        Backup.refresh(ctx)
        // 配了 WebDAV 就顺带把远程列表拉一次，省得用户再点一次刷新
        if (Backup.cloudReady()) Backup.refreshRemote(ctx)
    }

    val lastText = remember(Prefs.lastBackupAt) {
        if (Prefs.lastBackupAt <= 0L) "从未备份"
        else SimpleDateFormat("MM-dd HH:mm", Locale.US).format(Date(Prefs.lastBackupAt))
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Dimens.pagePadding)
            .padding(top = 4.dp, bottom = 20.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "本地备份 · 坚果云同步",
                fontSize = 11.5f.sp,
                color = p.muted2,
                modifier = Modifier.weight(1f),
            )
            Text(
                "↻ 刷新",
                fontSize = 11.5f.sp,
                color = p.accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { Backup.refresh(ctx); Ui.toast("已刷新备份列表") }
                    .padding(6.dp),
            )
        }
        Spacer(Modifier.height(9.dp))

        // 状态卡
        FrpCard(padding = PaddingValues(15.dp)) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(p.ok))
                    Spacer(Modifier.width(8.dp))
                    Text("本地备份已就绪", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                    Spacer(Modifier.weight(1f))
                    Text("${Backup.items.size} 份", fontSize = 11.sp, fontFamily = MonoFamily, color = p.muted2)
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    "上次备份：$lastText" + if (Backup.items.isEmpty()) " · 还没有任何备份文件" else " · 保留最近 $keep 份",
                    fontSize = 11.sp,
                    color = p.muted2,
                )
                Spacer(Modifier.height(11.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FrpButton("☁ 立即备份", onClick = { pickOpen = true }, primary = true, small = true)
                    FrpButton("恢复", onClick = onRestore, primary = false, small = true)
                }
                if (progress in 0..99) {
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(p.card2)
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth((progress.coerceIn(0, 100)) / 100f)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(p.accent)
                        )
                    }
                }
            }
        }
        tip?.let { (ok, msg) ->
            Spacer(Modifier.height(10.dp))
            FrpCard(padding = PaddingValues(12.dp)) {
                Text((if (ok) "✓ " else "⚠ ") + msg, fontSize = 11.5f.sp, color = if (ok) p.ok else p.err)
            }
        }

        CollapseHeader(
            title = "WebDAV 服务器",
            subtitle = when {
                Prefs.davUrl.isBlank() -> "未配置 · 点击展开填写"
                Prefs.davUrl.contains("jianguoyun") -> "坚果云 · ${Prefs.davDir}"
                else -> "自定义 · ${Prefs.davDir}"
            },
            open = davOpen,
            onToggle = { davOpen = !davOpen },
        )
        if (davOpen) FrpCard(padding = PaddingValues(15.dp)) {
            Column {
                val isNutstore = davUrl.contains("jianguoyun")
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    FrpChip("坚果云", isNutstore) {
                        davUrl = "https://dav.jianguoyun.com/dav/"
                        if (davDir.isBlank()) davDir = "frpmate"
                        Ui.toast("已切换到坚果云预设")
                    }
                    FrpChip("自定义", !isNutstore) {
                        if (isNutstore) davUrl = ""
                        Ui.toast("请填写你自己的 WebDAV 地址")
                    }
                }
                Spacer(Modifier.height(11.dp))
                LabeledInput("服务器地址", davUrl, { davUrl = it }, mono = true)
                Spacer(Modifier.height(9.dp))
                LabeledInput("账号（邮箱）", davUser, { davUser = it }, mono = true)
                Spacer(Modifier.height(9.dp))
                LabeledInput("应用密码", davPass, { davPass = it }, mono = true, password = !showPass, trailing = {
                    Text(
                        if (showPass) "🙈" else "👁",
                        fontSize = 12.sp,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { showPass = !showPass }.padding(4.dp),
                    )
                })
                Spacer(Modifier.height(9.dp))
                LabeledInput("远程目录", davDir, { davDir = it }, mono = true)
                Text(
                    "目录不存在时会自动逐级创建" ,
                    fontSize = 10.5.sp,
                    color = p.muted2,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Spacer(Modifier.height(11.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FrpButton("保存", onClick = {
                        Prefs.davUrl = davUrl.trim()
                        Prefs.davUser = davUser.trim()
                        // 之前只在「显示密码」时才写回，导致隐藏状态下保存永远不生效
                        Prefs.davPass = davPass
                        Prefs.davDir = davDir.trim().ifBlank { "frpmate" }
                        tip = true to "WebDAV 设置已保存"
                        Ui.toast("WebDAV 设置已保存")
                        // 保存后立刻用新设置拉一次远程列表，避免列表还显示旧账号的结果
                        scope.launch { Backup.refreshRemote(ctx) }
                    }, small = true)
                    FrpButton(if (testing) "测试中…" else "测试连接", onClick = {
                        if (testing) return@FrpButton
                        if (davUrl.isBlank() || davUser.isBlank() || davPass.isBlank()) {
                            tip = false to "请先填写服务器地址、账号与应用密码"
                            return@FrpButton
                        }
                        testing = true
                        tip = null
                        scope.launch {
                            val r = WebDav.test(davUrl.trim(), davDir.trim(), davUser.trim(), davPass)
                            tip = r.ok to r.message
                            testing = false
                            if (r.ok) {
                                Prefs.davUrl = davUrl.trim()
                                Prefs.davUser = davUser.trim()
                                Prefs.davPass = davPass
                                Prefs.davDir = davDir.trim().ifBlank { "frpmate" }
                            }
                        }
                    }, primary = false, small = true)
                }
            }
        }

        CollapseHeader(
            title = "自动备份",
            subtitle = when {
                !Prefs.autoBackup -> "已关闭"
                Prefs.backupFreq == "weekly" -> "每周 · 保留 ${Prefs.backupKeep} 份"
                Prefs.backupFreq == "change" -> "有变更时 · 保留 ${Prefs.backupKeep} 份"
                else -> "每天 · 保留 ${Prefs.backupKeep} 份"
            } + if (Prefs.backupWifiOnly) " · 仅 Wi-Fi" else "",
            open = autoOpen,
            onToggle = { autoOpen = !autoOpen },
        )
        if (autoOpen) FrpCard(padding = PaddingValues(horizontal = 15.dp, vertical = 4.dp)) {
            Column {
                SwitchRow("自动备份", "按计划把配置库备份到远程目录") {
                    FrpSwitch(autoBackup) { autoBackup = it; Prefs.autoBackup = it }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("备份频率", fontSize = 13.5.sp, color = p.text)
                        Text("到期后由前台服务或应用启动时执行", fontSize = 11.sp, color = p.muted2)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("daily" to "每天", "weekly" to "每周", "change" to "有变更").forEach { (k, l) ->
                            FrpChip(l, freq == k) { freq = k; Prefs.backupFreq = k }
                        }
                    }
                }
                SwitchRow("仅 Wi-Fi 下备份", "避免消耗移动数据") {
                    FrpSwitch(wifiOnly) { wifiOnly = it; Prefs.backupWifiOnly = it }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("保留份数", fontSize = 13.5.sp, color = p.text)
                        Text("超出后自动删除最旧的备份", fontSize = 11.sp, color = p.muted2)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(3, 5, 10).forEach { k ->
                            FrpChip("最近 $k 份", keep == k) { keep = k; Prefs.backupKeep = k; Backup.prune(ctx) }
                        }
                    }
                }
            }
        }

        SectionTitle("远程备份（${Backup.remote.size}）")
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (Backup.cloudReady()) "来自 ${Prefs.davUrl.trimEnd('/')}/${Prefs.davDir}" else "尚未配置 WebDAV 账号",
                fontSize = 11.sp,
                color = p.muted2,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            Text(
                when {
                    Backup.remoteLoading -> "拉取中…"
                    !Backup.cloudReady() -> "未配置"
                    else -> "↻ 刷新"
                },
                fontSize = 11.5f.sp,
                color = if (Backup.cloudReady()) p.accent else p.muted2,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = Backup.cloudReady() && !Backup.remoteLoading) {
                        scope.launch { Backup.refreshRemote(ctx) }
                    }
                    .padding(6.dp),
            )
        }
        when {
            !Backup.cloudReady() -> FrpCard(padding = PaddingValues(14.dp)) {
                Text(
                    "填写 WebDAV 账号后，这里会列出远程目录里的备份，可直接下载并恢复。",
                    fontSize = 11.5f.sp,
                    color = p.muted2,
                )
            }
            Backup.remoteError.isNotBlank() && Backup.remote.isEmpty() -> FrpCard(padding = PaddingValues(14.dp)) {
                Text("⚠ ${Backup.remoteError}", fontSize = 11.5f.sp, color = p.err)
            }
            Backup.remote.isEmpty() && !Backup.remoteLoading -> FrpCard(padding = PaddingValues(14.dp)) {
                Text("远程目录里还没有备份文件，先「立即备份」并勾选「上传到云端」。", fontSize = 11.5f.sp, color = p.muted2)
            }
            else -> Backup.remote.forEachIndexed { i, item ->
                if (i > 0) Spacer(Modifier.height(8.dp))
                FrpCard(padding = PaddingValues(13.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(p.accent2.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center,
                        ) { Text("☁", fontSize = 15.sp) }
                        Spacer(Modifier.width(11.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                item.name,
                                fontSize = 12.5f.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.text,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                            Text(item.sizeText, fontSize = 11.sp, color = p.muted2)
                        }
                        FrpButton(
                            if (downloading == item.name) "恢复中…" else "恢复",
                            onClick = {
                                if (downloading.isNotBlank()) return@FrpButton
                                // 与本地恢复同一套流程：先下载到本地备份列表，再进入「恢复」页
                                // 由用户选择备份文件、勾选恢复项并二次确认，绝不直接覆盖
                                downloading = item.name
                                scope.launch {
                                    val f = Backup.downloadRemote(ctx, item.name)
                                    if (f == null) {
                                        val why: String = Backup.remoteError.ifBlank { "下载失败" }
                                        tip = false to why
                                    } else {
                                        Backup.refresh(ctx)
                                        tip = true to "已下载「${item.name}」，请在恢复页确认恢复内容"
                                        onRestoreRemote(item.name)
                                    }
                                    downloading = ""
                                }
                            },
                            primary = false,
                            small = true,
                            modifier = Modifier.width(64.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "🗑",
                            fontSize = 12.sp,
                            color = p.muted2,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                                Ui.askConfirm(
                                    ConfirmRequest(
                                        title = "删除远程备份",
                                        message = "将从云端删除「${item.name}」，本机备份不受影响。",
                                        confirmLabel = "删除",
                                        danger = true,
                                        onConfirm = {
                                            scope.launch {
                                                if (Backup.deleteRemote(ctx, item.name)) {
                                                    Ui.toast("已删除 ${item.name}")
                                                } else {
                                                    val why: String = Backup.remoteError.ifBlank { "删除失败" }
                                                    tip = false to why
                                                }
                                            }
                                        },
                                    )
                                )
                            }.padding(6.dp),
                        )
                    }
                }
            }
        }

        SectionTitle("本地备份（${Backup.items.size}）")
        if (Backup.items.isEmpty()) {
            FrpCard(padding = PaddingValues(16.dp)) {
                Text("暂无备份文件\nfiles/frp/backups/ 下会保存 backup-yyyyMMdd-HHmmss.zip", fontSize = 11.5.sp, color = p.muted2)
            }
        } else {
            Backup.items.forEach { item ->
                Spacer(Modifier.height(8.dp))
                BackupRow(item, onRestore = onRestore, onDelete = {
                    // 全局约束：所有删除都要二次确认
                    Ui.askConfirm(
                        ConfirmRequest(
                            title = "删除备份",
                            message = "「${item.file.name}」将从本机删除，无法恢复。",
                            confirmLabel = "删除",
                            danger = true,
                            onConfirm = {
                                Backup.delete(ctx, item.file)
                                Ui.toast("已删除 ${item.file.name}")
                            },
                        )
                    )
                })
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "备份包含：configs.json（服务器 / 代理库 / visitors / 手写原文）+ 勾选的设置分组（运行、内核、通知、界面、MCP、备份）+ 可选运行日志。\n" +
                "自动备份固定包含配置与全部设置分组；勾选「上传到云端」后 zip 会传到上面的 WebDAV 目录。",
            fontSize = 10.5.sp,
            color = p.muted2,
        )
        Spacer(Modifier.height(10.dp))
    }

    if (pickOpen) {
        BackupPickDialog(
            hasCloud = Prefs.davUrl.isNotBlank() && Prefs.davUser.isNotBlank() && Prefs.davPass.isNotBlank(),
            onCancel = { pickOpen = false },
            onConfirm = { opts ->
                pickOpen = false
                scope.launch {
                    progress = 0
                    val item = Backup.create(ctx, opts)
                    progress = 100
                    progress = -1
                    if (item != null) {
                        Ui.toast("已创建 ${item.file.name}（${item.sizeText}）" + if (opts.upload) " · 已上传云端" else "")
                        tip = true to buildString {
                            append("备份完成：${item.file.name} · ${item.sizeText}")
                            if (opts.upload) append(" · 已上传到 WebDAV")
                        }
                    } else {
                        tip = false to "创建失败：configs.json 不存在"
                    }
                }
            },
        )
    }
}

/** 可折叠分组标题：左侧标题 + 右侧摘要与箭头（点击展开/收起）。 */
@Composable
private fun CollapseHeader(
    title: String,
    subtitle: String,
    open: Boolean,
    onToggle: () -> Unit,
) {
    val p = LocalFrpPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onToggle() }
            .padding(start = 4.dp, end = 4.dp, top = 18.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = androidx.compose.ui.text.TextStyle(
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.2.sp,
            ),
            color = p.muted2,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            subtitle,
            fontSize = 10.5f.sp,
            color = p.muted2,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(if (open) "▴" else "▾", fontSize = 11.sp, color = p.accent)
    }
}

/** 立即备份前的「备份内容选择」弹窗（与确认弹窗同一套视觉：卡角 18、scrim 0.45）。 */
@Composable
private fun BackupPickDialog(
    hasCloud: Boolean,
    onCancel: () -> Unit,
    onConfirm: (BackupOptions) -> Unit,
) {
    val p = LocalFrpPalette.current
    var configs by remember { mutableStateOf(true) }
    var settings by remember { mutableStateOf(true) }
    var groups by remember { mutableStateOf(Prefs.BACKUP_GROUPS.keys.toList()) }
    var logs by remember { mutableStateOf(false) }
    var upload by remember { mutableStateOf(hasCloud) }

    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 30.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(p.card)
                .border(1.dp, p.line2, RoundedCornerShape(18.dp))
                .padding(18.dp)
        ) {
            Column {
                Text("立即备份", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = p.text)
                Spacer(Modifier.height(6.dp))
                Text("选择要打包的内容", fontSize = 12.5.sp, color = p.muted2)
                Spacer(Modifier.height(12.dp))
                Column(
                    Modifier
                        .heightIn(max = 430.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    CheckItem("服务器与代理配置", "configs.json：服务器、全局代理库、visitors、手写原文", configs) { configs = it }
                    CheckItem("应用设置", "下列分组会一起打进 settings/settings.json", settings) { settings = it }
                    if (settings) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 31.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (groups.size == Prefs.BACKUP_GROUPS.size) "全部已选" else "已选 ${groups.size}/${Prefs.BACKUP_GROUPS.size}",
                                fontSize = 11.sp,
                                color = p.muted2,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                if (groups.size == Prefs.BACKUP_GROUPS.size) "清空" else "全选",
                                fontSize = 11.5f.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.accent,
                                modifier = Modifier.clickable {
                                    groups = if (groups.size == Prefs.BACKUP_GROUPS.size) emptyList()
                                    else Prefs.BACKUP_GROUPS.keys.toList()
                                },
                            )
                        }
                        Prefs.BACKUP_GROUPS.keys.forEach { g ->
                            CheckItem(
                                Prefs.BACKUP_GROUP_NAMES[g] ?: g,
                                groupHint(g),
                                groups.contains(g),
                                Modifier.padding(start = 31.dp),
                            ) { on ->
                                groups = if (on) groups + g else groups - g
                            }
                        }
                    }
                    CheckItem("运行日志", "logs/frpc.log 末尾内容", logs) { logs = it }
                    CheckItem("上传到云端", if (hasCloud) "WebDAV 已配置" else "未配置 WebDAV，将仅保存本地", upload) { upload = it }
                    if (settings && (groups.contains("mcp") || groups.contains("backup"))) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "⚠ 勾选的「MCP 工具设置」含 Bearer 密钥、「备份设置」含 WebDAV 密码，请把备份文件当敏感文件保管。",
                            fontSize = 10.5.sp,
                            color = p.warn,
                            lineHeight = 15.sp,
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DialogButton("取消", false, p.muted, p.card2, p.line2, Modifier.weight(1f)) { onCancel() }
                    DialogButton("开始备份", true, Color.White, p.accent, p.accent.copy(alpha = 0.5f), Modifier.weight(1f)) {
                        onConfirm(
                            BackupOptions(
                                configs = configs,
                                settingsGroups = if (settings) groups.toSet() else emptySet(),
                                logs = logs,
                                upload = upload && hasCloud,
                            )
                        )
                    }
                }
            }
        }
    }
}

/** 分组一行说明：告诉用户这一组里到底有什么，避免勾了却不知道备份了什么。 */
private fun groupHint(g: String): String = when (g) {
    "run" -> "开机自启、前台常驻、断线重连、智能省电"
    "kernel" -> "哪几个 frp 内核被启用（关闭的内核配置页不显示）"
    "notify" -> "通知样式/级别/显示内容/声音震动/快捷动作"
    "ui" -> "深色主题、日志换行与精简、界面语言"
    "mcp" -> "MCP 开关、端口、局域网访问、Bearer 密钥"
    "backup" -> "WebDAV 地址账号目录、自动备份频率与保留份数"
    else -> ""
}

@Composable
private fun CheckItem(
    title: String,
    desc: String,
    checked: Boolean,
    modifier: Modifier = Modifier,
    onChange: (Boolean) -> Unit,
) {
    val p = LocalFrpPalette.current
    Row(
        modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(20.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(if (checked) p.accent else p.card2)
                .border(1.dp, if (checked) p.accent else p.line2, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) Text("✓", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, color = p.text)
            Text(desc, fontSize = 11.sp, color = p.muted2, modifier = Modifier.padding(top = 1.dp))
        }
    }
}

@Composable
private fun DialogButton(
    label: String,
    primary: Boolean,
    textColor: Color,
    bg: Color,
    borderColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .height(42.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(11.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = if (primary) textColor else LocalFrpPalette.current.muted,
        )
    }
}

@Composable
private fun BackupRow(item: BackupItem, onRestore: () -> Unit, onDelete: () -> Unit) {
    val p = LocalFrpPalette.current
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.US) }
    FrpCard(padding = PaddingValues(13.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) { Text("🗄", fontSize = 15.sp) }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(fmt.format(Date(item.file.lastModified())) + " 备份", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                Text(
                    "${item.serverCount} 套配置 · ${item.proxyCount} 个代理 · ${item.sizeText}",
                    fontSize = 11.sp,
                    color = p.muted2,
                )
            }
            FrpButton("恢复", onClick = onRestore, primary = false, small = true, modifier = Modifier.width(64.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                "🗑",
                fontSize = 12.sp,
                color = p.muted2,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onDelete() }.padding(6.dp),
            )
        }
    }
}

@Composable
private fun LabeledInput(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    mono: Boolean = false,
    password: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val p = LocalFrpPalette.current
    Column {
        Text(label, fontSize = 10.5.sp, color = p.muted2)
        Spacer(Modifier.height(4.dp))
        FrpInput(value, onChange, mono = mono, password = password, trailing = trailing)
    }
}