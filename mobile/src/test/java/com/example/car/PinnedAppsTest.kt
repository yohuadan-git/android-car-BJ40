package com.yohuadan.bj40launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class PinnedAppsTest {
    @Test
    fun emptySnapshotPreservesPins() {
        val saved = listOf("one/one", "two/two")
        assertEquals(saved, reconcileAppSnapshot(saved, emptySet(), 6))
    }

    @Test
    fun lightingRespectsBoundariesAndOverrides() {
        val auto = DesktopProfile()
        assertEquals(true, auto.night(6))
        assertEquals(false, auto.night(7))
        assertEquals(false, auto.night(18))
        assertEquals(true, auto.night(19))
        assertEquals(true, auto.copy(lighting = Lighting.NIGHT).night(12))
        assertEquals(false, auto.copy(lighting = Lighting.DAY).night(23))
    }

    @Test
    fun reconcile_removesMissingAndDuplicateComponentsBeforeApplyingLimit() {
        val result = reconcilePinnedComponents(
            storedComponents = listOf("missing", "app/one", "app/one", "app/two", "app/three"),
            installedComponents = setOf("app/one", "app/two", "app/three"),
            limit = 2
        )

        assertEquals(listOf("app/one", "app/two"), result)
    }

    @Test
    fun reconcile_freesSlotPreviouslyOccupiedByUninstalledApp() {
        val result = reconcilePinnedComponents(
            storedComponents = listOf("removed/app", "app/one", "app/two"),
            installedComponents = setOf("app/one", "app/two"),
            limit = 3
        )

        assertEquals(listOf("app/one", "app/two"), result)
    }

    @Test
    fun togglePinnedComponent_addsAndRemovesMultipleSelectionsInOrder() {
        val added = togglePinnedComponent(
            currentComponents = listOf("app/one"),
            component = "app/two",
            limit = 3
        )
        val removed = togglePinnedComponent(
            currentComponents = added.components,
            component = "app/one",
            limit = 3
        )

        assertEquals(listOf("app/one", "app/two"), added.components)
        assertEquals(false, added.limitReached)
        assertEquals(listOf("app/two"), removed.components)
        assertEquals(false, removed.limitReached)
    }

    @Test
    fun togglePinnedComponent_preservesSelectionWhenLimitIsReached() {
        val result = togglePinnedComponent(
            currentComponents = listOf("app/one", "app/two"),
            component = "app/three",
            limit = 2
        )

        assertEquals(listOf("app/one", "app/two"), result.components)
        assertEquals(true, result.limitReached)
    }

    @Test
    fun longPressAtFullCapacity_stillEntersSelectionModeWithoutChangingSelection() {
        val result = handleFavoriteLongPress(
            currentComponents = listOf("app/one", "app/two"),
            component = "app/three",
            limit = 2
        )

        assertEquals(true, result.selectionMode)
        assertEquals(true, result.limitReached)
        assertEquals(listOf("app/one", "app/two"), result.components)
    }
}
