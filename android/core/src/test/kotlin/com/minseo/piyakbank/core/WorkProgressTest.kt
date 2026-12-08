package com.minseo.piyakbank.core

import com.minseo.piyakbank.core.TestBank.Companion.HOUR
import com.minseo.piyakbank.core.TestBank.Companion.MINUTE
import org.junit.Assert.*
import org.junit.Test

class WorkProgressTest {
    private val instance = "bank-1"
    private fun live(bank: TestBank) = WorkProgress.live(bank.state, instance, 9_999, bank.now().wallMillis)
    private fun plan(bank: TestBank, posted: WorkProgress.Posted?, dismissed: String? = null, enabled: Boolean = true, onboarded: Boolean = true) =
        WorkProgress.plan(enabled, onboarded, bank.state, instance, 9_999, posted, dismissed, bank.now().wallMillis)
    private fun posted(live: WorkProgress.Live) = WorkProgress.Posted(live.sessionId, live.shown.stage, false, live.timerStartMillis)

    @Test fun theNotificationShowsPaidTimeAndTheWage() {
        val bank = TestBank()
        assertNull(live(bank))
        bank.start(); bank.advance(90 * MINUTE)
        val working = live(bank)!!
        assertFalse(working.paused)
        assertEquals("삐약이와 근무 중", working.title)
        assertEquals("시급 10,320원 · 휴식 제외 근무 시간", working.detail)
        assertEquals(90 * MINUTE, working.paidMillis)
        // 시계는 근무를 시작한 때부터 흐른다.
        assertEquals(bank.initial.wallMillis, working.timerStartMillis)
        assertEquals(listOf(WatchAction.PAUSE, WatchAction.FINISH), working.actions)
        assertEquals(WorkActions.shown(instance, bank.state), working.shown)

        bank.pause(); bank.advance(30 * MINUTE)
        val paused = live(bank)!!
        assertTrue(paused.paused)
        assertEquals("쉬는 중", paused.title)
        // 쉬는 동안 근무 시간과 예상 수익은 멈춰 있다.
        assertEquals(90 * MINUTE, paused.paidMillis)
        assertEquals("휴식 제외 1시간 30분", paused.paidText)
        assertEquals(15_480L, paused.earned)
        assertEquals("이번 근무 15,480원 · 휴식은 무급이에요", paused.detail)
        assertEquals(10_320, paused.wage)
        assertEquals(listOf(WatchAction.RESUME, WatchAction.FINISH), paused.actions)

        bank.resume(); bank.advance(30 * MINUTE)
        val again = live(bank)!!
        // 쉰 30분만큼 시계의 출발점이 뒤로 밀린다.
        assertEquals(bank.initial.wallMillis + 30 * MINUTE, again.timerStartMillis)
        assertEquals(2 * HOUR, again.paidMillis)
    }

    @Test fun durationsReadLikeTheLockScreen() {
        assertEquals("1분 미만", WorkProgress.duration(0))
        assertEquals("1분 미만", WorkProgress.duration(59_999))
        assertEquals("1분", WorkProgress.duration(MINUTE))
        assertEquals("59분", WorkProgress.duration(HOUR - 1))
        assertEquals("1시간 0분", WorkProgress.duration(HOUR))
        assertEquals("12시간 5분", WorkProgress.duration(12 * HOUR + 5 * MINUTE + 59_000))
        assertEquals("1분 미만", WorkProgress.duration(-5))
    }

    @Test fun itIsPostedOnceForEachStageOfAShift() {
        val bank = TestBank()
        // 근무가 없으면 띄울 것도 없다.
        assertEquals(WorkProgress.Plan.Leave, plan(bank, null))
        bank.start(); bank.advance(MINUTE)
        val first = plan(bank, null)
        assertTrue(first is WorkProgress.Plan.Show)
        val shownLive = (first as WorkProgress.Plan.Show).live
        // 같은 단계에서는 시스템이 시계를 그리므로 다시 올리지 않는다.
        bank.advance(10 * MINUTE)
        assertEquals(WorkProgress.Plan.Leave, plan(bank, posted(shownLive)))
        // 쉬기·다시 일하기마다 다시 그린다.
        bank.pause()
        val paused = plan(bank, posted(shownLive))
        assertTrue((paused as WorkProgress.Plan.Show).live.paused)
        bank.advance(MINUTE); bank.resume()
        assertFalse((plan(bank, posted(paused.live)) as WorkProgress.Plan.Show).live.paused)
    }

    @Test fun aChangedDeviceClockRedrawsTheRunningClock() {
        val bank = TestBank()
        bank.start(); bank.advance(10 * MINUTE)
        val shown = live(bank)!!
        // 시각이 조금 보정된 정도로는 다시 올리지 않는다.
        val nudged = bank.now().let { it.copy(wallMillis = it.wallMillis + 500) }
        val drifted = DomainEngine.checkpoint(bank.state, nudged)
        assertEquals(WorkProgress.Plan.Leave, WorkProgress.plan(true, true, drifted, instance, 9_999, posted(shown), null, nudged.wallMillis))

        // 사용자가 기기 시각을 두 시간 앞으로 돌렸다. 근무 시간은 그대로이고 시간표만 옮겨진다.
        val jumped = bank.now().let { it.copy(wallMillis = it.wallMillis + 2 * HOUR) }
        val moved = DomainEngine.checkpoint(bank.state, jumped)
        val redraw = WorkProgress.plan(true, true, moved, instance, 9_999, posted(shown), null, jumped.wallMillis)
        val again = (redraw as WorkProgress.Plan.Show).live
        assertEquals(10 * MINUTE, again.paidMillis)
        assertEquals(shown.timerStartMillis + 2 * HOUR, again.timerStartMillis)
        assertEquals(shown.shown, again.shown)
        // 다시 올린 뒤에는 그대로 둔다. 쉬는 중에는 시계가 없으니 시각이 바뀌어도 그대로다.
        assertEquals(WorkProgress.Plan.Leave, WorkProgress.plan(true, true, moved, instance, 9_999, posted(again), null, jumped.wallMillis + MINUTE))
        bank.pause()
        val resting = live(bank)!!
        val later = bank.now().let { it.copy(wallMillis = it.wallMillis + 2 * HOUR) }
        assertEquals(WorkProgress.Plan.Leave, WorkProgress.plan(true, true, DomainEngine.checkpoint(bank.state, later), instance, 9_999, posted(resting), null, later.wallMillis))
        // 출발점을 모르는 옛 기록은 한 번 다시 그린다.
        bank.resume()
        val working = live(bank)!!
        assertTrue(plan(bank, WorkProgress.Posted(working.sessionId, working.shown.stage, false)) is WorkProgress.Plan.Show)
    }

    @Test fun theResultStaysOnlyForASavedShift() {
        val bank = TestBank()
        bank.start(); bank.advance(2 * HOUR)
        val live = live(bank)!!
        bank.finish(); bank.advance(MINUTE)
        val result = plan(bank, posted(live))
        assertTrue(result is WorkProgress.Plan.Result)
        val finished = (result as WorkProgress.Plan.Result).finished
        assertEquals("근무를 저장했어요", finished.title)
        assertEquals("2시간 0분 · 이번 근무 20,640원 (세전 예상)", finished.detail)
        assertEquals(15 * MINUTE, WorkProgress.finishedLingerMillis)
        // 결과가 떠 있는 동안에는 건드리지 않는다(시간이 지나면 시스템이 내린다).
        assertEquals(WorkProgress.Plan.Leave, plan(bank, WorkProgress.Posted(live.sessionId, live.shown.stage, true)))

        // 근무 중에 초기화하거나 기록이 지워졌다면 결과를 남기지 않는다.
        val wiped = TestBank()
        assertEquals(WorkProgress.Plan.Clear, plan(wiped, posted(live)))
        bank.state = DomainEngine.deleteRecord(bank.state, live.sessionId, 0)
        assertEquals(WorkProgress.Plan.Clear, plan(bank, posted(live)))
        assertNull(WorkProgress.finished(bank.state, live.sessionId, bank.now().wallMillis))
    }

    @Test fun aNewShiftReplacesWhatWasThere() {
        val bank = TestBank()
        bank.start(); bank.advance(HOUR)
        val old = live(bank)!!
        bank.finish(); bank.advance(MINUTE); bank.start()
        // 지난 근무의 알림이든 그 결과든, 새 근무가 대신한다.
        val overLive = plan(bank, posted(old))
        assertNotEquals(old.sessionId, (overLive as WorkProgress.Plan.Show).live.sessionId)
        assertTrue(plan(bank, WorkProgress.Posted(old.sessionId, old.shown.stage, true)) is WorkProgress.Plan.Show)
    }

    @Test fun turnedOffOrSwipedAwayItStaysAway() {
        val bank = TestBank()
        bank.start(); bank.advance(HOUR)
        val live = live(bank)!!
        // 설정에서 껐거나 시스템이 알림을 막았으면 내린다. 처음 설정 전에도.
        assertEquals(WorkProgress.Plan.Clear, plan(bank, posted(live), enabled = false))
        assertEquals(WorkProgress.Plan.Clear, plan(bank, null, enabled = false))
        assertEquals(WorkProgress.Plan.Clear, plan(bank, null, onboarded = false))
        // 사용자가 밀어서 지운 근무는 다시 띄우지 않는다. 쉬었다 와도.
        assertEquals(WorkProgress.Plan.Leave, plan(bank, null, dismissed = live.sessionId))
        bank.pause(); bank.advance(MINUTE); bank.resume()
        assertEquals(WorkProgress.Plan.Leave, plan(bank, null, dismissed = live.sessionId))
        // 그 근무가 끝나도 결과를 띄우지 않고, 다음 근무는 다시 보여 준다.
        bank.finish()
        assertEquals(WorkProgress.Plan.Leave, plan(bank, null, dismissed = live.sessionId))
        bank.advance(MINUTE); bank.start()
        assertTrue(plan(bank, null, dismissed = live.sessionId) is WorkProgress.Plan.Show)
    }

    @Test fun theDefaultWageIsUsedOnlyBeforeAnyPaidTime() {
        val bank = TestBank()
        bank.start()
        assertEquals(10_320, live(bank)!!.wage)
        // 유급 구간이 하나도 없는(잘못 저장된) 근무라도 알림은 기본 시급으로 그릴 수 있다.
        val active = bank.state.active!!
        val odd = bank.state.copy(active = active.copy(segments = listOf(active.segments.single().copy(hourlyWage = 0))))
        assertEquals(9_999, WorkProgress.live(odd, instance, 9_999, bank.now().wallMillis)!!.wage)
    }
}
