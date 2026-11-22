package com.w2018.frpmate.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.w2018.frpmate.core.AppState
import com.w2018.frpmate.core.ConfigStore
import com.w2018.frpmate.core.ProxyCfg
import com.w2018.frpmate.ui.ConfirmRequest
import com.w2018.frpmate.ui.Ui
import com.w2018.frpmate.ui.components.FrpButton
import com.w2018.frpmate.ui.components.FrpSwitch
import com.w2018.frpmate.ui.components.FrpTag
import com.w2018.frpmate.ui.components.SectionTitle
import com.w2018.frpmate.ui.theme.Dimens
import com.w2018.frpmate.ui.theme.LocalFrpPalette
import com.w2018.frpmate.ui.theme.MonoFamily
import com.w2018.frpmate.ui.theme.tagBg
import com.w2018.frpmate.ui.theme.tagFg

/**
 * 代理库：**全局**代理列表（不隶属于某台服务器）。
 * 一条代理只需维护一次，可在任意多台服务器里勾选使用；本页显示它被多少台服务器引用。
 */
@Composable
fun ProxiesScreen(onEdit: (Int) -> Unit, onCreate: () -> Unit, onTemplates: () -> Unit) {
    val p = LocalFrpPalette.current
    val active = ConfigStore.active()
    val list = ConfigStore.proxies
    @Suppress("UNUSED_VARIABLE") val cfgRev = ConfigStore.rev

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Dimens.pagePadding)
            .padding(top = 6.dp, bottom = 90.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "代理库 · ${list.size}",
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.2.sp,
                color = p.muted2,
                modifier = Modifier.weight(1f),
            )
            FrpButton("＋ 添加代理", onClick = { onCreate() }, small = true)
        }
        Text(
            "代理只添加一次，可被多台服务器复用",
            fontSize = 11.sp,
            color = p.muted2,
            modifier = Modifier.padding(bottom = 12.dp),
        )

        if (list.isEmpty()) {
            Text("还没有代理，点击「添加代理」或使用模板", fontSize = 12.sp, color = p.muted2)
        }

        list.forEachIndexed { i, cfg ->
            val used = ConfigStore.useCount(cfg.id)
            val inActive = active?.proxyIds?.contains(cfg.id) == true
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = if (i == list.lastIndex) 0.dp else 9.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(p.card2)
                    .border(1.dp, p.line, RoundedCornerShape(13.dp))
                    .clickable { onEdit(i) }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(p.tagBg(cfg.type)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(iconFor(cfg.type), fontSize = 18.sp, color = p.tagFg(cfg.type))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            cfg.name,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.width(7.dp))
                        FrpTag(cfg.type)
                    }
                    Text(
                        targetText(cfg),
                        fontSize = 11.5f.sp,
                        fontFamily = MonoFamily,
                        color = p.muted2,
                        modifier = Modifier.padding(top = 2.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        buildString {
                            append(if (used > 1) "被 $used 台服务器使用" else "仅 1 台服务器使用")
                            when {
                                !cfg.enabled && inActive -> append(" · 已在本机停用")
                                !cfg.enabled -> append(" · 未加入当前服务器")
                                inActive -> append(" · 当前已启用")
                                else -> append(" · 当前未启用")
                            }
                        },
                        fontSize = 10.5f.sp,
                        color = if (inActive && cfg.enabled) p.accent else p.muted2,
                        modifier = Modifier.padding(top = 1.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(6.dp))
                var on by remember(cfg) { mutableStateOf(cfg.enabled) }
                FrpSwitch(on) { v ->
                    on = v
                    cfg.enabled = v
                    ConfigStore.save()
                    // 引用了这个代理且正在运行的服务器：立刻热重载，配置里就不再有这条代理
                    val affected = ConfigStore.servers.filter { it.proxyIds.contains(cfg.id) && AppState.isRunning(it.id) }
                    val ok = AppState.reloadServers(affected.map { it.id })
                    val tail = when {
                        affected.isEmpty() -> ""
                        ok -> "，已热重载 ${affected.size} 台服务器"
                        else -> "，热重载失败（重启服务器后生效）"
                    }
                    Ui.toast(if (v) "已启用 ${cfg.name}$tail" else "已停用 ${cfg.name}$tail")
                }
                Spacer(Modifier.width(4.dp))
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            Ui.askConfirm(
                                ConfirmRequest(
                                    title = "删除代理",
                                    message = if (used > 0)
                                        "「${cfg.name}」正被 $used 台服务器使用，删除后会同时从这些服务器移除，无法恢复。"
                                    else
                                        "代理「${cfg.name}」将被删除，无法恢复。",
                                    confirmLabel = "删除",
                                    danger = true,
                                    onConfirm = {
                                        ConfigStore.removeProxy(cfg.id)
                                        Ui.toast("已删除「${cfg.name}」")
                                    },
                                )
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("🗑", fontSize = 13.sp)
                }
            }
        }

        if (active != null && active.visitors.isNotEmpty()) {
            SectionTitle("访问者 visitors · ${active.name}")
            active.visitors.forEachIndexed { i, v ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(13.dp))
                        .background(p.card2)
                        .border(1.dp, p.line, RoundedCornerShape(13.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(p.warn.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) { Text("🔑", fontSize = 15.sp) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(v.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = p.text)
                            Spacer(Modifier.width(7.dp))
                            FrpTag(v.type)
                        }
                        Text(
                            ":${v.bindPort} → ${v.serverName}",
                            fontSize = 11.5f.sp,
                            fontFamily = MonoFamily,
                            color = p.muted2,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    Box(
                        Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                Ui.askConfirm(
                                    ConfirmRequest(
                                        title = "删除访问者",
                                        message = "访问者「${v.name}」将被移除，无法恢复。",
                                        confirmLabel = "删除",
                                        danger = true,
                                        onConfirm = {
                                            ConfigStore.removeVisitor(active, i)
                                            Ui.toast("已删除「${v.name}」")
                                        },
                                    )
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("🗑", fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(9.dp))
            }
        }

        Spacer(Modifier.height(12.dp))
        FrpButton("📦 从模板添加", onClick = onTemplates, primary = false)
    }
}

private fun iconFor(type: String): String = when (type) {
    "tcp" -> "⇄"
    "udp" -> "◍"
    "http" -> "🌐"
    "https" -> "🔒"
    "stcp" -> "🔑"
    "sudp" -> "🔐"
    "xtcp" -> "⚡"
    else -> "◇"
}

fun targetText(cfg: ProxyCfg): String {
    val local = "${cfg.localIp}:${cfg.localPort}"
    val remote = when (cfg.type) {
        "tcp", "udp" -> if (cfg.remotePort > 0) "→ ${cfg.remotePort}" else ""
        "http", "https" -> when {
            cfg.customDomains.isNotBlank() -> "→ ${cfg.customDomains}"
            cfg.subdomain.isNotBlank() -> "→ ${cfg.subdomain}.frps"
            else -> ""
        }
        else -> if (cfg.secretKey.isNotBlank()) "→ secretKey ●●●" else ""
    }
    return "$local $remote".trim()
}
