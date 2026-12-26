package com.yohuadan.bj40launcher

import org.junit.Assert.*
import org.junit.Test

class MediaReconnectTest {
    @Test fun transientFailuresHaveBoundedBackoff() {
        val retries = MediaReconnect()
        assertEquals(listOf(500L, 1500L, 4000L), List(3) { retries.nextDelay() })
        repeat(10) { assertNull(retries.nextDelay()) }
    }

    @Test fun successfulConnectionOrNewWakeGetsFreshBudget() {
        val retries = MediaReconnect()
        repeat(4) { retries.nextDelay() }
        retries.reset()
        assertEquals(500L, retries.nextDelay())
        retries.reset()
        assertEquals(500L, retries.nextDelay())
    }
}
