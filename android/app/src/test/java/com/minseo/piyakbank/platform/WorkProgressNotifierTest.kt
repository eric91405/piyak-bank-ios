package com.minseo.piyakbank.platform

import com.minseo.piyakbank.core.*
import org.junit.Assert.*
import org.junit.Test

class WorkProgressNotifierTest {
    private val start = ClockSample(1_790_000_000_000, 100_000, "boot")
    private fun at(minutes: Long) = start.copy(wallMillis = start.wallMillis + minutes * 60_000, elapsedMillis = start.elapsedMillis + minutes * 60_000)
    private fun bank(progress: Boolean = true, onboarded: Boolean = true) =
        PersistentState(DomainEngine.fresh(start), UserSettings(wage = 12_000, onboarded = onboarded, progressNotification = progress), instanceId = "bank")
    private fun PersistentState.started() = copy(data = DomainEngine.start(data, settings.wage, start, "work"))

    /** The notification shade, with a switch for the permission and one for a post that is refused. */
    private class Shade(var allowed: Boolean = true, var refuse: Boolean = false) : ProgressSystem {
        var posted: WorkProgress.Posted? = null
        var swiped: String? = null
        val log = mutableListOf<String>()
        override fun available() = allowed
        override fun posted() = posted
        override fun dismissed() = swiped
        override fun show(live: WorkProgress.Live) {
            if (refuse) throw SecurityException("revoked")
            posted = WorkProgress.Posted(live.sessionId, live.shown.stage, false, live.timerStartMillis); log += "show ${live.title} / ${live.detail}"
        }
        override fun result(finished: WorkProgress.Finished) {
            if (refuse) throw SecurityException("revoked")
            posted = posted?.copy(finished = true); log += "result ${finished.detail}"
        }
        override fun clear() { posted = null; swiped = null; log += "clear" }
    }

    @Test fun aShiftIsPostedOncePerStageAndItsResultStays() {
        val shade = Shade()
        var state = bank()
        WorkProgressNotifier.synchronize(state, at(0).wallMillis, shade)
        assertTrue("Nothing to show before a shift", shade.log.isEmpty())

        state = state.started()
        WorkProgressNotifier.synchronize(state, at(0).wallMillis, shade)
        assertEquals(listOf("show 삐약이와 근무 중 / 시급 12,000원 · 휴식 제외 근무 시간"), shade.log)
        // Every later checkpoint of the same stage leaves the running clock alone.
        WorkProgressNotifier.synchronize(state, at(10).wallMillis, shade)
        WorkProgressNotifier.synchronize(state.copy(data = DomainEngine.checkpoint(state.data, at(20))), at(20).wallMillis, shade)
        assertEquals(1, shade.log.size)

        state = state.copy(data = DomainEngine.pause(state.data, at(30)))
        WorkProgressNotifier.synchronize(state, at(30).wallMillis, shade)
        assertEquals("show 쉬는 중 / 이번 근무 6,000원 · 휴식은 무급이에요", shade.log.last())
        state = state.copy(data = DomainEngine.resume(state.data, state.settings.wage, at(40)))
        WorkProgressNotifier.synchronize(state, at(40).wallMillis, shade)
        assertEquals(3, shade.log.size)

        state = state.copy(data = DomainEngine.finish(state.data, at(70)))
        WorkProgressNotifier.synchronize(state, at(70).wallMillis, shade)
        assertEquals("result 1시간 0분 · 이번 근무 12,000원 (세전 예상)", shade.log.last())
        assertEquals(true, shade.posted?.finished)
        WorkProgressNotifier.synchronize(state, at(75).wallMillis, shade)
        assertEquals("The result is left to its own timeout", 4, shade.log.size)
    }

    @Test fun theSavedSettingAloneNeverCountsAsShown() {
        // Turned on in the app, but the system does not allow it (permission or channel off).
        val shade = Shade(allowed = false)
        val state = bank().started()
        WorkProgressNotifier.synchronize(state, at(1).wallMillis, shade)
        assertEquals(listOf("clear"), shade.log)
        assertNull(shade.posted)
        // Allowed again later: the next checkpoint posts it, nothing was cached as done.
        shade.allowed = true
        WorkProgressNotifier.synchronize(state, at(2).wallMillis, shade)
        assertEquals("show 삐약이와 근무 중 / 시급 12,000원 · 휴식 제외 근무 시간", shade.log.last())
        // Turned off in the app: it comes down even though the system would allow it.
        WorkProgressNotifier.synchronize(state.copy(settings = state.settings.copy(progressNotification = false)), at(3).wallMillis, shade)
        assertEquals("clear", shade.log.last())
        assertNull(shade.posted)
        // Before onboarding nothing is shown either.
        val early = Shade()
        WorkProgressNotifier.synchronize(bank(onboarded = false).started(), at(1).wallMillis, early)
        assertEquals(listOf("clear"), early.log)
    }

    @Test fun aRefusedPostClearsTheNotificationAndLeavesTheBankAlone() {
        val shade = Shade(refuse = true)
        val state = bank().started()
        WorkProgressNotifier.synchronize(state, at(1).wallMillis, shade)
        assertEquals(listOf("clear"), shade.log)
        assertNotNull("The shift itself is untouched", state.data.active)
        // Once posting works again it is shown.
        shade.refuse = false
        WorkProgressNotifier.synchronize(state, at(2).wallMillis, shade)
        assertEquals(2, shade.log.size)
        // A refused result is cleared as well.
        shade.refuse = true
        WorkProgressNotifier.synchronize(state.copy(data = DomainEngine.finish(state.data, at(30))), at(30).wallMillis, shade)
        assertEquals("clear", shade.log.last())
    }

    @Test fun aSwipedShiftStaysAwayUntilTheNextOne() {
        val shade = Shade()
        var state = bank().started()
        WorkProgressNotifier.synchronize(state, at(1).wallMillis, shade)
        // The user swipes it away: the system no longer has it and remembers which shift it was.
        shade.posted = null; shade.swiped = "work"
        state = state.copy(data = DomainEngine.pause(state.data, at(5)))
        WorkProgressNotifier.synchronize(state, at(5).wallMillis, shade)
        state = state.copy(data = DomainEngine.finish(state.data, at(9)))
        WorkProgressNotifier.synchronize(state, at(9).wallMillis, shade)
        assertEquals("Neither the pause nor the result brings it back", 1, shade.log.size)
        state = state.copy(data = DomainEngine.start(state.data, state.settings.wage, at(20), "next"))
        WorkProgressNotifier.synchronize(state, at(20).wallMillis, shade)
        assertEquals(2, shade.log.size)
        assertEquals("next", shade.posted?.sessionId)
    }
}
