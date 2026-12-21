package com.yohuadan.bj40launcher

internal fun reconcilePinnedComponents(
    storedComponents: List<String>,
    installedComponents: Set<String>,
    limit: Int
): List<String> = storedComponents
    .asSequence()
    .filter(installedComponents::contains)
    .distinct()
    .take(limit)
    .toList()

internal data class PinnedSelectionResult(
    val components: List<String>,
    val limitReached: Boolean
)

internal fun togglePinnedComponent(
    currentComponents: List<String>,
    component: String,
    limit: Int
): PinnedSelectionResult {
    val updated = currentComponents.distinct().toMutableList()
    if (updated.remove(component)) {
        return PinnedSelectionResult(updated, limitReached = false)
    }
    if (updated.size >= limit) {
        return PinnedSelectionResult(updated, limitReached = true)
    }
    updated.add(component)
    return PinnedSelectionResult(updated, limitReached = false)
}

internal data class FavoriteLongPressResult(
    val components: List<String>,
    val selectionMode: Boolean,
    val limitReached: Boolean
)

internal fun handleFavoriteLongPress(
    currentComponents: List<String>,
    component: String,
    limit: Int
): FavoriteLongPressResult {
    val selection = togglePinnedComponent(currentComponents, component, limit)
    return FavoriteLongPressResult(
        components = selection.components,
        selectionMode = true,
        limitReached = selection.limitReached
    )
}

// Package enumeration can temporarily return no launchers during wake-up.
internal fun reconcileAppSnapshot(stored: List<String>, available: Set<String>, limit: Int) =
    if (available.isEmpty()) stored else reconcilePinnedComponents(stored, available, limit)
