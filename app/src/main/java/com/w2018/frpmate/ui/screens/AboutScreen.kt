package com.w2018.frpmate.ui.screens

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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.w2018.frpmate.BuildConfig
import com.w2018.frpmate.core.AppState
import com.w2018.frpmate.core.Legal
import com.w2018.frpmate.core.Prefs
import com.w2018.frpmate.core.Sys
import com.w2018.frpmate.core.Updater
import com.w2018.frpmate.ui.ConfirmRequest
import com.w2018.frpmate.ui.Ui
import com.w2018.frpmate.ui.components.FrpButton
import com.w2018.frpmate.ui.components.FrpCard
import com.w2018.frpmate.ui.components.SectionTitle
import com.w2018.frpmate.ui.theme.Dimens
import com.w2018.frpmate.ui.theme.LocalFrpPalette
import com.w2018.frpmate.ui.theme.MonoFamily
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AboutScreen(onBack: () -> Unit, onLegal: (String) -> Unit) {
    val p = LocalFrpPalette.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }

    val lastCheck = remember(Prefs.lastUpdateCheck) {
        if (Prefs.lastUpdateCheck <= 0L) "尚未检查"
        else SimpleDateFormat("MM-dd HH:mm", Locale.US).format(Date(Prefs.lastUpdateCheck))
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Dimens.pagePadding)
            .padding(top = 6.dp, bottom = 24.dp)
    ) {
        // 应用卡
        FrpCard(padding = androidx.compose.foundation.layout.PaddingValues(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(p.accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) { Text("⇄", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = p.accent) }
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    Text(Legal.APP_NAME, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.text)
                    Text("v${BuildConfig.VERSION_NAME} · 内核 ${AppState.kernel.id}", fontSize = 11.5.sp, fontFamily = MonoFamily, color = p.muted2)
                    Text("Android 端 frp 客户端 · ${Legal.AUTHOR}", fontSize = 11.sp, color = p.muted2)
                }
            }
        }

        SectionTitle("更新")
        FrpCard(padding = androidx.compose.foundation.layout.PaddingValues(15.dp)) {
            Column {
                Text(
                    if (Prefs.latestVersion.isBlank()) "上次检查：$lastCheck" else "上次检查：$lastCheck · 最新 ${Prefs.latestVersion}",
                    fontSize = 11.sp,
                    color = p.muted2,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FrpButton(if (checking) "检查中…" else "检测更新", onClick = {
                        if (checking) return@FrpButton
                        checking = true
                        scope.launch {
                            val r = Updater.check(BuildConfig.VERSION_NAME)
                            checking = false
                            when {
                                !r.ok -> Ui.toast(r.message)
                                r.hasUpdate -> {
                                    val rel = r.release
                                    Ui.askConfirm(
                                        ConfirmRequest(
                                            title = "发现新版本 ${rel?.tag ?: ""}",
                                            message = rel?.body?.take(160)?.ifBlank { "有新版本可用" } ?: "有新版本可用",
                                            confirmLabel = "去下载",
                                            onConfirm = { Sys.openUrl(ctx, rel?.htmlUrl ?: Legal.RELEASES_URL) },
                                        )
                                    )
                                }
                                else -> Ui.toast("已是最新版本 v${BuildConfig.VERSION_NAME}")
                            }
                        }
                    }, small = true)
                    FrpButton("全部版本", onClick = { Sys.openUrl(ctx, Legal.RELEASES_URL) }, primary = false, small = true)
                }
            }
        }

        SectionTitle("开源与致谢")
        FrpCard(padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 15.dp, vertical = 4.dp)) {
            Column {
                LinkRow("本项目仓库", Legal.PROJECT_URL) { Sys.openUrl(ctx, Legal.PROJECT_URL) }
                LinkRow("上游项目 ${Legal.UPSTREAM_NAME}", "frp 服务端与内核") { Sys.openUrl(ctx, Legal.UPSTREAM_URL) }
                LinkRow("开源许可证", Legal.LICENSE_NAME) { Sys.openUrl(ctx, Legal.LICENSE_URL) }
                LinkRow("问题反馈", "github.com/${Legal.AUTHOR}/frpmate/issues") { Sys.openUrl(ctx, Legal.ISSUES_URL) }
            }
        }

        SectionTitle("法律")
        FrpCard(padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 15.dp, vertical = 4.dp)) {
            Column {
                LinkRow("隐私政策", "本应用不收集任何个人数据") { onLegal("privacy") }
                LinkRow("免责声明", "使用风险由用户自行承担") { onLegal("disclaimer") }
            }
        }

        SectionTitle("开源组件")
        FrpCard(padding = androidx.compose.foundation.layout.PaddingValues(13.dp)) {
            Text(
                "frp（fatedier/frp）· Apache-2.0\n" +
                    "AndroidX / Jetpack Compose · Apache-2.0\n" +
                    "OkHttp（Square）· Apache-2.0\n" +
                    "Kotlin / kotlinx.coroutines · Apache-2.0\n" +
                    "Go 标准库与 frp 依赖 · BSD-3-Clause / 各库许可",
                fontSize = 11.sp,
                color = p.muted2,
                lineHeight = 18.sp,
            )
        }

        SectionTitle("版权")
        Spacer(Modifier.height(2.dp))
        Text(Legal.COPYRIGHT, fontSize = 10.5.sp, color = p.muted2)
        Spacer(Modifier.height(4.dp))
        Text("内核编译自 frp 源码，按 Apache License 2.0 分发。", fontSize = 10.5.sp, color = p.muted2)
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun LinkRow(title: String, desc: String, onClick: () -> Unit) {
    val p = LocalFrpPalette.current
    Row(
        Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, color = p.text)
            Text(desc, fontSize = 11.sp, color = p.muted2)
        }
        Text("›", fontSize = 15.sp, color = p.muted2)
    }
}

/** 隐私政策与免责声明的全文页（内容来自 `core/Legal.kt`）。 */
@Composable
fun LegalScreen(kind: String, onBack: () -> Unit) {
    val p = LocalFrpPalette.current
    val body = if (kind == "privacy") Legal.PRIVACY else Legal.DISCLAIMER
    val title = if (kind == "privacy") "隐私政策" else "免责声明"
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Dimens.pagePadding)
            .padding(top = 6.dp, bottom = 24.dp)
    ) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.text)
        Spacer(Modifier.height(4.dp))
        Text("更新日期：2026-11 · ${Legal.APP_NAME} v${BuildConfig.VERSION_NAME}", fontSize = 10.5.sp, color = p.muted2)
        Spacer(Modifier.height(12.dp))
        FrpCard(padding = androidx.compose.foundation.layout.PaddingValues(15.dp)) {
            Text(body, fontSize = 12.sp, color = p.muted, lineHeight = 19.sp)
        }
        Spacer(Modifier.height(16.dp))
        FrpButton("返回", onClick = onBack, primary = false)
    }
}