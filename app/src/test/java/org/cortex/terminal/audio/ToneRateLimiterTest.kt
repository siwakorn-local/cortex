package org.cortex.terminal.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToneRateLimiterTest {

    @Test
    fun dropsEventsInsideMinimumIntervalAndCapsBurstWindow() {
        var now = 1000L
        val limiter = ToneRateLimiter(minIntervalMs = 70, windowMs = 5000, maxInWindow = 3) { now }
        assertTrue(limiter.allow())
        now += 20
        assertFalse(limiter.allow()) // too close to the previous event
        now += 60
        assertTrue(limiter.allow())
        now += 100
        assertTrue(limiter.allow())
        now += 100
        assertFalse(limiter.allow()) // window cap of 3 reached
        now += 5000
        assertTrue(limiter.allow()) // old events expire
    }
}
