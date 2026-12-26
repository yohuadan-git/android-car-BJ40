package com.yohuadan.bj40launcher

import org.junit.Assert.*
import org.junit.Test

class WallpaperRequestsTest {
    @Test fun resumeCannotCancelPickerAndLateRestoreCannotWin() {
        val loads = WallpaperRequests<String>()
        val old = requireNotNull(loads.restore())
        val pick = loads.select("photo")
        assertNull(loads.restore())
        assertFalse(loads.complete(old))
        assertEquals("photo", loads.selection)
        assertTrue(loads.complete(pick))
        assertNull(loads.selection)
        assertNotNull(loads.restore())
    }

    @Test fun onlyLatestChoiceMayCommitEvenForSameUri() {
        val loads = WallpaperRequests<String>()
        val first = loads.select("photo")
        val second = loads.select("photo")
        assertFalse(loads.complete(first))
        assertEquals("photo", loads.selection)
        loads.cancel()
        assertFalse(loads.complete(second))
        assertNull(loads.selection)
    }
}
