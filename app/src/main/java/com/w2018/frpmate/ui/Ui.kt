package com.w2018.frpmate.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.w2018.frpmate.ui.theme.Dimens
import com.w2018.frpmate.ui.theme.LocalFrpPalette
import kotlinx.coroutines.delay

/** 一次二次确认请求。 */
data class ConfirmRequest(
    val title: String,
    val message: String,
    val confirmLabel: String = "确定",
    val cancelLabel: String = "取消",
    val danger: Boolean = false,
    val onConfirm: () -> Unit,
)

/**
 * 全局轻量交互：气泡提示（非原生 Toast）与二次确认弹窗。
 * 只在 [UiHost] 一处渲染，任何页面直接调用即可。
 */
object Ui {
    var toastText by mutableStateOf<String?>(null)
        private set
    var toastSeq by mutableStateOf(0)
        private set

    var confirm by mutableStateOf<ConfirmRequest?>(null)
        private set

    fun toast(msg: String) {
        toastText = msg
        toastSeq++
    }

    fun askConfirm(req: ConfirmRequest) {
        confirm = req
    }

    fun confirmTitle(title: String, message: String, danger: Boolean = false, onConfirm: () -> Unit) {
        askConfirm(ConfirmRequest(title = title, message = message, danger = danger, onConfirm = onConfirm))
    }

    fun dismiss() {
        confirm = null
    }

    fun clearToast() {
        toastText = null
    }
}

@Composable
fun UiHost() {
    val p = LocalFrpPalette.current

    // 提示气泡：淡入 + 上移，1.8s 后自动消失（与原型一致）
    val toast = Ui.toastText
    LaunchedEffect(Ui.toastSeq) {
        if (Ui.toastText != null) {
            delay(1800)
            Ui.clearToast()
        }
    }
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = toast != null,
            enter = fadeIn(tween(200)) + slideInVertically(tween(250)) { it / 2 },
            exit = fadeOut(tween(200)) + slideOutVertically(tween(200)) { it / 2 },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp),
        ) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (p.isDark) Color(0xFF1B2745) else Color(0xFF1E293B))
                    .border(1.dp, p.line2, RoundedCornerShape(12.dp))
                    .padding(horizontal = 18.dp, vertical = 11.dp),
            ) {
                Text(
                    toast.orEmpty(),
                    fontSize = 12.5f.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }

    val req = Ui.confirm
    if (req != null) {
        Dialog(
            onDismissRequest = { Ui.dismiss() },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable { Ui.dismiss() }) {
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 34.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(p.card)
                        .border(1.dp, p.line2, RoundedCornerShape(18.dp))
                        .clickable(enabled = false) {}
                        .padding(PaddingValues(18.dp)),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(req.title, fontSize = 15.5f.sp, fontWeight = FontWeight.Bold, color = p.text)
                        Spacer(Modifier.height(8.dp))
                        Text(req.message, fontSize = 12.5f.sp, color = p.muted, lineHeight = 18.sp)
                        Spacer(Modifier.height(18.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            DialogButton(
                                text = req.cancelLabel,
                                filled = false,
                                danger = false,
                                modifier = Modifier.weight(1f),
                            ) { Ui.dismiss() }
                            DialogButton(
                                text = req.confirmLabel,
                                filled = true,
                                danger = req.danger,
                                modifier = Modifier.weight(1f),
                            ) {
                                Ui.dismiss()
                                req.onConfirm()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DialogButton(
    text: String,
    filled: Boolean,
    danger: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val p = LocalFrpPalette.current
    val fg = when {
        filled && danger -> Color.White
        filled -> Color.White
        danger -> p.err
        else -> p.muted
    }
    val bg = when {
        filled && danger -> p.err
        filled -> p.accent
        else -> Color.Transparent
    }
    Box(
        modifier
            .height(42.dp)
            .clip(RoundedCornerShape(Dimens.smallRadius))
            .background(bg)
            .border(
                1.dp,
                when {
                    filled -> Color.Transparent
                    danger -> p.err.copy(alpha = 0.5f)
                    else -> p.line2
                },
                RoundedCornerShape(Dimens.smallRadius),
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 13.5f.sp, fontWeight = FontWeight.Bold, color = fg)
    }
}