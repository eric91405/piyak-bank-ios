package com.minseo.piyakbank.platform

import com.minseo.piyakbank.core.*
import org.junit.Assert.*
import org.junit.Test

class SettingsPolicyTest {
    private val now = ClockSample(1_790_000_000_000, 100_000, "boot")
    private fun initial() = PersistentState(DomainEngine.fresh(now), UserSettings(onboarded = true), instanceId = "bank")

    @Test fun independentDelayedSettingsIntentsPreserveAlreadyCommittedFields() {
        val original = initial()
        val changedWage = SettingsPolicy.wage(original, 25_000)
        val changedMotion = SettingsPolicy.animation(changedWage, false)
        val changedNotifications = SettingsPolicy.notifications(changedMotion, true)
        val result = SettingsPolicy.reminderMinutes(changedNotifications, 30)
        assertEquals(UserSettings(25_000, true, true, 30, false), result.settings)
        assertEquals(original.data, result.data)
        assertEquals(original.instanceId, result.instanceId)
    }

    @Test fun wageIntentRechecksWorkingAndPausedSessionAfterOtherDeviceStarts() {
        val original = initial()
        val running = original.copy(data = DomainEngine.start(original.data, original.settings.wage, now, "work"))
        val paused = running.copy(data = DomainEngine.pause(running.data, now))
        for (state in listOf(running, paused)) {
            try { SettingsPolicy.wage(state, 25_000); fail("Active session must reject wage changes") }
            catch (_: IllegalArgumentException) { /* expected */ }
            assertEquals(10_000, state.settings.wage)
        }
    }

    @Test fun nonWagePreferencesRemainUsableDuringWork() {
        val original = initial()
        val running = original.copy(data = DomainEngine.start(original.data, original.settings.wage, now, "work"))
        val modified = SettingsPolicy.notifications(SettingsPolicy.animation(SettingsPolicy.reminderMinutes(running, 120), false), true)
        assertEquals(running.data, modified.data)
        assertEquals(UserSettings(10_000, true, true, 120, false), modified.settings)
    }

    private fun rejects(block: () -> Unit) {
        try { block(); fail("Expected the intent to be refused") } catch (_: IllegalArgumentException) { /* expected */ }
    }
    /** Eight paid hours: 4,800 points, a day's most. */
    private fun worked(state: PersistentState): PersistentState {
        val end = now.copy(wallMillis = now.wallMillis + 28_800_000, elapsedMillis = now.elapsedMillis + 28_800_000)
        return state.copy(data = DomainEngine.finish(DomainEngine.start(state.data, 10_000, now, "work"), end))
    }

    @Test fun goingToAPlaceNeedsItOpenInTheLatestLedger() {
        val original = initial()
        assertEquals("street", SettingsPolicy.place(original, "street").settings.place)
        rejects { SettingsPolicy.place(original, "bedroom") }
        rejects { SettingsPolicy.place(original, "moon") }
        val paid = worked(original).let { it.copy(data = DomainEngine.unlockPlace(it.data, "bedroom", now)) }
        val moved = SettingsPolicy.place(paid, "bedroom")
        assertEquals("bedroom", moved.settings.place)
        assertEquals(paid.data, moved.data)
        // The place the chick is in is a setting; the ledger alone says what is open.
        assertEquals(paid.settings.copy(place = "bedroom"), moved.settings)
    }

    @Test fun aRoomsLayoutChangesAloneAndUnknownLayoutsAreRefused() {
        val window = SettingsPolicy.layout(initial(), "room", "window")
        val both = SettingsPolicy.layout(window, "bedroom", "center")
        assertEquals("window", Rooms.layout("room", both.settings.layouts).id)
        assertEquals("center", Rooms.layout("bedroom", both.settings.layouts).id)
        assertEquals("hatch", Rooms.layout("attic", both.settings.layouts).id)
        val back = SettingsPolicy.layout(both, "room", "corner")
        assertEquals("center", Rooms.layout("bedroom", back.settings.layouts).id)
        rejects { SettingsPolicy.layout(both, "room", "center!") }
        rejects { SettingsPolicy.layout(both, "street", "corner") }
        rejects { SettingsPolicy.layout(both, "attic", "window") }
        assertEquals(both.settings.copy(layouts = back.settings.layouts), back.settings)
    }

    @Test fun eachPaySettingIsItsOwnIntentAndInvalidValuesChangeNothing() {
        val original = initial()
        var state = SettingsPolicy.payday(original, 25)
        state = SettingsPolicy.goal(state, 2_000_000)
        state = SettingsPolicy.allowance(state, false)
        state = SettingsPolicy.firstWeekday(state, 1)
        state = SettingsPolicy.periodStart(state, 16)
        assertEquals(PaySettings(false, 1, 25, 16, 2_000_000), state.settings.pay)
        assertEquals(original.settings.copy(pay = state.settings.pay), state.settings)
        rejects { SettingsPolicy.payday(state, 32) }
        rejects { SettingsPolicy.periodStart(state, 29) }
        rejects { SettingsPolicy.firstWeekday(state, 0) }
        rejects { SettingsPolicy.goal(state, -1) }
        rejects { SettingsPolicy.goal(state, PaySettings.MAXIMUM_GOAL + 1) }
        assertEquals(PaySettings(false, 1, 25, 16, 2_000_000), state.settings.pay)
    }

    @Test fun paySettingsNeverTouchPointsOrRecords() {
        val earned = worked(initial())
        val changed = SettingsPolicy.goal(SettingsPolicy.payday(earned, 10), 500_000)
        assertEquals(earned.data, changed.data)
        assertTrue(DomainEngine.balance(earned.data) > 0)
        assertEquals(DomainEngine.balance(earned.data), DomainEngine.balance(changed.data))
    }

    @Test fun seenBadgesOnlyGrowAndIgnoreUnknownNames() {
        val first = SettingsPolicy.badgesSeen(initial(), emptySet())
        assertEquals(emptyList<String>(), first.settings.seenBadges)
        val one = SettingsPolicy.badgesSeen(first, setOf(Milestone.entries[1].name, "notABadge"))
        val two = SettingsPolicy.badgesSeen(one, setOf(Milestone.entries[0].name))
        assertEquals(listOf(Milestone.entries[0].name, Milestone.entries[1].name), two.settings.seenBadges)
        assertEquals(two.settings.seenBadges, SettingsPolicy.badgesSeen(two, emptySet()).settings.seenBadges)
    }

    @Test fun invalidWageOrReminderCannotAlterExistingState() {
        val original = initial()
        for (value in listOf(0, 1_000_001)) {
            try { SettingsPolicy.wage(original, value); fail("Invalid wage accepted") }
            catch (_: IllegalArgumentException) { /* expected */ }
        }
        try { SettingsPolicy.reminderMinutes(original, 1); fail("Invalid interval accepted") }
        catch (_: IllegalArgumentException) { /* expected */ }
        assertEquals(UserSettings(onboarded = true), original.settings)
    }
}
