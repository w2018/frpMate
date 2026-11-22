package com.w2018.frpmate.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.w2018.frpmate.BuildConfig
import com.w2018.frpmate.core.Legal
import com.w2018.frpmate.core.Prefs
import com.w2018.frpmate.ui.theme.LocalFrpPalette

/**
 * 首次启动的协议同意弹窗（不可取消）：同意前不允许使用应用。
 * 视觉与项目内其它弹窗一致（圆角 18 卡片、scrim、双按钮）。
 */
@Composable
fun ConsentGate(onAgree: () -> Unit, onRead: (String) -> Unit) {
    var checked by remember { mutableStateOf(false) }
    val p = LocalFrpPalette.current

    // Dialog 自带 scrim；dismiss 被忽略以实现「必须同意」。
    Dialog(onDismissRequest = { }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 26.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(p.card)
                .border(1.dp, p.line2, RoundedCornerShape(18.dp))
                .padding(18.dp)
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(p.accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) { Text("⇄", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.accent) }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("欢迎使用 ${Legal.APP_NAME}", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = p.text)
                        Text("v${BuildConfig.VERSION_NAME} · 使用前请阅读", fontSize = 10.5.sp, color = p.muted2)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 210.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(p.card2)
                        .padding(12.dp)
                ) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text(Legal.CONSENT_SUMMARY, fontSize = 11.5.sp, color = p.muted, lineHeight = 18.sp)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            Legal.PRIVACY.take(320) + "…",
                            fontSize = 11.sp,
                            color = p.muted2,
                            lineHeight = 17.sp,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            Legal.DISCLAIMER.take(320) + "…",
                            fontSize = 11.sp,
                            color = p.muted2,
                            lineHeight = 17.sp,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("查看隐私政策", fontSize = 11.sp, color = p.accent, modifier = Modifier.clickable { onRead("privacy") })
                    Text("查看免责声明", fontSize = 11.sp, color = p.accent, modifier = Modifier.clickable { onRead("disclaimer") })
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth().clickable { checked = !checked },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(19.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (checked) p.accent else p.card2)
                            .border(1.dp, if (checked) p.accent else p.line2, RoundedCornerShape(5.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (checked) Text("✓", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = androidx.compose.ui.graphics.Color.White)
                    }
                    Spacer(Modifier.width(9.dp))
                    Text("我已阅读并同意隐私政策与免责声明", fontSize = 11.5.sp, color = p.text)
                }
                Spacer(Modifier.height(13.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(p.card2)
                            .border(1.dp, p.line2, RoundedCornerShape(11.dp))
                            .clickable { onRead("privacy") },
                        contentAlignment = Alignment.Center,
                    ) { Text("仅查看", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.muted) }
                    Box(
                        Modifier
                            .weight(1.4f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(if (checked) p.accent else p.accent.copy(alpha = 0.35f))
                            .clickable {
                                if (!checked) {
                                    Ui.toast("请先勾选同意")
                                } else {
                                    Prefs.consentAccepted = true
                                    onAgree()
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "同意并开始使用",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = androidx.compose.ui.graphics.Color.White,
                        )
                    }
                }
            }
        }
    }
}