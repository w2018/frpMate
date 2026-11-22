package com.w2018.frpmate.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.w2018.frpmate.core.Prefs
import com.w2018.frpmate.core.Traffic
import com.w2018.frpmate.core.TrafficStore
import com.w2018.frpmate.ui.Ui
import com.w2018.frpmate.ui.components.FrpButton
import com.w2018.frpmate.ui.components.FrpCard
import com.w2018.frpmate.ui.components.SectionTitle
import com.w2018.frpmate.ui.theme.Dimens
import com.w2018.frpmate.ui.theme.LocalFrpPalette

/**
 * 流量统计：今日 / 昨日 / 最近 7 天 / 本月 / 今年 / 总计，可一键清空历史。
 * 数据来自 [TrafficStore]（按自然日持久化）。
 */
@Composable
fun TrafficScreen(onBack: () -> Unit = {}) {
    val p = LocalFrpPalette.current
    val ctx = LocalContext.current
    // revision 变化时重新取数（清空/落盘后刷新）
    val rev = TrafficStore.revision
    val buckets = remember(rev) { TrafficStore.buckets(ctx) }
    val series = remember(rev) { TrafficStore.series(ctx, 7) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Dimens.pagePadding)
            .padding(top = 8.dp, bottom = 24.dp),
    ) {
        FrpCard(padding = PaddingValues(14.dp)) {
            Column {
                Text("按自然日累计本应用的上行 / 下行流量", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                Spacer(Modifier.height(5.dp))
                Text(
                    "统计的是这台手机上的本应用从安装以来的流量，跨重启保留；卸载重装会归零。",
                    fontSize = 11.sp,
                    color = p.muted2,
                    lineHeight = 16.sp,
                )
            }
        }

        if (Prefs.powerTier >= 2) {
            Spacer(Modifier.height(12.dp))
            FrpCard(padding = PaddingValues(12.dp)) {
                Text(
                    "⚡ 智能省电中（当前电量档）：降低刷新与探测频率、不显示实时网速；看门狗与心跳保活，frp 连接不断开，流量照常统计。",
                    fontSize = 11.sp,
                    color = p.muted2,
                    lineHeight = 16.sp,
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        SectionTitle("最近 7 天趋势")
        FrpCard(padding = PaddingValues(14.dp)) {
            TrafficBars(series)
        }

        Spacer(Modifier.height(14.dp))
        SectionTitle("流量明细")
        FrpCard(padding = PaddingValues(vertical = 4.dp, horizontal = 14.dp)) {
            Column {
                buckets.forEachIndexed { i, b ->
                    TrafficRow(label = b.label, up = b.up, down = b.down, total = b.total)
                    if (i != buckets.lastIndex) {
                        androidx.compose.material3.HorizontalDivider(
                            thickness = 1.dp,
                            color = p.line,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        FrpButton(
            "清空流量统计",
            { Ui.confirmTitle("清空流量统计", "将清除全部历史流量记录，不可恢复。当前连接不会被断开。", danger = true) {
                TrafficStore.clear(ctx)
                Ui.toast("已清空流量统计")
            } },
            primary = false,
            danger = true,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "清空只影响统计数字，不影响连接与代理配置。",
            fontSize = 10.5f.sp,
            color = p.muted2,
        )
    }
}

@Composable
private fun TrafficBars(series: List<Triple<String, Long, Long>>) {
    val p = LocalFrpPalette.current
    val maxTotal = series.maxOfOrNull { it.second + it.third }?.coerceAtLeast(1L) ?: 1L
    val maxBar = 96.dp
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        series.forEach { (label, up, down) ->
            val total = up + down
            val h = maxBar * (total.toFloat() / maxTotal.toFloat())
            Column(
                Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .width(16.dp)
                        .height(if (total <= 0L) 2.dp else h.coerceAtLeast(3.dp))
                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(p.accent, p.accent.copy(alpha = 0.55f)),
                            ),
                        ),
                )
                Spacer(Modifier.height(5.dp))
                Text(label, fontSize = 9.5f.sp, color = p.muted2)
                Text(
                    if (total <= 0L) "—" else Traffic.human(total),
                    fontSize = 8.5f.sp,
                    color = p.muted,
                )
            }
        }
    }
}

@Composable
private fun TrafficRow(label: String, up: Long, down: Long, total: Long) {
    val p = LocalFrpPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 13.5f.sp, fontWeight = FontWeight.SemiBold, color = p.text)
            Spacer(Modifier.height(3.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("↑ ${Traffic.human(up)}", fontSize = 11.sp, color = p.muted2)
                Text("↓ ${Traffic.human(down)}", fontSize = 11.sp, color = p.muted2)
            }
        }
        Text(
            Traffic.human(total),
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = p.accent,
        )
    }
}
