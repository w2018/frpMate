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
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.w2018.frpmate.core.AppState
import com.w2018.frpmate.core.ConfigStore
import com.w2018.frpmate.core.FrpcEngine
import com.w2018.frpmate.core.Kernel
import com.w2018.frpmate.ui.ConfirmRequest
import com.w2018.frpmate.ui.Ui
import com.w2018.frpmate.ui.components.FieldLabel
import com.w2018.frpmate.ui.components.FrpButton
import com.w2018.frpmate.ui.components.FrpCard
import com.w2018.frpmate.ui.components.FrpInput
import com.w2018.frpmate.ui.components.FrpSeg
import com.w2018.frpmate.ui.components.FrpTextArea
import com.w2018.frpmate.ui.theme.Dimens
import com.w2018.frpmate.ui.theme.LocalFrpPalette

/** 各格式的最小可用模板：字段名严格按 frp 官方文档（新版 TOML/YAML/JSON、旧版 INI）。 */
private object RawTemplates {

    const val TOML = """# frp v0.72.0 client（TOML）
serverAddr = "my.frps.cn"
serverPort = 7000
auth.method = "token"
auth.token = "your-token"

[transport.tls]
enable = true

[log]
level = "info"

[[proxies]]
name = "ssh"
type = "tcp"
localIP = "127.0.0.1"
localPort = 22
remotePort = 6001

[[proxies]]
name = "web"
type = "http"
localIP = "127.0.0.1"
localPort = 8080
customDomains = ["web.example.com"]
"""

    const val INI = """# frp v0.53.2 client（INI，旧内核专用）
[common]
server_addr = my.frps.cn
server_port = 7000
token = your-token
tls_enable = true
log_level = info

[ssh]
type = tcp
local_ip = 127.0.0.1
local_port = 22
remote_port = 6001

[web]
type = http
local_ip = 127.0.0.1
local_port = 8080
custom_domains = web.example.com
"""

    const val YAML = """# frp v0.72.0 client（YAML）
serverAddr: my.frps.cn
serverPort: 7000
auth:
  method: token
  token: your-token
transport:
  tls:
    enable: true
log:
  level: info
proxies:
  - name: ssh
    type: tcp
    localIP: 127.0.0.1
    localPort: 22
    remotePort: 6001
  - name: web
    type: http
    localIP: 127.0.0.1
    localPort: 8080
    customDomains: [web.example.com]
"""

    const val JSON = """{
  "serverAddr": "my.frps.cn",
  "serverPort": 7000,
  "auth": { "method": "token", "token": "your-token" },
  "transport": { "tls": { "enable": true } },
  "log": { "level": "info" },
  "proxies": [
    {
      "name": "ssh",
      "type": "tcp",
      "localIP": "127.0.0.1",
      "localPort": 22,
      "remotePort": 6001
    }
  ]
}
"""

    fun of(fmt: String): String = when (fmt) {
        "INI" -> INI
        "YAML" -> YAML
        "JSON" -> JSON
        else -> TOML
    }

    fun fileOf(fmt: String): String = when (fmt) {
        "INI" -> "frpc.ini"
        "YAML" -> "frpc.yaml"
        "JSON" -> "frpc.json"
        else -> "frpc.toml"
    }
}

/** 校验时使用的内核：INI 只能由旧内核解析，其余交给新内核。 */
private fun kernelFor(fmt: String): Kernel = if (fmt == "INI") Kernel.V53 else Kernel.V72

@Composable
fun RawScreen(onBack: () -> Unit) {
    val p = LocalFrpPalette.current
    // 进入「手写文本」默认空白；需要示例时点「加载示例」写入当前 tab 的模板
    var text by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var fmt by remember { mutableStateOf("TOML") }
    var result by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var checking by remember { mutableStateOf(false) }

    fun runValidate(onOk: (() -> Unit)? = null) {
        if (text.isBlank()) {
            result = false to "内容为空"
            return
        }
        checking = true
        // 交给内核真正的 parser 校验，写临时文件即可（不会启动服务）
        val f = ConfigStore.writeRaw(text, "validate-" + RawTemplates.fileOf(fmt))
        val r = FrpcEngine.validate(f.absolutePath, kernelFor(fmt))
        checking = false
        f.delete()
        if (r.ok) {
            result = true to "校验通过（${kernelFor(fmt).id}）"
            onOk?.invoke()
        } else {
            result = false to (r.error ?: "校验失败")
        }
    }

    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(4.dp))
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Dimens.pagePadding)
                .padding(bottom = 20.dp)
        ) {
            FieldLabel("服务器名称", "保存后作为一台新服务器出现在「服务器」列表")
            Spacer(Modifier.height(6.dp))
            FrpInput(name, { name = it }, placeholder = "给这台服务器起个名字（可留空自动命名）", mono = false)
            Spacer(Modifier.height(12.dp))
            FrpSeg(listOf("TOML", "INI", "YAML", "JSON"), fmt) {
                // 切换格式只改变解析/校验所用格式，不改动编辑框内容；
                // 需要示例用右上角「加载示例」按当前 tab 写入。
                fmt = it
                result = null
            }
            Spacer(Modifier.height(7.dp))
            Text(
                "校验内核：${kernelFor(fmt).id}（" + (if (fmt == "INI") "INI 由旧内核解析" else "新内核解析 TOML/YAML/JSON") + "）",
                fontSize = 10.5f.sp,
                color = p.muted2,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                FieldLabel("配置内容", modifier = Modifier.weight(1f))
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    // 加载示例：按当前选中的格式 tab 写入对应模板
                    Text(
                        "↧ 加载示例",
                        fontSize = 12.sp,
                        color = p.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                val tpl = RawTemplates.of(fmt)
                                val isTpl = listOf("TOML", "INI", "YAML", "JSON")
                                    .any { text.trim() == RawTemplates.of(it).trim() }
                                if (text.isNotBlank() && !isTpl) {
                                    Ui.askConfirm(
                                        ConfirmRequest(
                                            title = "加载 $fmt 示例",
                                            message = "将用 $fmt 示例模板覆盖当前编辑框内容，此操作不可撤销。",
                                            confirmLabel = "覆盖",
                                            danger = true,
                                            onConfirm = { text = tpl; result = null },
                                        )
                                    )
                                } else {
                                    text = tpl
                                    result = null
                                    Ui.toast("已加载 $fmt 示例")
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "✕ 一键清空",
                        fontSize = 12.sp,
                        color = p.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                if (text.isBlank()) return@clickable
                                Ui.askConfirm(
                                    ConfirmRequest(
                                        title = "清空文本",
                                        message = "将清空编辑框内的全部内容，此操作不可撤销。",
                                        confirmLabel = "清空",
                                        danger = true,
                                        onConfirm = { text = ""; result = null },
                                    )
                                )
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            FrpTextArea(
                value = text,
                onValueChange = { text = it },
                placeholder = RawTemplates.of(fmt).take(400),
                lineNumbers = true,
                fixedHeight = 320.dp,
            )
            Spacer(Modifier.height(11.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FrpButton(if (checking) "校验中…" else "✓ 校验", onClick = {
                    if (checking) return@FrpButton
                    runValidate()
                    Ui.toast(if (result?.first == true) "配置校验通过 ✓" else "校验未通过")
                }, small = true)
                FrpButton("⌘ 格式化", onClick = {
                    text = format(text)
                    result = null
                    Ui.toast("已格式化：去行尾空白 / 合并空行 / 统一换行")
                }, primary = false, small = true)
                FrpButton("💾 保存并生效", onClick = {
                    runValidate {
                        // 关键修复：把这份文本真正登记成一台服务器（写进 configs.json），
                        // 否则只写盘不进配置库，服务器列表里看不到新配置。
                        val exist = ConfigStore.servers.firstOrNull { it.rawConfig.trim() == text.trim() }
                        val s = exist ?: ConfigStore.parseConfig(text, RawTemplates.fileOf(fmt))
                        if (s == null) {
                            result = false to "无法解析配置，请检查内容"
                            Ui.toast("无法解析配置")
                            return@runValidate
                        }
                        s.name = name.trim().ifBlank {
                            s.name.ifBlank { "原始配置 " + (ConfigStore.servers.size + 1) }
                        }
                        s.kernelVersion = kernelFor(fmt).id
                        s.rawConfig = text
                        val warns = ConfigStore.commonLevelWarnings(text)
                        ConfigStore.commitServer(s)
                        ConfigStore.setActive(s.id)
                        val f = ConfigStore.writeServerConfig(s, AppState.instanceDir(s.id))
                        val r = if (AppState.isRunning(s.id)) FrpcEngine.reload(s.id, f.absolutePath, kernelFor(fmt)) else null
                        AppState.refreshLogs()
                        result = when {
                            r == null -> true to "已保存为服务器「${s.name}」"
                            r.ok -> true to "已保存为服务器「${s.name}」并热重载成功 ✓"
                            else -> false to (r.error ?: "热重载失败")
                        }
                        if (warns.isNotEmpty()) {
                            result = (result?.first ?: true) to (result?.second.orEmpty() + "\n⚠ " + warns.joinToString("\n⚠ "))
                            Ui.toast(warns.first())
                        } else {
                            Ui.toast(result?.second ?: "")
                        }
                        onBack()
                    }
                }, primary = true, small = true)
            }
            result?.let { (ok, msg) ->
                Spacer(Modifier.height(11.dp))
                FrpCard(padding = PaddingValues(13.dp)) {
                    Text(
                        (if (ok) "✓ " else "⚠ ") + msg,
                        fontSize = 11.5f.sp,
                        color = if (ok) p.ok else p.err,
                        lineHeight = 17.sp,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            FrpCard(padding = PaddingValues(12.dp)) {
                Text(
                    "⌨️ 手写文本配置：可直接粘贴官方 frpc.toml / frpc.ini / YAML / JSON。\n" +
                        "⊙ 顶部 TOML/INI/YAML/JSON 切换解析格式；点右上「加载示例」按当前格式写入模板；\n" +
                        "⊙ 校验调用内核自身的 parser + validation，语法错误会返回 frp 原始错误信息；\n" +
                        "⊙ 点「保存并生效」会把这份配置登记为一台服务器（写入配置库），并设为激活、写盘生效；\n" +
                        "⊙ 若内核正在运行会立即热重载。",
                    fontSize = 11.sp,
                    color = p.muted2,
                    lineHeight = 17.sp,
                )
            }
        }
    }
}

/** 统一换行、去掉行尾空白、合并 3 行以上空行、结尾补一个换行。 */
private fun format(text: String): String {
    val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    val out = ArrayList<String>(lines.size)
    var blanks = 0
    for (l in lines) {
        val s = l.trimEnd()
        if (s.isEmpty()) {
            blanks++
            if (blanks > 1) continue
        } else {
            blanks = 0
        }
        out += s
    }
    return out.joinToString("\n").trimEnd() + "\n"
}

