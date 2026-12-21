package com.yohuadan.bj40launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaNotificationSelectionTest {
    @Test
    fun mediaNotification_isPreferredOverNewerNonMediaNotification() {
        val media = snapshot(key = "media", postTime = 10L, isMedia = true)
        val newerOther = snapshot(key = "download", postTime = 20L, isMedia = false)

        assertEquals(
            media,
            selectMediaNotificationSnapshot(
                listOf(media, newerOther),
                TEST_PACKAGE
            )
        )
    }

    @Test
    fun removingCurrentSnapshot_fallsBackToRemainingNotification() {
        val current = snapshot(key = "current", postTime = 20L, isMedia = true)
        val remaining = snapshot(key = "remaining", postTime = 10L, isMedia = true)
        val activeAfterRemoval = listOf(current, remaining).filterNot { it.key == current.key }

        assertEquals(
            remaining,
            selectMediaNotificationSnapshot(activeAfterRemoval, TEST_PACKAGE)
        )
    }

    @Test
    fun newestMediaNotification_isSelectedWhenSeveralRemain() {
        val older = snapshot(key = "older", postTime = 10L, isMedia = true)
        val newer = snapshot(key = "newer", postTime = 30L, isMedia = true)

        assertEquals(
            newer,
            selectMediaNotificationSnapshot(listOf(older, newer), TEST_PACKAGE)
        )
    }

    @Test
    fun onlyNonMediaNotifications_returnsNull() {
        assertNull(
            selectMediaNotificationSnapshot(
                listOf(
                    snapshot(key = "download", postTime = 20L, isMedia = false),
                    snapshot(key = "promotion", postTime = 30L, isMedia = false)
                ),
                TEST_PACKAGE
            )
        )
    }

    private fun snapshot(
        key: String,
        postTime: Long,
        isMedia: Boolean
    ) = MediaNotificationSnapshot(
        key = key,
        packageName = TEST_PACKAGE,
        candidates = listOf("歌词"),
        postTime = postTime,
        isMediaNotification = isMedia
    )

    private companion object {
        const val TEST_PACKAGE = "com.example.music"
    }
}
