package com.w2018.frpmate.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.w2018.frpmate.core.Backup
import com.w2018.frpmate.core.AppState
import com.w2018.frpmate.core.AppRestart
import com.w2018.frpmate.core.Prefs
import com.w2018.frpmate.service.McpService
import com.w2018.frpmate.ui.ConfirmRequest
import com.w2018.frpmate.ui.Ui
import com.w2018.frpmate.ui.components.FrpButton
import com.w2018.frpmate.ui.components.FrpCard
import com.w2018.frpmate.ui.components.SectionTitle
import com.w2018.frpmate.ui.theme.Dimens
import com.w2018.frpmate.ui.theme.LocalFrpPalette
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val RESTORE_ITEMS = listOf(
    "服务器与代理配置" to "服务器地址、鉴权、传输、日志、代理库、visitors、手写原文",
    "应用设置" to "运行 / 内核 / 通知 / 界面 / MCP / 备份 六组（备份里勾了哪组就恢复哪组）",
    "运行日志" to "仅用于排查，不建议恢复",
)

@Composable
fun RestoreScreen(onBack: () -> Unit, preselectName: String? = null) {
    val p = LocalFrpPalette.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }

    Backup.refresh(ctx)
    var picked by remember { mutableStateOf(0) }
    var checked by remember { mutableStateOf(setOf(0, 1)) }
    var conflict by remember { mutableStateOf("overwrite") }
    var done by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    // 从「远程备份」进入时，自动选中刚下载的那份文件
    LaunchedEffect(preselectName, Backup.items.size) {
        if (!preselectName.isNullOrBlank()) {
            val idx = Backup.items.indexOfFirst { it.file.name == preselectName }
            if (idx >= 0) picked = idx
        }
    }

    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(4.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Dimens.pagePadding)
                .padding(bottom = 12.dp)
        ) {
            SectionTitle("选择备份文件")
            if (Backup.items.isEmpty()) {
                FrpCard(padding = PaddingValues(16.dp)) {
                    Text("暂无可用备份，请先到备份页创建。", fontSize = 11.5f.sp, color = p.muted2)
                }
            } else {
                Backup.items.forEachIndexed { i, item ->
                    val on = picked == i
                    Spacer(Modifier.height(8.dp))
                    FrpCard(
                        padding = PaddingValues(13.dp),
                        modifier = Modifier.clickable { picked = i },
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(18.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (on) p.accent else p.card2)
                                    .padding(if (on) 5.dp else 0.dp)
                            ) {
                                if (on) Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(p.surface))
                            }
                            Spacer(Modifier.width(11.dp))
                            Column(Modifier.weight(1f)) {
                                Text(fmt.format(Date(item.file.lastModified())), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                                Text(
                                    "${item.serverCount} 套配置 · ${item.proxyCount} 个代理 · ${item.sizeText}",
                                    fontSize = 11.sp,
                                    color = p.muted2,
                                )
                            }
                            if (on) Text("✓", fontSize = 12.sp, color = p.accent)
                        }
                    }
                }
            }

            SectionTitle("恢复内容")
            FrpCard(padding = PaddingValues(horizontal = 15.dp, vertical = 4.dp)) {
                Column {
                    RESTORE_ITEMS.forEachIndexed { i, (title, desc) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    checked = if (checked.contains(i)) checked - i else checked + i
                                }
                                .padding(vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .size(18.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (checked.contains(i)) p.accent else p.card2),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (checked.contains(i)) Text("✓", fontSize = 11.sp, color = p.surface, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(11.dp))
                            Column(Modifier.weight(1f)) {
                                Text(title, fontSize = 13.5f.sp, color = p.text)
                                Text(desc, fontSize = 11.sp, color = p.muted2)
                            }
                        }
                    }
                }
            }

            SectionTitle("同名配置冲突")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("overwrite" to "覆盖本机", "keep" to "保留两者", "skip" to "跳过").forEach { (k, l) ->
                    Chip(l, conflict == k) { conflict = k }
                }
            }

            Spacer(Modifier.height(12.dp))
            FrpCard(padding = PaddingValues(12.dp)) {
                Text(
                    "⚠ 恢复会用备份里的配置库覆盖本机配置库。当前若有运行中的连接，建议先断开再恢复，避免配置与运行状态不一致。",
                    fontSize = 11.sp,
                    color = p.warn,
                )
            }

            done?.let { (ok, msg) ->
                Spacer(Modifier.height(10.dp))
                FrpCard(padding = PaddingValues(12.dp)) {
                    Text((if (ok) "✓ " else "⚠ ") + msg, fontSize = 11.5f.sp, color = if (ok) p.ok else p.err)
                }
            }

            Spacer(Modifier.height(6.dp))
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Dimens.pagePadding)
                .padding(bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            FrpButton("取消", onClick = onBack, primary = false, modifier = Modifier.weight(1f), height = 46.dp)
            FrpButton("恢复到本机", onClick = {
                val item = Backup.items.getOrNull(picked)
                if (item == null) {
                    done = false to "请先选择一份备份"
                } else if (checked.isEmpty()) {
                    done = false to "请至少勾选一项恢复内容"
                } else if (!checked.contains(0)) {
                    done = false to "「服务器与代理配置」是恢复的主体，请勾选"
                } else if (AppState.running) {
                    done = false to "内核运行中，请先断开连接再恢复"
                } else {
                    scope.launch {
                        val r = Backup.restore(ctx, item.file, applySettings = checked.contains(1))
                        if (r.ok) {
                            val msg = buildString {
                                append("已恢复 ${r.servers} 套服务器配置")
                                if (r.settingsKeys > 0) append(" · ${r.settingsKeys} 项设置")
                                if (r.legacySettings) append(" · 旧版整包设置（重启后生效）")
                            }
                            Ui.toast(msg)
                            if (r.mcpTouched || r.legacySettings) {
                                if (Prefs.mcpEnabled) McpService.requestStart(ctx) else McpService.requestStop(ctx)
                            }
                            if (r.kernelTouched || r.legacySettings) {
                                Ui.askConfirm(
                                    ConfirmRequest(
                                        title = "需要重启应用",
                                        message = if (r.legacySettings) "恢复的是旧版整包设置，需要重启应用才能全部生效。"
                                        else "内核启用状态已被恢复，需要重启应用才会按新的内核布局加载。",
                                        confirmLabel = "立即重启",
                                        cancelLabel = "稍后手动重启",
                                        onConfirm = { AppRestart.restart(ctx) },
                                    )
                                )
                            }
                            done = null
                            onBack()
                        } else {
                            done = false to "恢复失败：备份文件损坏或格式不符"
                        }
                    }
                }
            }, primary = true, modifier = Modifier.weight(1f), height = 46.dp)
        }
    }
}

@Composable
private fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    val p = LocalFrpPalette.current
    Box(
        Modifier
            .clip(RoundedCornerShape(Dimens.chipRadius))
            .background(if (on) p.accent.copy(alpha = 0.16f) else p.card)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(text, fontSize = 11.5f.sp, color = if (on) p.accent else p.muted)
    }
}
