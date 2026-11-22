package com.w2018.frpmate.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.w2018.frpmate.ui.theme.Dimens
import com.w2018.frpmate.ui.theme.LocalFrpPalette
import com.w2018.frpmate.ui.theme.MonoFamily
import com.w2018.frpmate.ui.theme.tagBg
import com.w2018.frpmate.ui.theme.tagFg

/** 通用卡片：1px 描边 + 大圆角，对应原型 .card */
@Composable
fun FrpCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(15.dp),
    color: Color? = null,
    borderColor: Color? = null,
    content: @Composable () -> Unit,
) {
    val p = LocalFrpPalette.current
    // fillMaxWidth 放在调用方 modifier 之后：卡片默认占满一行，
    // 避免内容短（如「更新」卡）时按内容宽度收缩、与同屏其它卡片左右对不齐。
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Dimens.innerRadius))
            .background(color ?: p.card)
            .border(1.dp, borderColor ?: p.line, RoundedCornerShape(Dimens.innerRadius))
            .padding(padding)
    ) { content() }
}

/** 分组标题，对应 .sec-title */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    val p = LocalFrpPalette.current
    Text(
        text = text.uppercase(),
        modifier = modifier.padding(start = 4.dp, top = 18.dp, bottom = 9.dp),
        style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2f.sp),
        color = p.muted2,
    )
}

/** 类型标签，对应 .tg */
@Composable
fun FrpTag(type: String, modifier: Modifier = Modifier) {
    val p = LocalFrpPalette.current
    Box(
        modifier
            .clip(RoundedCornerShape(7.dp))
            .background(p.tagBg(type))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = type.uppercase(),
            style = TextStyle(fontSize = 9.5f.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.2f.sp),
            color = p.tagFg(type),
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** 开关，对应 .switch（44x26，渐变填充） */
@Composable
fun FrpSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val p = LocalFrpPalette.current
    val bg by animateColorAsState(
        if (checked) p.accent else p.line2,
        animationSpec = tween(200), label = "switchBg"
    )
    val knobOffset by animateDpAsState(if (checked) 21.dp else 3.dp, tween(200), label = "switchKnob")
    Box(
        Modifier
            .size(44.dp, 26.dp)
            .clip(CircleShape)
            .background(if (checked) Brush.linearGradient(listOf(p.accent, p.accent2)) else Brush.linearGradient(listOf(bg, bg)))
            .clickable { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .offset(x = knobOffset)
                .size(20.dp)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

/** 选择芯片，对应 .chip */
@Composable
fun FrpChip(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val p = LocalFrpPalette.current
    Box(
        modifier
            .clip(RoundedCornerShape(Dimens.chipRadius))
            .background(if (selected) p.accent.copy(alpha = 0.16f) else p.card2)
            .border(
                1.dp,
                if (selected) p.accent else p.line2,
                RoundedCornerShape(Dimens.chipRadius),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = TextStyle(fontSize = 12.5f.sp, fontWeight = FontWeight.Bold),
            color = if (selected) p.accent else p.muted,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** 表单行：标题 + 副标题 + 尾部内容，对应 .switch-row */
@Composable
fun SwitchRow(
    title: String,
    subtitle: String? = null,
    mono: Boolean = false,
    trailing: @Composable () -> Unit,
) {
    val p = LocalFrpPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            val sep = title.indexOf(' ')
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (sep > 0) title.substring(0, sep) else title,
                    style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                    color = p.text, maxLines = 1, softWrap = false,
                )
                if (sep > 0) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        title.substring(sep + 1),
                        style = TextStyle(fontSize = 10.5f.sp, fontFamily = MonoFamily),
                        color = p.muted2, maxLines = 1, softWrap = false,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    style = TextStyle(
                        fontSize = 11.5f.sp,
                        fontFamily = if (mono) MonoFamily else null,
                    ),
                    color = p.muted2,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        trailing()
    }
}

/** 输入框，对应 .input */
@Composable
fun FrpInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    mono: Boolean = true,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    trailing: (@Composable () -> Unit)? = null,
) {
    val p = LocalFrpPalette.current
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(Dimens.smallRadius))
            .background(p.card2)
            .border(1.dp, if (focused) p.accent else p.line2, RoundedCornerShape(Dimens.smallRadius))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(placeholder, style = TextStyle(fontSize = 14.sp), color = p.muted2)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                cursorBrush = SolidColor(p.accent),
                textStyle = TextStyle(
                    fontSize = 14.sp,
                    color = p.text,
                    fontFamily = if (mono) MonoFamily else null,
                ),
                visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        trailing?.invoke()
    }
}

/** 按钮，对应 .btn.primary / .btn.ghost */
@Composable
fun FrpButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
    small: Boolean = false,
    height: Dp = 46.dp,
    danger: Boolean = false,
) {
    val p = LocalFrpPalette.current
    val dangerFg = if (p.isDark) Color(0xFFFF8A8A) else p.err
    val bgMod = when {
        danger -> Modifier.background(p.err.copy(alpha = 0.14f))
        !enabled -> Modifier.background(Brush.linearGradient(listOf(p.line2, p.line2)))
        primary -> Modifier.background(Brush.linearGradient(listOf(p.accent, Color(0xFF3F6FE0))))
        else -> Modifier.background(Brush.linearGradient(listOf(p.card2, p.card2)))
    }
    Box(
        modifier
            .then(if (small) Modifier else Modifier.fillMaxWidth())
            .height(if (small) 36.dp else height)
            .clip(RoundedCornerShape(if (small) 10.dp else 12.dp))
            .then(bgMod)
            .then(
                if (danger) Modifier.border(1.dp, p.err.copy(alpha = 0.3f), RoundedCornerShape(if (small) 10.dp else 12.dp))
                else if (!primary) Modifier.border(1.dp, p.line2, RoundedCornerShape(12.dp))
                else Modifier
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (small) 12.dp else 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = TextStyle(
                fontSize = if (small) 12.5f.sp else 14.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            ),
            color = when {
                danger -> dangerFg
                !enabled -> p.muted2
                primary -> Color.White
                else -> p.text
            },
        )
    }
}

/** 横贯分割线 */
@Composable
fun DividerLine(color: Color? = null) {
    val p = LocalFrpPalette.current
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(color ?: p.line)
    )
}

/** 空状态提示 */
@Composable
fun EmptyHint(text: String, modifier: Modifier = Modifier) {
    val p = LocalFrpPalette.current
    Text(
        text,
        modifier = modifier.fillMaxWidth().padding(vertical = 18.dp),
        style = TextStyle(fontSize = 12.sp),
        color = p.muted2,
        textAlign = TextAlign.Center,
    )
}

/** 分段控件，对应原型 .seg / .sbtn */
@Composable
fun FrpSeg(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    val p = LocalFrpPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Dimens.chipRadius))
            .background(p.card2)
            .border(1.dp, p.line2, RoundedCornerShape(Dimens.chipRadius))
            .padding(4.dp),
    ) {
        options.forEach { opt ->
            val on = opt == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .then(
                        if (on) {
                            Modifier.background(
                                Brush.linearGradient(
                                    listOf(p.accent, Color(0xFF3F6FE0)),
                                    start = Offset.Zero,
                                    end = Offset.Infinite,
                                )
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clickable { onSelect(opt) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    opt,
                    style = TextStyle(fontSize = 12.5f.sp, fontWeight = FontWeight.Bold),
                    color = if (on) Color.White else p.muted,
                )
            }
        }
    }
}

/** 字段说明（label + 可选 hint），对应原型 .field > label / .hint */
@Composable
fun FieldLabel(text: String, hint: String? = null, modifier: Modifier = Modifier.fillMaxWidth()) {
    val p = LocalFrpPalette.current
    // 把「中文名 key」拆成两段同一行显示：左侧中文不换行，右侧配置键用小号灰字右对齐，
    // 避免长键名把标签挤成两行、或换行后与输入框错位。
    val sep = text.indexOf(' ')
    Row(
        modifier.padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (sep > 0) text.substring(0, sep) else text,
            style = TextStyle(fontSize = 12.5f.sp, fontWeight = FontWeight.Bold),
            color = p.muted,
            maxLines = 1,
            softWrap = false,
        )
        if (sep > 0) {
            Spacer(Modifier.width(6.dp))
            Text(
                text.substring(sep + 1),
                style = TextStyle(fontSize = 10.5f.sp, fontFamily = MonoFamily),
                color = p.muted2,
                maxLines = 1,
                softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
    if (hint != null) {
        Text(
            hint,
            style = TextStyle(fontSize = 11.sp),
            color = p.muted2,
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
        )
    }
}

/** 多行输入（TOML 原始配置等），对应原型 textarea */
@Composable
fun FrpTextArea(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    minHeight: Dp = 260.dp,
    placeholder: String = "",
    /** 左侧显示行号（配置文本编辑用）；行高与正文严格一致才能对齐。 */
    lineNumbers: Boolean = false,
    /** 给定高度则固定高度并在内部滚动；null 表示随内容增高（由外层页面滚动）。 */
    fixedHeight: Dp? = null,
) {
    val p = LocalFrpPalette.current
    var focused by remember { mutableStateOf(false) }
    val lineH = 17.sp
    val gutter = remember(value) {
        val n = value.count { it == '\n' } + 1
        (1..n).joinToString("\n")
    }
    val base = modifier
        .fillMaxWidth()
        .then(if (fixedHeight != null) Modifier.height(fixedHeight) else Modifier.heightIn(min = minHeight))
        .clip(RoundedCornerShape(Dimens.smallRadius))
        .background(p.card2)
        .border(1.dp, if (focused) p.accent else p.line2, RoundedCornerShape(Dimens.smallRadius))
        .padding(12.dp)
    Box(base) {
        if (value.isEmpty()) {
            Text(placeholder, style = TextStyle(fontSize = 12.5f.sp), color = p.muted2)
        }
        val field: @Composable () -> Unit = {
            Row(Modifier.fillMaxWidth()) {
                if (lineNumbers) {
                    Text(
                        gutter,
                        style = TextStyle(
                            fontSize = 12.sp,
                            lineHeight = lineH,
                            fontFamily = MonoFamily,
                            textAlign = TextAlign.End,
                        ),
                        color = p.muted2,
                        modifier = Modifier.padding(end = 10.dp),
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    textStyle = TextStyle(fontSize = 12.sp, lineHeight = lineH, color = p.text, fontFamily = MonoFamily),
                    cursorBrush = SolidColor(p.accent),
                    modifier = Modifier
                        .weight(1f)
                        .then(if (fixedHeight != null) Modifier else Modifier.heightIn(min = minHeight - 24.dp)),
                )
            }
        }
        if (fixedHeight != null) {
            val scroll = rememberScrollState()
            Column(Modifier.fillMaxWidth().verticalScroll(scroll)) { field() }
        } else {
            field()
        }
    }
}
