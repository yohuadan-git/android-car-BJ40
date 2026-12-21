package com.yohuadan.bj40launcher

import org.junit.Assert.*
import org.junit.Test

class AmapGuideTest {
    private fun parse(vararg values: Pair<String, Any>): AmapGuide? {
        val data = values.toMap()
        return parseGuide(GuideFields { data[it] }, 5000L)
    }

    @Test fun normalGuidanceExpiresWithoutFurtherData() {
        val item = requireNotNull(parse("TYPE" to 0, "ICON" to 3, "SEG_REMAIN_DIS" to 300,
            "NEXT_ROAD_NAME" to "建设大道", "ROUTE_REMAIN_DIS" to 8600L, "ROUTE_REMAIN_TIME" to 1080))
        assertEquals(R.string.nav_right, guideTurn(item.icon))
        assertEquals("300", item.segment)
        assertEquals("8600", item.remaining)
        assertEquals("1080", item.time)
        assertTrue(item.fresh(16999))
        assertFalse(item.fresh(17000))
    }

    @Test fun supportsFormattedSimulationDataAndUnknownIcons() {
        val item = requireNotNull(parse("TYPE" to "1", "NEW_ICON" to 999,
            "SEG_REMAIN_DIS_AUTO" to "1.2公里", "ROUTE_REMAIN_TIME_AUTO" to "18分钟"))
        assertEquals(1, item.mode)
        assertEquals("1.2公里", item.segment)
        assertEquals(R.string.nav_follow, guideTurn(item.icon))
        assertEquals("18分钟", item.time)
    }

    @Test fun rejectsCruiseMalformedAndFinishedMessages() {
        assertNull(parse("TYPE" to 2, "ICON" to 3, "SEG_REMAIN_DIS" to 300))
        assertNull(parse("TYPE" to "bad", "ICON" to 3, "SEG_REMAIN_DIS" to 300))
        assertNull(parse("ICON" to 3, "SEG_REMAIN_DIS" to -1))
        assertNull(parse("ICON" to 0, "SEG_REMAIN_DIS" to 20))
        assertNull(parse("ICON" to 15, "SEG_REMAIN_DIS" to 0, "ROUTE_REMAIN_DIS" to 0))
    }
}
