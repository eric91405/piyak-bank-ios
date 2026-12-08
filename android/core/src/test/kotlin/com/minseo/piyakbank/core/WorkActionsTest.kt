package com.minseo.piyakbank.core

import com.minseo.piyakbank.core.TestBank.Companion.HOUR
import com.minseo.piyakbank.core.TestBank.Companion.MINUTE
import org.junit.Assert.*
import org.junit.Test

class WorkActionsTest {
    private val instance = "bank-1"
    private fun shown(bank: TestBank) = WorkActions.shown(instance, bank.state)
    private fun act(bank: TestBank, action: WatchAction, shown: WorkActions.Shown = shown(bank), onboarded: Boolean = true): WorkActions.Outcome =
        WorkActions.apply(bank.state, instance, onboarded, 10_320, action, shown, bank.now()).also { bank.state = it.data }
    private fun refused(message: String, action: () -> Unit) {
        try { action(); fail("Expected: $message") } catch (error: IllegalStateException) { assertEquals(message, error.message) }
        catch (error: IllegalArgumentException) { assertEquals(message, error.message) }
    }

    @Test fun aWholeShiftFromOutsideTheApp() {
        val bank = TestBank()
        assertEquals("근무를 시작했어요. 시급 10,320원으로 계산해요.", act(bank, WatchAction.START).message)
        assertTrue(bank.state.active!!.tracking.working)
        bank.advance(HOUR)
        assertEquals("잠깐 쉬어요. 휴식 시간은 무급으로 계산해요.", act(bank, WatchAction.PAUSE).message)
        assertFalse(bank.state.active!!.tracking.working)
        bank.advance(30 * MINUTE)
        assertEquals("다시 일을 시작했어요.", act(bank, WatchAction.RESUME).message)
        bank.advance(HOUR)
        // 2시간 일하고 30분 쉬었다: 포인트는 유급 시간만, 6초에 1P.
        assertEquals("근무를 저장하고 1,200 P를 적립했어요.", act(bank, WatchAction.FINISH).message)
        assertNull(bank.state.active)
        assertEquals(1, bank.state.records.size)
        assertEquals(1_200L, bank.balance)
        assertEquals(20_640L, EarningsCalculator.total(bank.state.records.single().segments, bank.now().wallMillis))
    }

    @Test fun aShiftTooShortForAPointIsStillSaved() {
        val bank = TestBank()
        act(bank, WatchAction.START)
        bank.advance(2_000)
        assertEquals("근무를 저장했어요.", act(bank, WatchAction.FINISH).message)
        assertEquals(0L, bank.balance)
        assertEquals(1, bank.state.records.size)
    }

    @Test fun aButtonDrawnForAnotherStateChangesNothing() {
        val bank = TestBank()
        val beforeStart = shown(bank)
        act(bank, WatchAction.START)
        val working = shown(bank)
        assertNotEquals(beforeStart, working)
        // 이미 시작한 뒤에 예전 '근무 시작'을 눌러도 두 번째 근무가 생기지 않는다.
        val state = bank.state
        refused(WorkActions.changed) { act(bank, WatchAction.START, beforeStart) }
        assertSame(state, bank.state)

        bank.advance(HOUR)
        act(bank, WatchAction.PAUSE)
        // 쉬기 전에 그린 '근무 마치기'와 '잠깐 쉬기'는 쉬는 중인 근무에 적용되지 않는다.
        refused(WorkActions.changed) { act(bank, WatchAction.FINISH, working) }
        refused(WorkActions.changed) { act(bank, WatchAction.PAUSE, working) }
        assertNotNull(bank.state.active)

        // 시계에서 근무를 끝내고 새로 시작했다면, 지난 근무의 버튼은 새 근무를 끝내지 못한다.
        val paused = shown(bank)
        bank.finish(); bank.advance(MINUTE); bank.start()
        refused(WorkActions.changed) { act(bank, WatchAction.FINISH, paused) }
        refused(WorkActions.changed) { act(bank, WatchAction.RESUME, paused) }
        assertNotNull(bank.state.active)
        assertEquals(1, bank.state.records.size)

        // 다른 저장소(초기화 뒤)의 버튼도 마찬가지다.
        val other = WorkActions.shown("bank-2", bank.state)
        refused(WorkActions.changed) { act(bank, WatchAction.FINISH, other) }
    }

    @Test fun theShownStateMustAllowTheAction() {
        val bank = TestBank()
        // 처음 설정을 마치기 전에는 아무것도 시작하지 않는다.
        refused(WorkActions.onboarding) { act(bank, WatchAction.START, onboarded = false) }
        assertNull(bank.state.active)
        // 지금 상태에 맞지 않는 동작은 거절한다.
        refused("현재 근무 상태에서 실행할 수 없어요. 새로고침해 주세요.") { act(bank, WatchAction.FINISH) }
        act(bank, WatchAction.START)
        refused("현재 근무 상태에서 실행할 수 없어요. 새로고침해 주세요.") { act(bank, WatchAction.RESUME) }
        assertTrue(bank.state.active!!.tracking.working)
        assertEquals(listOf("근무 시작", "잠깐 쉬기", "다시 일하기", "근무 마치기"), WatchAction.entries.map(WorkActions::label))
    }
}
