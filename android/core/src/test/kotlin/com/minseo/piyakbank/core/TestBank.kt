package com.minseo.piyakbank.core

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.fail

/** A bank driven only through the engine, with one clock that never runs backwards. */
internal class TestBank(points: Long = 0) {
    /** Midnight in Korea, so a day's reward allowance starts with the clock. */
    val initial = ClockSample(Instant.parse("2026-09-20T15:00:00Z").toEpochMilli(), 100_000, "boot-1")
    var offset = 0L
        private set
    var state: AppState = DomainEngine.fresh(initial)
    private var shifts = 0

    init { if (points > 0) earn(points) }

    fun now() = ClockSample(initial.wallMillis + offset, initial.elapsedMillis + offset, initial.bootId)
    fun advance(millis: Long) { offset += millis }
    fun nextDay() { offset += DAY - offset % DAY }
    val balance: Long get() = DomainEngine.balance(state)

    /** Timer shifts on fresh Korean days until `points` are credited: 6 seconds a point. */
    fun earn(points: Long) {
        var left = points
        while (left > 0) {
            if (offset % DAY != 0L || shifts > 0) nextDay()
            val take = minOf(left, RewardPolicy.dailyPointLimit)
            work(take * RewardPolicy.millisecondsPerPoint)
            left -= take
        }
        nextDay()
    }

    /** One finished timer shift from now. */
    fun work(millis: Long) {
        start(); advance(millis); finish()
    }
    fun start() { state = DomainEngine.start(state, 10_320, now(), "shift-${++shifts}") }
    fun pause() { state = DomainEngine.pause(state, now()) }
    fun resume() { state = DomainEngine.resume(state, 10_320, now()) }
    fun finish() { state = DomainEngine.finish(state, now()) }

    companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
        const val DAY = 24 * HOUR
        fun failure(code: ErrorCode, action: () -> Unit) {
            try { action(); fail("Expected $code") } catch (error: DomainException) { assertEquals(code, error.code) }
        }
    }
}
