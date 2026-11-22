package com.w2018.frpmate

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.w2018.frpmate.core.AppState
import com.w2018.frpmate.core.ConfigStore
import com.w2018.frpmate.core.Legal
import com.w2018.frpmate.core.Prefs
import com.w2018.frpmate.core.Sys
import com.w2018.frpmate.ui.AppRoot
import com.w2018.frpmate.ui.ConsentGate
import com.w2018.frpmate.ui.ConfirmRequest
import com.w2018.frpmate.ui.Ui
import com.w2018.frpmate.ui.screens.SimpleDialog
import com.w2018.frpmate.ui.theme.Frp2AndroidTheme
import com.w2018.frpmate.ui.theme.LocalFrpPalette

class MainActivity : ComponentActivity() {

    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ConfigStore.load()
        AppState.refresh()
        AppState.refreshLogs()
        // MCP 服务是独立前台服务：进程重启后不会自动回来，这里在确保应用处于前台时补拉起
        if (Prefs.mcpEnabled && !com.w2018.frpmate.core.mcp.McpHttpServer.isRunning()) {
            runCatching { com.w2018.frpmate.service.McpService.requestStart(this) }
        }
        setContent {
            Frp2AndroidTheme(dark = Prefs.darkTheme) {
                var agreed by remember { mutableStateOf(Prefs.consentAccepted) }
                var legal by remember { mutableStateOf<String?>(null) }
                val ctx = LocalContext.current

                if (!agreed) {
                    // 未同意协议前不渲染主界面，避免用户绕过
                    Box(Modifier.fillMaxSize().background(LocalFrpPalette.current.bg))
                    ConsentGate(
                        onAgree = { agreed = true },
                        onRead = { legal = it },
                    )
                } else {
                    AppRoot()
                }

                // 同意后再申请通知权限：Android 13+ 的 POST_NOTIFICATIONS
                LaunchedEffect(agreed) {
                    if (!agreed) return@LaunchedEffect
                    // 同意协议后再建渠道并申请通知权限，避免首启就弹系统框
                    com.w2018.frpmate.core.Notifications.createChannel(ctx)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !Sys.notificationsEnabled(ctx)) {
                        notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    if (!Sys.batteryIgnored(ctx) && !Prefs.batteryAsked) {
                        Prefs.batteryAsked = true
                        Ui.askConfirm(
                            ConfirmRequest(
                                title = "让连接更稳定",
                                message = "系统可能在息屏后限制后台进程，导致 frp 断线。建议允许本应用忽略电池优化。",
                                confirmLabel = "去设置",
                                onConfirm = { Sys.requestIgnoreBattery(ctx) },
                            )
                        )
                    }
                    // 智能省电：电量 ≤25% 时询问是否进入极限省电（暂停 frp）
                    while (true) {
                        val now = System.currentTimeMillis()
                        if (Prefs.tierAuto && Prefs.pendingTierPrompt &&
                            now - Prefs.lastTierPromptAt > 6 * 3600_000L
                        ) {
                            Prefs.pendingTierPrompt = false
                            Prefs.lastTierPromptAt = now
                            Ui.askConfirm(
                                ConfirmRequest(
                                    title = "电量较低",
                                    message = "当前电量已低于 25%。是否暂停 frp 以极致省电？停止后不会自动重连，插电或电量回到 30% 以上会自动恢复。",
                                    confirmLabel = "暂停",
                                    onConfirm = {
                                        com.w2018.frpmate.core.PowerSaver.apply(ctx, 3)
                                    },
                                )
                            )
                        }
                        kotlinx.coroutines.delay(3_000L)
                    }
                }

                legal?.let { kind ->
                    val title = if (kind == "privacy") "隐私政策" else "免责声明"
                    val body = if (kind == "privacy") Legal.PRIVACY else Legal.DISCLAIMER
                    SimpleDialog(title, onDismiss = { legal = null }) {
                        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                            Text(body, fontSize = 11.5f.sp, color = LocalFrpPalette.current.muted, lineHeight = 18.sp)
                        }
                    }
                }
            }
        }
    }
}