package com.minseo.piyakbank.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class MilestonesTest {
    private val zone: ZoneId = ZoneOffset.UTC
    private val hour = 3_600_000L
    private fun utc(text: String) = Instant.parse(text).toEpochMilli()
    private fun shift(start: String, millis: Long) = listOf(Segment(utc(start), utc(start) + millis, 10_000))

    @Test fun streaksCountConsecutiveLocalDays() {
        val days = listOf(1, 2, 3, 5, 6).map { LocalDate.of(2026, 12, it) }.toSet()
        assertEquals(3 to 2, WorkStats.streaks(days, LocalDate.of(2026, 12, 6)))
        // 오늘 아직 근무하지 않았어도 어제까지 이어지면 유지
        assertEquals(2, WorkStats.streaks(days, LocalDate.of(2026, 12, 7)).second)
        assertEquals(0, WorkStats.streaks(days, LocalDate.of(2026, 12, 8)).second)
        assertEquals(0 to 0, WorkStats.streaks(emptySet(), LocalDate.of(2026, 12, 8)))
    }

    @Test fun workStatsSplitsMidnightAndIgnoresMisclicks() {
        val records = listOf(shift("2026-12-01T22:00:00Z", 4 * hour),   // 1일·2일
            shift("2026-11-28T10:00:00Z", 30_000))                      // 30초: 근무일로 세지 않음(지난주)
        val active = listOf(Segment(utc("2026-12-03T09:00:00Z"), null, 10_000))
        val stats = WorkStats.make(records, active, utc("2026-12-03T12:00:00Z"), zone = zone)
        assertEquals(2, stats.completedShifts)
        assertEquals(4 * hour + 30_000 + 3 * hour, stats.paidMillis)
        assertEquals(3, stats.longestStreak)
        assertEquals(3, stats.currentStreak)
        assertEquals(7 * hour, stats.bestWeekMillis)
        // 휴식(0원) 구간은 시간에도 근무일에도 들어가지 않는다.
        val paused = listOf(Segment(utc("2026-12-05T09:00:00Z"), utc("2026-12-05T12:00:00Z"), 0))
        assertEquals(0L, WorkStats.make(listOf(paused), null, utc("2026-12-06T00:00:00Z"), zone = zone).paidMillis)
    }

    @Test fun milestonesGiveBadgesWithoutPoints() {
        var stats = WorkStats()
        assertTrue(Milestone.entries.none { it.isDone(stats) })
        assertEquals(Milestone.firstShift, Milestone.next(stats))
        stats = stats.copy(completedShifts = 1, paidMillis = 9 * hour, catalogItems = 81, ownedItems = 4)
        assertTrue(Milestone.firstShift.isDone(stats))
        assertEquals(9 to 10, Milestone.hours10.progress(stats))
        assertEquals(41, Milestone.collectHalf.progress(stats).second)
        assertEquals(Milestone.hours10, Milestone.next(stats))
        stats = stats.copy(earnedPoints = RewardPolicy.pointsPerLevel * 4)
        assertEquals(5, stats.level)
        assertTrue(Milestone.level5.isDone(stats))
        assertEquals(13, Milestone.entries.size)
        assertTrue(Milestone.entries.all { it.title.isNotEmpty() && it.detail.isNotEmpty() })
    }

    @Test fun newBadgesAreCelebratedOnceAndAgainAfterBeingLost() {
        var stats = WorkStats(completedShifts = 1, catalogItems = 81)
        // The first check after an update only remembers badges already earned.
        val first = Milestone.newlyEarned(stats, null)
        assertTrue(first.first.isEmpty())
        assertEquals(setOf("firstShift"), first.second)
        // Nothing new: nothing to celebrate.
        assertTrue(Milestone.newlyEarned(stats, first.second).first.isEmpty())
        // Two badges in one stop are both celebrated, in definition order.
        stats = stats.copy(paidMillis = 10 * hour, earnedPoints = RewardPolicy.pointsPerLevel * 4)
        val second = Milestone.newlyEarned(stats, first.second)
        assertEquals(listOf(Milestone.hours10, Milestone.level5), second.first)
        assertEquals(setOf("firstShift", "hours10", "level5"), second.second)
        // Deleting records drops a badge from the list, so earning it again is celebrated again.
        stats = stats.copy(paidMillis = 2 * hour)
        val lost = Milestone.newlyEarned(stats, second.second)
        assertTrue(lost.first.isEmpty())
        assertFalse("hours10" in lost.second)
        stats = stats.copy(paidMillis = 11 * hour)
        assertEquals(listOf(Milestone.hours10), Milestone.newlyEarned(stats, lost.second).first)
    }

    @Test fun theBankFillsLevelAndCollectionFromItsOwnLedger() {
        val bank = TestBank(4_800)
        bank.state = DomainEngine.buySnack(bank.state, "bungeoppang", bank.now())
        val stats = WorkStats.of(bank.state, bank.now().wallMillis, zone = zone)
        // Spending never lowers the level; snacks are not items.
        assertEquals(4_800L, stats.earnedPoints)
        assertEquals(2, stats.level)
        assertEquals(4, stats.ownedItems)
        assertEquals(97, stats.catalogItems)
        assertEquals(1, stats.completedShifts)
        assertEquals(8 * hour, stats.paidMillis)
        assertTrue(Milestone.firstShift.isDone(stats) && !Milestone.hours10.isDone(stats))
    }
}
