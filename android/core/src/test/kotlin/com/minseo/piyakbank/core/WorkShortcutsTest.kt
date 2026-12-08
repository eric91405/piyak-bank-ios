package com.minseo.piyakbank.core

import com.minseo.piyakbank.core.TestBank.Companion.MINUTE
import org.junit.Assert.*
import org.junit.Test

class WorkShortcutsTest {
    @Test fun theWidgetOffersTheNextStepButNeverFinishing() {
        val bank = TestBank()
        assertNull(WorkShortcuts.widgetAction(bank.state, onboarded = false))
        assertEquals(WatchAction.START, WorkShortcuts.widgetAction(bank.state, onboarded = true))
        bank.start()
        assertEquals(WatchAction.PAUSE, WorkShortcuts.widgetAction(bank.state, onboarded = true))
        bank.advance(MINUTE); bank.pause()
        assertEquals(WatchAction.RESUME, WorkShortcuts.widgetAction(bank.state, onboarded = true))
    }

    @Test fun theTileTurnsWorkOnAndOff() {
        val bank = TestBank()
        val setup = WorkShortcuts.tile(bank.state, onboarded = false)
        assertFalse(setup.available); assertFalse(setup.on); assertNull(setup.action)
        assertEquals("앱에서 먼저 설정해요", setup.status)
        assertEquals(WorkShortcuts.Tile(false, "쉬는 날", WatchAction.START), WorkShortcuts.tile(bank.state, onboarded = true))
        bank.start()
        assertEquals(WorkShortcuts.Tile(true, "근무 중", WatchAction.FINISH), WorkShortcuts.tile(bank.state, onboarded = true))
        bank.advance(MINUTE); bank.pause()
        // 쉬는 중에도 켜져 있고, 끄면 근무를 마친다.
        assertEquals(WorkShortcuts.Tile(true, "쉬는 중", WatchAction.FINISH), WorkShortcuts.tile(bank.state, onboarded = true))
        assertTrue(WorkShortcuts.tile(bank.state, onboarded = true).available)
    }
}
