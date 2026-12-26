package org.cortex.terminal.audio

/**
 * Simple per-channel rate limiter for terminal feedback sounds. Prevents a program spamming BEL or
 * OSC notifications from flooding Android's notification/audio pipeline. Pure Kotlin so the policy
 * can be tested with a fake clock.
 */
class ToneRateLimiter(
    private val minIntervalMs: Long = 70L,
    private val windowMs: Long = 5_000L,
    private val maxInWindow: Int = 8,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val events = ArrayDeque<Long>()
    private var last = Long.MIN_VALUE

    @Synchronized
    fun allow(): Boolean {
        val now = clock()
        while (events.isNotEmpty() && now - events.first() >= windowMs) events.removeFirst()
        if (last != Long.MIN_VALUE && now - last < minIntervalMs) return false
        if (events.size >= maxInWindow) return false
        events.addLast(now)
        last = now
        return true
    }
}
