package com.yohuadan.bj40launcher

internal data class MediaNotificationSnapshot(
    val key: String,
    val packageName: String,
    val candidates: List<CharSequence>,
    val postTime: Long,
    val isMediaNotification: Boolean
)

internal fun selectMediaNotificationSnapshot(
    snapshots: Collection<MediaNotificationSnapshot>,
    packageName: String
): MediaNotificationSnapshot? = snapshots
    .asSequence()
    .filter { it.packageName == packageName && it.isMediaNotification }
    .maxByOrNull { it.postTime }
