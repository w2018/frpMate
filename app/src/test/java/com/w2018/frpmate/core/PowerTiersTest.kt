package com.w2018.frpmate.core

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 智能省电档位判定：必须是「按区间」判定，不能依赖「必须越过某个电量点」。
 *
 * 规则：充电→1；未充电 >70→1；30..70→2；<30→3。
 */
class PowerTiersTest {

    private fun tier(level: Int, charging: Boolean, current: Int = 1) =
        PowerTiers.computeTier(level, charging, current)

    @Test
    fun chargingAlwaysTier1() {
        assertEquals(1, tier(5, charging = true))
        assertEquals(1, tier(50, charging = true))
        assertEquals(1, tier(100, charging = true))
    }

    @Test
    fun intervalBoundaries() {
        assertEquals(1, tier(71, charging = false))
        assertEquals(1, tier(100, charging = false))
        assertEquals(2, tier(70, charging = false))
        assertEquals(2, tier(30, charging = false))
        assertEquals(3, tier(29, charging = false))
        assertEquals(3, tier(0, charging = false))
    }

    /** 关键回归：档三暂停后插电→档一，再拔电必须立刻回到档三，而不是停在档一。 */
    @Test
    fun resumeAfterUnplugFromTier3() {
        // 25% 未充电 → 档三
        assertEquals(3, tier(25, charging = false, current = 1))
        // 插电 → 立刻档一
        assertEquals(1, tier(25, charging = true, current = 3))
        // 拔电（current 已是 1）→ 必须重新判成档三，不能因为「没越过 20%」而滞留
        assertEquals(3, tier(25, charging = false, current = 1))
    }

    /** 档二 → 档一 只要跨过 70 就切，不要求「先到某个点」。 */
    @Test
    fun crossingBetweenTier1And2() {
        assertEquals(2, tier(60, charging = false, current = 1))
        assertEquals(1, tier(72, charging = false, current = 2))
        assertEquals(2, tier(69, charging = false, current = 1))
    }
}