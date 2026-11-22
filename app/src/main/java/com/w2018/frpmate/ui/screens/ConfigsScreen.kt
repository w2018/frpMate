package com.w2018.frpmate.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.w2018.frpmate.core.AppState
import com.w2018.frpmate.core.ConfigStore
import com.w2018.frpmate.core.Kernel
import com.w2018.frpmate.ui.Ui
import com.w2018.frpmate.ui.components.FrpButton
import com.w2018.frpmate.ui.components.FrpCard
import com.w2018.frpmate.ui.components.FrpChip
import com.w2018.frpmate.ui.components.FrpInput
import com.w2018.frpmate.ui.components.SectionTitle
import com.w2018.frpmate.ui.theme.Dimens
import com.w2018.frpmate.ui.theme.LocalFrpPalette
import com.w2018.frpmate.ui.theme.MonoFamily

@Composable
fun ConfigsScreen(
    onOpen: (String) -> Unit,
    onNewDraft: (com.w2018.frpmate.core.ServerCfg) -> Unit,
    onTemplates: () -> Unit,
    onRaw: () -> Unit,
) {
    val p = LocalFrpPalette.current
    val ctx = LocalContext.current
    @Suppress("UNUSED_VARIABLE") val cfgRev = ConfigStore.rev
    var q by remember { mutableStateOf("") }
    var showPresets by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<com.w2018.frpmate.core.ServerCfg?>(null) }
    val list = ConfigStore.servers.filter {
        q.isBlank() || it.name.contains(q, true) || it.serverAddr.contains(q, true)
    }

    // 导入文件：系统文件选择器 → 读文本 → 解析成草稿服务器（进入编辑页，点保存才落盘）
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching {
                ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (text.isNullOrBlank()) {
                Ui.toast("读取失败：文件为空或无法访问")
            } else {
                val fileName = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: ""
                val s = ConfigStore.parseConfig(text, fileName)
                if (s == null) {
                    Ui.toast("导入失败：文件内容为空")
                } else {
                    pendingImport = s
                }
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Dimens.pagePadding)
            .padding(top = 6.dp, bottom = 90.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                FrpInput(q, { q = it }, placeholder = "搜索配置 / 服务器地址")
            }
            Spacer(Modifier.width(9.dp))
            FrpButton("＋ 新建", onClick = {
                onNewDraft(ConfigStore.newServerDraft())
            }, small = true)
        }

        SectionTitle("服务器")
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            list.forEach { s ->
            val active = s.enabled
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(13.dp))
                    .background(p.card2)
                    .border(
                        1.dp,
                        if (active) p.ok.copy(alpha = 0.55f) else p.line,
                        RoundedCornerShape(13.dp),
                    )
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 激活开关：激活的服务器会各自跑一个实例（可多台同时激活）
                Box(
                    Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (active) p.ok.copy(alpha = 0.16f) else p.accent.copy(alpha = 0.10f))
                        .clickable {
                            if (active) {
                                s.enabled = false
                                ConfigStore.save()
                                Ui.toast("已停用「${s.name}」")
                            } else {
                                s.enabled = true
                                ConfigStore.save()
                                Ui.toast("已激活「${s.name}」，回首页点启动连接")
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (active) "✓" else "○",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (active) p.ok else p.muted2,
                    )
                }
                Spacer(Modifier.width(11.dp))
                Row(
                    Modifier.weight(1f).clickable { onOpen(s.id) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                s.name,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (active) {
                                Spacer(Modifier.width(6.dp))
                                InUseTag()
                            }
                        }
                        Text(
                            "${s.serverAddr}:${s.serverPort} · ${ConfigStore.proxiesFor(s).size} 个代理",
                            fontSize = 11.5f.sp,
                            fontFamily = MonoFamily,
                            color = p.muted2,
                            modifier = Modifier.padding(top = 2.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                // 内核版本标识：每台服务器可独立选择
                Text(
                    s.kernelVersion,
                    fontSize = 9.5f.sp,
                    fontFamily = MonoFamily,
                    fontWeight = FontWeight.Bold,
                    color = if (Kernel.of(s.kernelVersion).legacy) p.warn else p.accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (Kernel.of(s.kernelVersion).legacy) p.warn.copy(alpha = 0.15f)
                            else p.accent.copy(alpha = 0.15f)
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("›", fontSize = 15.sp, color = p.muted2)
            }
            }
        }
        if (list.isEmpty()) {
            Text("没有匹配的服务器", fontSize = 12.sp, color = p.muted2, modifier = Modifier.padding(12.dp))
        }

        SectionTitle("快速开始")
        FrpCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(14.dp)) {
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FrpChip("☰ 服务端模板", false, Modifier.weight(1f).height(44.dp)) { showPresets = true }
                    FrpChip("✎ 手写文本", false, Modifier.weight(1f).height(44.dp)) { onRaw() }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FrpChip("📥 导入文件", false, Modifier.weight(1f).height(44.dp)) {
                        filePicker.launch(arrayOf("text/plain", "application/octet-stream", "*/*"))
                    }
                    FrpChip("📋 剪贴板", false, Modifier.weight(1f).height(44.dp)) {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val text = cm?.primaryClip?.takeIf { it.itemCount > 0 }
                            ?.getItemAt(0)?.coerceToText(ctx)?.toString()
                        if (text.isNullOrBlank()) {
                            Ui.toast("剪贴板为空")
                        } else {
                            val s = ConfigStore.parseConfig(text, "剪贴板配置")
                            if (s == null) {
                                Ui.toast("剪贴板内容为空")
                            } else {
                                pendingImport = s
                            }
                        }
                    }
                }
            }
        }

        SectionTitle("导入 / 导出")
        FrpCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(14.dp)) {
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("配置文件格式", fontSize = 11.5f.sp, color = p.muted2, modifier = Modifier.weight(1f))
                    Text("TOML · INI · YAML · JSON", fontSize = 11.sp, fontFamily = MonoFamily, color = p.muted)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "导入或粘贴后进入编辑页，点「保存」才写入；运行时原样使用。",
                    fontSize = 11.5f.sp,
                    color = p.muted2,
                )
            }
        }

        if (showPresets) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showPresets = false },
                title = { Text("选择服务端模板", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text) },
                text = {
                    Column {
                        val presets = listOf(
                            Triple("最简 Token 直连", "TCP 7000 · 明文，适合自建 frps", 0),
                            Triple("TLS 加密（推荐）", "transport.tls.enable · 抗审查、更安全", 1),
                            Triple("旧版 INI 服务端", "使用 v0.53.2 内核，兼容老服务端", 2),
                        )
                        presets.forEach { (title, desc, kind) ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        val s = ConfigStore.newServerDraft()
                                        when (kind) {
                                            0 -> { s.serverAddr = ""; s.serverPort = 7000; s.tlsEnable = false }
                                            1 -> { s.serverAddr = ""; s.serverPort = 7000; s.tlsEnable = true }
                                            else -> { s.serverAddr = ""; s.serverPort = 7000; s.kernelVersion = Kernel.V53.id }
                                        }
                                        showPresets = false
                                        onNewDraft(s)
                                    }
                                    .padding(vertical = 9.dp),
                            ) {
                                Text(title, fontSize = 13.5f.sp, fontWeight = FontWeight.Bold, color = p.text)
                                Text(desc, fontSize = 11.sp, color = p.muted2)
                            }
                        }
                    }
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = { showPresets = false }) {
                        Text("取消", color = p.muted2)
                    }
                },
            )
        }

        // 导入前的确认弹窗：展示即将导入的服务器参数与代理清单
        pendingImport?.let { s ->
            val pxs = s.importedProxies ?: mutableListOf()
            val isIni = s.kernelVersion == "v0.53.2"
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { pendingImport = null },
                title = { Text("确认导入", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = p.text) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text("服务器：${s.name}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.text)
                        Text("地址：${s.serverAddr}:${s.serverPort}", fontSize = 12.sp, color = p.muted2)
                        Text(
                            "内核：${s.kernelVersion} · 格式 ${s.configFormat.ifBlank { if (isIni) "INI" else "TOML" }}",
                            fontSize = 12.sp, color = p.muted2,
                        )
                        Text("鉴权：${s.authMethod}", fontSize = 12.sp, color = p.muted2)
                        val paramCount = if (s.rawConfig.isNotBlank()) s.rawConfig.lines().count { it.contains('=') || it.contains(':') } else 0
                        Text("参数：原文 ${s.rawConfig.lines().size} 行" + if (paramCount > 0) " · 约 $paramCount 项" else "", fontSize = 12.sp, color = p.muted2)
                        Spacer(Modifier.height(10.dp))
                        Text("代理 ${pxs.size} 个", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.text)
                        if (pxs.isEmpty()) {
                            Text("（无代理）", fontSize = 12.sp, color = p.muted2)
                        } else {
                            pxs.forEach { px ->
                                val hint = when (px.type) {
                                    "tcp", "udp" -> "${px.localPort} → ${px.remotePort}"
                                    "http", "https" -> listOf(px.customDomains, px.subdomain).filter { it.isNotBlank() }.joinToString(",")
                                    else -> px.type
                                }
                                Text("• ${px.name}  ${px.type}  $hint", fontSize = 12.sp, color = p.text)
                            }
                        }
                        val vss = s.verIdVisitors ?: mutableListOf()
                        if (vss.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            Text("访问者 ${vss.size} 个", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.text)
                            vss.forEach { v ->
                                Text("• ${v.name}  ${v.type}  → ${v.bindAddr}:${v.bindPort}", fontSize = 12.sp, color = p.text)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("确认后进入编辑页，点「保存」才真正写入。", fontSize = 11.5.sp, color = p.warn)
                    }
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = {
                        val x = s; pendingImport = null; onNewDraft(x)
                    }) { Text("确认导入", color = p.accent) }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = { pendingImport = null }) {
                        Text("取消", color = p.muted2)
                    }
                },
            )
        }
    }
}

/** 小尺寸「使用中」标签（对应原型 .tg）。 */
@Composable
private fun InUseTag() {
    val p = LocalFrpPalette.current
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(p.ok.copy(alpha = 0.16f))
            .padding(horizontal = 9.dp, vertical = 3.dp)
    ) {
        Text("已激活", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.3.sp, color = p.ok)
    }
}
