package com.yohuadan.bj40launcher

import org.junit.Assert.*
import org.junit.Test

class LauncherSetupTest {
    @Test fun setupOnlyPromptsForUnfinishedManualLaunch() {
        assertTrue(showSetupPrompt(completed = false, skipped = false, homeLaunch = false))
        assertFalse(showSetupPrompt(completed = false, skipped = false, homeLaunch = true))
        assertFalse(showSetupPrompt(completed = true, skipped = false, homeLaunch = false))
        assertFalse(showSetupPrompt(completed = false, skipped = true, homeLaunch = false))
    }

    @Test fun islandOnlyNeedsUsageForForegroundFilteringAndNeverNeedsMicrophone() {
        val basic = LauncherAccess(true, true, false, false)
        assertEquals(R.string.setup_island_ready, basic.islandStatus(false))
        assertEquals(R.string.setup_need_usage, basic.islandStatus(true))
        assertEquals(R.string.setup_island_ready, basic.copy(usage = true).islandStatus(true))
        assertEquals(R.string.setup_need_listener, basic.copy(notifications = false).islandStatus(false))
        assertEquals(R.string.setup_need_overlay, basic.copy(overlay = false).islandStatus(false))
    }

    @Test fun missingSystemInformationIsNotReportedAsAGrant() {
        val incomplete = LauncherAccess(true, true, null, null)
        assertEquals(R.string.setup_unknown, incomplete.islandStatus(true))
        assertEquals(R.string.setup_island_ready, incomplete.islandStatus(false))
        assertEquals(R.string.setup_unknown, incomplete.copy(overlay = null).islandStatus(false))
        assertEquals(R.string.setup_unknown, incomplete.copy(notifications = null).islandStatus(false))
    }
}
