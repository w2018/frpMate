package com.w2018.frpmate.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.w2018.frpmate.core.ProxyTemplate
import com.w2018.frpmate.core.Templates
import com.w2018.frpmate.ui.components.FrpCard
import com.w2018.frpmate.ui.components.FrpTag
import com.w2018.frpmate.ui.theme.Dimens
import com.w2018.frpmate.ui.theme.LocalFrpPalette

/**
 * 模板库。按用户要求改为「引导式」：选模板 → 直接进代理编辑页 → 保存后才加入配置。
 * @param onPick 选中模板回调（由 AppRoot 负责跳转到编辑页并携带草稿）
 */
@Composable
fun TemplatesScreen(onBack: () -> Unit, onPick: (ProxyTemplate) -> Unit) {
    val p = LocalFrpPalette.current
    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(4.dp))
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Dimens.pagePadding)
                .padding(bottom = 20.dp)
        ) {
            FrpCard(padding = PaddingValues(13.dp)) {
                Column {
                    Text(
                        "📦 选一个模板 → 填写参数 → 保存后才会添加",
                        fontSize = 11.5f.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.text,
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        "模板只是把常用字段（类型 / 端口 / 域名）预填好，你可以在编辑页改成任意值；不保存直接返回则不会产生代理。",
                        fontSize = 11.sp,
                        color = p.muted2,
                        lineHeight = 16.sp,
                    )
                }
            }
            Spacer(Modifier.height(13.dp))
            val tpls = Templates.all
            tpls.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().padding(bottom = 9.dp)) {
                    pair.forEach { t ->
                        Box(Modifier.weight(1f).padding(end = 9.dp)) {
                            FrpCard(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(Dimens.innerRadius))
                                    .clickable { onPick(t) },
                                padding = PaddingValues(13.dp),
                            ) {
                                Column {
                                    Text(t.icon, fontSize = 18.sp)
                                    Spacer(Modifier.height(6.dp))
                                    Text(t.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.text)
                                    Spacer(Modifier.height(3.dp))
                                    Text(t.desc, fontSize = 10.5f.sp, color = p.muted2, lineHeight = 14.sp)
                                    Spacer(Modifier.height(8.dp))
                                    FrpTag(t.type)
                                }
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(4.dp))
            FrpCard(padding = PaddingValues(12.dp)) {
                Text(
                    "其余参数（加密、压缩、健康检查等）使用 frp 默认值，可在代理编辑页的「高级选项」里调整。",
                    fontSize = 11.sp,
                    color = p.muted2,
                )
            }
        }
    }
}

/** 轻量分隔，给个别页面复用。 */
@Composable
fun ThinDivider() {
    val p = LocalFrpPalette.current
    Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
}