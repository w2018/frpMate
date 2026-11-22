package com.w2018.frpmate.ui.screens


import androidx.compose.foundation.background

import androidx.compose.foundation.border

import androidx.compose.foundation.clickable

import androidx.compose.foundation.layout.Box

import androidx.compose.foundation.layout.Column

import androidx.compose.foundation.layout.PaddingValues

import androidx.compose.foundation.layout.Row

import androidx.compose.foundation.layout.Spacer

import androidx.compose.foundation.layout.fillMaxSize

import androidx.compose.foundation.layout.fillMaxWidth

import androidx.compose.foundation.layout.height

import androidx.compose.foundation.layout.padding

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

import androidx.compose.ui.text.input.KeyboardType

import androidx.compose.ui.unit.dp

import androidx.compose.ui.unit.sp

import com.w2018.frpmate.core.ConfigStore

import com.w2018.frpmate.core.ProxyCfg

import com.w2018.frpmate.ui.ConfirmRequest

import com.w2018.frpmate.ui.Ui

import com.w2018.frpmate.ui.components.FieldLabel

import com.w2018.frpmate.ui.components.FrpButton

import com.w2018.frpmate.ui.components.FrpCard

import com.w2018.frpmate.ui.components.FrpChip

import com.w2018.frpmate.ui.components.FrpInput

import com.w2018.frpmate.ui.components.FrpSeg
import com.w2018.frpmate.ui.components.FrpSwitch
import com.w2018.frpmate.ui.components.FrpTextArea

import com.w2018.frpmate.ui.components.SectionTitle

import com.w2018.frpmate.ui.components.SwitchRow

import com.w2018.frpmate.ui.theme.Dimens

import com.w2018.frpmate.ui.theme.LocalFrpPalette

import com.w2018.frpmate.ui.theme.MonoFamily

private val TYPES = listOf("tcp", "udp", "http", "https", "stcp", "sudp", "xtcp")

@Composable
fun ProxyEditScreen(index: Int, onBack: () -> Unit, draft: ProxyCfg? = null) {
    val p = LocalFrpPalette.current
    // draft != null 表示「从模板新建」：此时对象尚未加入代理库，保存时才写入
    val cfg: ProxyCfg = draft ?: ConfigStore.proxies.getOrNull(index) ?: return

    var name by remember { mutableStateOf(cfg.name) }
    var type by remember { mutableStateOf(cfg.type) }
    var localIp by remember { mutableStateOf(cfg.localIp) }
    var localPort by remember { mutableStateOf(cfg.localPort.toString()) }
    var remotePort by remember { mutableStateOf(cfg.remotePort.toString()) }
    var domains by remember { mutableStateOf(cfg.customDomains) }
    var subdomain by remember { mutableStateOf(cfg.subdomain) }
    var secret by remember { mutableStateOf(cfg.secretKey) }
    var localPath by remember { mutableStateOf(cfg.localPath) }
    // 三个高级开关必须用 Compose 状态：ProxyCfg 是普通对象，直接绑字段不会触发重组
    // （表现就是点了开关不动，也不知道有没有生效）
    var useEncryption by remember { mutableStateOf(cfg.useEncryption) }
    var useCompression by remember { mutableStateOf(cfg.useCompression) }
    var healthCheck by remember { mutableStateOf(cfg.healthCheck) }
    var bwLimit by remember { mutableStateOf(cfg.bandwidthLimit) }
    var bwMode by remember { mutableStateOf(cfg.bandwidthLimitMode) }
    var hcType by remember { mutableStateOf(cfg.healthCheckType) }
    var hcPath by remember { mutableStateOf(cfg.healthCheckPath) }
    var hcInterval by remember { mutableStateOf(cfg.healthCheckInterval.toString()) }
    var httpUser by remember { mutableStateOf(cfg.httpUser) }
    var httpPass by remember { mutableStateOf(cfg.httpPassword) }
    var allowUsers by remember { mutableStateOf(cfg.allowUsers) }
    var lbGroup by remember { mutableStateOf(cfg.loadBalancerGroup) }
    var lbKey by remember { mutableStateOf(cfg.loadBalancerKey) }
    var customParams by remember { mutableStateOf(cfg.customParams) }
    var showPreview by remember { mutableStateOf(false) }

    fun persist() {
        cfg.name = name.trim().ifBlank { "proxy" }
        cfg.type = type
        cfg.localIp = localIp.trim().ifBlank { "127.0.0.1" }
        cfg.localPort = localPort.toIntOrNull() ?: 0
        cfg.remotePort = remotePort.toIntOrNull() ?: 0
        cfg.customDomains = domains.trim()
        cfg.subdomain = subdomain.trim()
        cfg.secretKey = secret
        cfg.localPath = localPath.trim()
        cfg.useEncryption = useEncryption
        cfg.useCompression = useCompression
        cfg.healthCheck = healthCheck
        cfg.bandwidthLimit = bwLimit.trim()
        cfg.bandwidthLimitMode = bwMode
        cfg.healthCheckType = hcType.trim()
        cfg.healthCheckPath = hcPath.trim()
        cfg.healthCheckInterval = hcInterval.toIntOrNull() ?: 10
        cfg.httpUser = httpUser.trim()
        cfg.httpPassword = httpPass
        cfg.allowUsers = allowUsers.trim()
        cfg.loadBalancerGroup = lbGroup.trim()
        cfg.loadBalancerKey = lbKey.trim()
        cfg.customParams = customParams
        ConfigStore.save()
    }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Dimens.pagePadding)
                .padding(top = 4.dp, bottom = 20.dp)
        ) {
            val usedBy = ConfigStore.servers.filter { it.proxyIds.contains(cfg.id) }
            Text(
                "代理库 · $type" +
                    if (draft != null) " · 新建（保存后加入代理库）"
                    else if (usedBy.isEmpty()) " · 当前没有服务器使用"
                    else " · 被 ${usedBy.size} 台服务器使用：" + usedBy.joinToString("、") { it.name },
                fontSize = 11.5f.sp,
                color = p.muted2,
                modifier = Modifier.padding(bottom = 9.dp),
            )
            FrpCard(padding = PaddingValues(13.dp)) {
                Column {
                    FieldLabel("代理名称 name")
                    FrpInput(name, { name = it }, placeholder = "唯一代理名")
                }
            }
            SectionTitle("代理类型 type")
            Column {
                TYPES.chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                        row.forEach { t ->
                            Box(
                                Modifier
                                    .weight(1f)
                                    .padding(end = 7.dp)
                                    .clip(RoundedCornerShape(Dimens.chipRadius))
                                    .background(if (type == t) p.accent.copy(alpha = 0.16f) else p.card2)
                                    .border(
                                        1.dp,
                                        if (type == t) p.accent else p.line2,
                                        RoundedCornerShape(Dimens.chipRadius),
                                    )
                                    .clickable { type = t }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    t.uppercase(),
                                    fontSize = 11.5f.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (type == t) p.accent else p.muted,
                                )
                            }
                        }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }

            SectionTitle("连接参数")
            FrpCard(padding = PaddingValues(15.dp)) {
                Column {
                    FieldLabel("本地 IP localIP")
                    FrpInput(localIp, { localIp = it })
                    Spacer(Modifier.height(11.dp))
                    FieldLabel("本地端口 localPort")
                    FrpInput(localPort, { localPort = it }, keyboardType = KeyboardType.Number)
                    when (type) {
                        "tcp", "udp" -> {
                            Spacer(Modifier.height(11.dp))
                            FieldLabel("远程端口 remotePort", "frps 上对外暴露的端口")
                            FrpInput(remotePort, { remotePort = it }, keyboardType = KeyboardType.Number)
                        }
                        "http", "https" -> {
                            Spacer(Modifier.height(11.dp))
                            FieldLabel("自定义域名 customDomains", "多个用逗号分隔")
                            FrpInput(domains, { domains = it }, placeholder = "web.example.com")
                            Spacer(Modifier.height(11.dp))
                            FieldLabel("子域名 subdomain", "需 frps 配置 subDomainHost")
                            FrpInput(subdomain, { subdomain = it }, placeholder = "可选")
                            Spacer(Modifier.height(11.dp))
                            FieldLabel("路径前缀 locations（可选）")
                            FrpInput(localPath, { localPath = it }, placeholder = "/api")
                        }
                        else -> {
                            Spacer(Modifier.height(11.dp))
                            FieldLabel("密钥 secretKey", "对端访问者必须使用相同密钥")
                            FrpInput(secret, { secret = it }, password = true, placeholder = "my-secret")
                        }
                    }
                }
            }

            SectionTitle("高级选项")
            FrpCard(padding = PaddingValues(15.dp, 13.dp)) {
                Column {
                    SwitchRow("启用加密 transport.useEncryption", "隧道内数据加密") {
                        FrpSwitch(useEncryption) {
                            useEncryption = it
                            cfg.useEncryption = it
                            ConfigStore.save()
                        }
                    }
                    SwitchRow("启用压缩 transport.useCompression", "省带宽，费 CPU") {
                        FrpSwitch(useCompression) {
                            useCompression = it
                            cfg.useCompression = it
                            ConfigStore.save()
                        }
                    }
                    SwitchRow("健康检查", "本地服务不可用时不注册") {
                        FrpSwitch(healthCheck) {
                            healthCheck = it
                            cfg.healthCheck = it
                            ConfigStore.save()
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            FrpCard(padding = PaddingValues(15.dp)) {
                Column {
                    Column(Modifier.fillMaxWidth()) {
                        FieldLabel("带宽限制 bandwidthLimit", "如 1MB / 500KB，留空不限")
                        FrpInput(bwLimit, { bwLimit = it }, placeholder = "1MB")
                    }
                    Spacer(Modifier.height(11.dp))
                    Column(Modifier.fillMaxWidth()) {
                        FieldLabel("限速方向 bandwidthLimitMode")
                        FrpSeg(listOf("client", "server"), bwMode) { bwMode = it }
                    }
                    if (healthCheck) {
                        Spacer(Modifier.height(11.dp))
                        Row(Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth()) {
                                FieldLabel("健康检查类型 healthCheck.type")
                                FrpSeg(listOf("tcp", "http"), hcType) { hcType = it }
                            }
                        }
                        Spacer(Modifier.height(11.dp))
                        Column(Modifier.fillMaxWidth()) {
                            FieldLabel("检查间隔 healthCheck.intervalSeconds", "秒")
                            FrpInput(hcInterval, { hcInterval = it }, keyboardType = KeyboardType.Number)
                        }
                        if (hcType == "http") {
                            Spacer(Modifier.height(9.dp))
                            FieldLabel("检查路径 healthCheck.path")
                            FrpInput(hcPath, { hcPath = it }, placeholder = "/health")
                        }
                    }
                    if (type == "http" || type == "https") {
                        Spacer(Modifier.height(11.dp))
                        Column(Modifier.fillMaxWidth()) {
                            FieldLabel("HTTP 用户名 httpUser")
                            FrpInput(httpUser, { httpUser = it })
                        }
                        Spacer(Modifier.height(11.dp))
                        Column(Modifier.fillMaxWidth()) {
                            FieldLabel("HTTP 密码 httpPassword")
                            FrpInput(httpPass, { httpPass = it }, password = true)
                        }
                    }
                    if (type == "stcp" || type == "sudp" || type == "xtcp") {
                        Spacer(Modifier.height(11.dp))
                        FieldLabel("允许的访问者 allowUsers", "多个用逗号分隔，空=不限")
                        FrpInput(allowUsers, { allowUsers = it })
                    }
                    Spacer(Modifier.height(11.dp))
                    Column(Modifier.fillMaxWidth()) {
                        FieldLabel("负载均衡组 loadBalancer.group")
                        FrpInput(lbGroup, { lbGroup = it })
                    }
                    Spacer(Modifier.height(11.dp))
                    Column(Modifier.fillMaxWidth()) {
                        FieldLabel("组密钥 groupKey")
                        FrpInput(lbKey, { lbKey = it })
                    }
                    Spacer(Modifier.height(11.dp))
                    FieldLabel("自定义参数（每行 key.路径 = 值）", "表单未覆盖的字段，按 TOML 点分路径合并")
                    FrpTextArea(customParams, { customParams = it }, minHeight = 130.dp, placeholder = "transport.proxyProtocolVersion = \"v2\"")
                }
            }

            Spacer(Modifier.height(12.dp))
            FrpCard(padding = PaddingValues(13.dp)) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().clickable { showPreview = !showPreview },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("🧾 生成的配置预览 (TOML)", fontSize = 12.5f.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                        Spacer(Modifier.weight(1f))
                        Text(if (showPreview) "⌄" else "›", fontSize = 14.sp, color = p.muted2)
                    }
                    if (showPreview) {
                        Spacer(Modifier.height(9.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(p.bg2)
                                .padding(10.dp)
                        ) {
                            // 预览用当前输入值，而不是已落盘的旧值（新建草稿时尤其重要）
                        val live = ProxyCfg(
                            name = name.trim(),
                            type = type,
                            localIp = localIp.trim(),
                            localPort = localPort.toIntOrNull() ?: 0,
                            remotePort = remotePort.toIntOrNull() ?: 0,
                            customDomains = domains.trim(),
                            subdomain = subdomain.trim(),
                            secretKey = secret,
                        )
                        Text(previewToml(live, name, type), fontSize = 11.sp, fontFamily = MonoFamily, color = p.muted)
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            FrpButton(if (draft != null) "保存并添加代理" else "保存代理", onClick = {
                if (draft != null) {
                    // 新建时先校验再入库：没填本地端口 / 远程端口的半成品不该进代理库
                    if (name.isBlank()) {
                        Ui.toast("请先填写代理名称")
                        return@FrpButton
                    }
                    if ((localPort.toIntOrNull() ?: 0) <= 0) {
                        Ui.toast("请先填写本地端口 localPort")
                        return@FrpButton
                    }
                    if (type == "tcp" || type == "udp") {
                        val rp = remotePort.toIntOrNull() ?: 0
                        if (rp <= 0) {
                            Ui.toast("请先填写远程端口 remotePort（frps 上对外暴露的端口）")
                            return@FrpButton
                        }
                    }
                    if (ConfigStore.proxies.any { it.name == name.trim() }) {
                        Ui.toast("代理名「${name.trim()}」已存在，请改名")
                        return@FrpButton
                    }
                }
                persist()
                if (draft != null) {
                    ConfigStore.addProxy(cfg, attachToActive = true)
                    Ui.toast("已加入代理库并启用「${cfg.name}」✓")
                } else {
                    Ui.toast("已保存代理 ✓")
                }
                onBack()
            })
            Spacer(Modifier.height(10.dp))
            if (draft != null) {
                FrpButton("取消新建", onClick = onBack, primary = false)
            } else {
                val used = ConfigStore.useCount(cfg.id)
                FrpButton(
                    "删除此代理",
                    onClick = {
                        Ui.askConfirm(
                            ConfirmRequest(
                                title = "删除代理",
                                message = if (used > 0)
                                    "「${cfg.name}」正被 $used 台服务器使用，删除后会同时从这些服务器移除，无法恢复。"
                                else
                                    "代理「${cfg.name}」将从代理库中删除，无法恢复。",
                                confirmLabel = "删除",
                                danger = true,
                                onConfirm = {
                                    ConfigStore.removeProxy(cfg.id)
                                    Ui.toast("已删除「${cfg.name}」")
                                    onBack()
                                },
                            )
                        )
                    },
                    primary = false,
                    danger = true,
                )
            }
        }
    }
}

private fun previewToml(cfg: ProxyCfg, name: String, type: String): String {
    val sb = StringBuilder("[[proxies]]\n")
    sb.append("name = \"").append(name).append("\"\n")
    sb.append("type = \"").append(type).append("\"\n")
    sb.append("localIP = \"").append(cfg.localIp).append("\"\n")
    sb.append("localPort = ").append(cfg.localPort).append('\n')
    when (type) {
        "tcp", "udp" -> sb.append("remotePort = ").append(cfg.remotePort).append('\n')
        "http", "https" -> {
            if (cfg.customDomains.isNotBlank()) {
                val arr = cfg.customDomains.split(',').filter { it.isNotBlank() }
                sb.append("customDomains = [").append(arr.joinToString(", ") { "\"$it\"" }).append("]\n")
            }
            if (cfg.subdomain.isNotBlank()) sb.append("subdomain = \"").append(cfg.subdomain).append("\"\n")
        }
        else -> sb.append("secretKey = \"").append(cfg.secretKey).append("\"\n")
    }
    return sb.toString()
}
