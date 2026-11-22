package com.w2018.frpmate.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.w2018.frpmate.core.ConfigStore
import com.w2018.frpmate.core.ProxyCfg
import com.w2018.frpmate.ui.screens.AboutScreen
import com.w2018.frpmate.ui.screens.BackupScreen
import com.w2018.frpmate.ui.screens.LegalScreen
import com.w2018.frpmate.ui.screens.ConfigEditScreen
import com.w2018.frpmate.ui.screens.ConfigsScreen
import com.w2018.frpmate.ui.screens.HomeScreen
import com.w2018.frpmate.ui.screens.LogsScreen
import com.w2018.frpmate.ui.screens.McpScreen
import com.w2018.frpmate.ui.screens.NotifyScreen
import com.w2018.frpmate.ui.screens.ProxiesScreen
import com.w2018.frpmate.ui.screens.ProxyEditScreen
import com.w2018.frpmate.ui.screens.RawScreen
import com.w2018.frpmate.ui.screens.RestoreScreen
import com.w2018.frpmate.ui.screens.SettingsScreen
import com.w2018.frpmate.ui.screens.TemplatesScreen
import com.w2018.frpmate.ui.screens.TrafficScreen
import com.w2018.frpmate.ui.theme.Dimens
import com.w2018.frpmate.ui.theme.LocalFrpPalette

/** 页面路由（一级 Tab 与二级页共用）。 */
object Routes {
    const val HOME = "home"
    const val CONFIGS = "configs"
    const val PROXIES = "proxies"
    const val LOGS = "logs"
    const val SETTINGS = "settings"
    const val CONFIG_EDIT = "config-edit"
    const val PROXY_EDIT = "proxy-edit"
    const val TEMPLATES = "templates"
    const val RAW = "raw"
    const val BACKUP = "backup"
    const val RESTORE = "restore"
    const val NOTIFY = "notify"
    const val ABOUT = "about"
    const val LEGAL = "legal"
    const val TRAFFIC = "traffic"
    const val MCP = "mcp"

    val tabs = listOf(HOME, CONFIGS, PROXIES, LOGS, SETTINGS)
}

private enum class Tab(val route: String, val label: String, val glyph: String) {
    Home(Routes.HOME, "首页", "◎"),
    Configs(Routes.CONFIGS, "配置", "☰"),
    Proxies(Routes.PROXIES, "代理", "⇄"),
    Logs(Routes.LOGS, "日志", "▤"),
    Settings(Routes.SETTINGS, "设置", "⚙"),
}

@Composable
fun AppRoot() {
    var stack by remember { mutableStateOf(listOf(Routes.HOME)) }
    var editProxyIndex by remember { mutableStateOf(-1) }
    var proxyDraft by remember { mutableStateOf<ProxyCfg?>(null) }
    var editServer by remember { mutableStateOf<com.w2018.frpmate.core.ServerCfg?>(null) }
    var editServerIsNew by remember { mutableStateOf(false) }
    var legalKind by remember { mutableStateOf("privacy") }
    var restoreName by remember { mutableStateOf<String?>(null) }
    var push by remember { mutableStateOf(true) }

    val route = stack.last()
    val go: (String) -> Unit = { r -> push = true; stack = stack + r }
    val back: () -> Unit = { if (stack.size > 1) { push = false; stack = stack.dropLast(1) } }
    val isTab = route in Routes.tabs
    // 返回键：二级页返回上一页；Tab 页先回首页；已在首页则「再按一次退出」
    var lastBack by remember { mutableLongStateOf(0L) }
    val exitCtx = LocalContext.current
    BackHandler(enabled = true) {
        when {
            stack.size > 1 -> back()
            route != Routes.HOME -> {
                push = false
                stack = listOf(Routes.HOME)
            }
            else -> {
                val now = System.currentTimeMillis()
                if (now - lastBack > 2000) {
                    lastBack = now
                    Ui.toast("再按一次退出应用")
                } else {
                    (exitCtx as? Activity)?.finish()
                }
            }
        }
    }

    // 以 392dp 设计基准按屏宽等比缩放：保证任何机型上占屏比例一致
    val cfg = LocalConfiguration.current
    val baseDensity = LocalDensity.current
    val scale = (cfg.screenWidthDp / 392f).coerceIn(0.85f, 1.3f)

    CompositionLocalProvider(
        LocalDensity provides Density(baseDensity.density * scale, baseDensity.fontScale),
    ) {
        Box(Modifier.fillMaxSize().background(LocalFrpPalette.current.bg)) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                AppBar(
                    title = if (route == Routes.LEGAL) {
                        if (legalKind == "privacy") "隐私政策" else "免责声明"
                    } else {
                        titleOf(route)
                    },
                    showBack = !isTab,
                    onBack = back,
                )
                AnimatedContent(
                    targetState = route,
                    transitionSpec = {
                        val shift = if (push) 1 else -1
                        (slideInHorizontally(tween(230)) { shift * it / 13 } + fadeIn(tween(210)))
                            .togetherWith(fadeOut(tween(140)))
                    },
                    label = "route",
                    modifier = Modifier.weight(1f),
                ) { r ->
                    when (r) {
                        Routes.HOME -> HomeScreen(
                            onOpenLogs = { go(Routes.LOGS) },
                            onOpenProxies = { go(Routes.PROXIES) },
                            onOpenTraffic = { go(Routes.TRAFFIC) },
                            onOpenServer = { id ->
                                editServer = ConfigStore.servers.firstOrNull { it.id == id }
                                editServerIsNew = false
                                go(Routes.CONFIG_EDIT)
                            },
                        )
                        Routes.CONFIGS -> ConfigsScreen(
                            onOpen = { id ->
                                editServer = ConfigStore.servers.firstOrNull { it.id == id }
                                editServerIsNew = false
                                go(Routes.CONFIG_EDIT)
                            },
                            onNewDraft = { draft ->
                                editServer = draft
                                editServerIsNew = true
                                go(Routes.CONFIG_EDIT)
                            },
                            onTemplates = { go(Routes.TEMPLATES) },
                            onRaw = { go(Routes.RAW) },
                        )
                        Routes.PROXIES -> ProxiesScreen(
                            onEdit = { idx -> proxyDraft = null; editProxyIndex = idx; go(Routes.PROXY_EDIT) },
                            onCreate = {
                                proxyDraft = ConfigStore.newProxyDraft()
                                editProxyIndex = -1
                                go(Routes.PROXY_EDIT)
                            },
                            onTemplates = { go(Routes.TEMPLATES) },
                        )
                        Routes.LOGS -> LogsScreen()
                        Routes.SETTINGS -> SettingsScreen(
                            onBackup = { go(Routes.BACKUP) },
                            onNotify = { go(Routes.NOTIFY) },
                            onAbout = { go(Routes.ABOUT) },
                            onTraffic = { go(Routes.TRAFFIC) },
                            onMcp = { go(Routes.MCP) },
                        )
                        Routes.CONFIG_EDIT -> ConfigEditScreen(
                            onBack = { editServer = null; back() },
                            onProxies = { go(Routes.PROXIES) },
                            onRaw = { go(Routes.RAW) },
                            target = editServer,
                            isNew = editServerIsNew,
                        )
                        Routes.PROXY_EDIT -> ProxyEditScreen(
                            index = editProxyIndex,
                            onBack = { proxyDraft = null; back() },
                            draft = proxyDraft,
                        )
                        Routes.TEMPLATES -> TemplatesScreen(
                            onBack = back,
                            onPick = { t ->
                                proxyDraft = ConfigStore.newProxyFromTemplate(t)
                                editProxyIndex = -1
                                // 用编辑页替换模板库这一层，返回时直接回到代理页
                                stack = stack.dropLast(1)
                                go(Routes.PROXY_EDIT)
                            },
                        )
                        Routes.RAW -> RawScreen(onBack = back)
                        Routes.BACKUP -> BackupScreen(
                            onBack = back,
                            onRestore = { restoreName = null; go(Routes.RESTORE) },
                            onRestoreRemote = { name -> restoreName = name; go(Routes.RESTORE) },
                        )
                        Routes.RESTORE -> RestoreScreen(onBack = back, preselectName = restoreName)
                        Routes.NOTIFY -> NotifyScreen(onBack = back)
                        Routes.ABOUT -> AboutScreen(
                            onBack = back,
                            onLegal = { k -> legalKind = k; go(Routes.LEGAL) },
                        )
                        Routes.LEGAL -> LegalScreen(kind = legalKind, onBack = back)
                        Routes.TRAFFIC -> TrafficScreen(onBack = back)
                        Routes.MCP -> McpScreen(onBack = back)
                    }
                }
                if (isTab) {
                    TabBar(
                        current = route,
                        onSelect = { r ->
                            if (r == Routes.CONFIGS || r == Routes.PROXIES) editProxyIndex = -1
                            push = false
                            stack = listOf(r)
                        },
                    )
                }
            }
            UiHost()
        }
    }
}

/** 顶栏标题映射（与原型 TITLES 一致）。 */
private fun titleOf(route: String): String = when (route) {
    Routes.HOME -> "首页"
    Routes.CONFIGS -> "配置"
    Routes.PROXIES -> "代理"
    Routes.LOGS -> "日志"
    Routes.SETTINGS -> "设置"
    Routes.CONFIG_EDIT -> "编辑配置"
    Routes.PROXY_EDIT -> "编辑代理"
    Routes.TEMPLATES -> "模板库"
    Routes.RAW -> "原始配置"
    Routes.BACKUP -> "备份与恢复"
    Routes.RESTORE -> "恢复备份"
    Routes.NOTIFY -> "通知栏样式"
    Routes.ABOUT -> "关于"
    Routes.TRAFFIC -> "流量统计"
    Routes.MCP -> "MCP 工具"

    else -> ""
}

/** 顶栏，对应原型 .appbar：52dp 高、17sp 粗体标题、34dp 返回按钮。 */
@Composable
private fun AppBar(title: String, showBack: Boolean, onBack: () -> Unit) {
    val p = LocalFrpPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .height(52.dp)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showBack) {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onBack() },
                contentAlignment = Alignment.Center,
            ) {
                Text("‹", fontSize = 20.sp, color = p.text)
            }
        }
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = p.text, letterSpacing = 0.2f.sp)
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun TabBar(current: String, onSelect: (String) -> Unit) {
    val p = LocalFrpPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .background(p.surface.copy(alpha = if (p.isDark) 0.88f else 0.86f))
            .navigationBarsPadding()
            .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 10.dp)
            .height(46.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tab.entries.forEach { t ->
            val on = t.route == current
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { onSelect(t.route) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    t.glyph,
                    fontSize = 19.sp,
                    color = if (on) p.accent else p.muted2,
                    modifier = Modifier.offset(y = if (on) (-1).dp else 0.dp),
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    t.label,
                    fontSize = 10.5f.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (on) p.accent else p.muted2,
                )
            }
        }
    }
}

/** 二级页统一顶栏：返回 + 标题 + 右侧动作。 */
@Composable
fun PageHeader(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    val p = LocalFrpPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Dimens.pagePadding)
            .padding(top = 10.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "‹",
            fontSize = 26.sp,
            color = p.accent,
            modifier = Modifier.clickable { onBack() }.padding(end = 10.dp, start = 2.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = p.text, letterSpacing = 0.2f.sp)
            if (subtitle != null) {
                Text(subtitle, fontSize = 11.sp, color = p.muted2, modifier = Modifier.padding(top = 2.dp))
            }
        }
        trailing?.invoke()
    }
}