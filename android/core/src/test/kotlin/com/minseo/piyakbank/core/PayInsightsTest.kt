package com.minseo.piyakbank.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class PayInsightsTest {
    private val zone: ZoneId = ZoneOffset.UTC
    private val hour = 3_600_000L
    private fun utc(text: String) = Instant.parse(text).toEpochMilli()
    private fun record(id: String, start: String, millis: Long, wage: Int = 10_000) =
        WorkRecord(id, listOf(Segment(utc(start), utc(start) + millis, wage)))
    private fun running(start: String, wage: Int = 10_000): ActiveSession {
        val anchor = ClockAnchor(utc(start), 1_000, "boot")
        return ActiveSession("live", listOf(Segment(utc(start), null, wage)), RewardTracking(emptyList(), anchor, true), anchor)
    }

    @Test fun cardsCountFinishedAndRunningWork() {
        // 2026-12-07은 월요일. 월요일 6시간 + 화요일 진행 중 3시간.
        val state = AppState(records = listOf(record("a", "2026-12-07T09:00:00Z", 6 * hour)), active = running("2026-12-08T09:00:00Z"))
        val now = utc("2026-12-08T12:00:00Z")
        val insights = PayInsights.of(state, PaySettings(payday = 10, periodStart = 1, goal = 180_000), now, zone)
        assertEquals(9 * hour, insights.week.paidMillis)
        assertEquals(90_000L, insights.week.earnings)
        assertFalse(insights.week.qualifies)
        assertEquals(0.6f, insights.thresholdRatio, 0.0001f)
        assertEquals(9f / 40f, insights.fullWeekRatio, 0.0001f)
        assertEquals(LocalDate.of(2026, 12, 10), insights.payday)
        assertEquals(2L, insights.daysUntilPayday)
        assertEquals(LocalDate.of(2026, 12, 1), insights.current.range.start)
        assertEquals(LocalDate.of(2026, 12, 31), insights.current.range.lastDay)
        assertEquals(LocalDate.of(2026, 11, 1), insights.previous.range.start)
        assertEquals(LocalDate.of(2026, 11, 30), insights.previous.range.lastDay)
        assertEquals(90_000L, insights.current.earnings)
        assertEquals(0L, insights.previous.earnings)
        assertEquals(0.5f, insights.goalRatio, 0.0001f)
        assertEquals(50, insights.goalPercent)
        assertFalse(insights.goalReached)
        assertEquals("근무 9시간 · 예상 90,000원", PayText.week(insights))
        assertEquals("주휴수당 조건(주 15시간)까지 6시간 남았어요", PayText.threshold(insights))
        assertEquals("이번 기간 목표 180,000원 · 50%", PayText.goal(insights))
        assertEquals("90,000원 · 쌓이는 중", PayText.period(insights.current, running = true))
        assertEquals("0원", PayText.period(insights.previous, running = false))
    }

    @Test fun periodsFollowTheSettlementStartDay() {
        // 정산 시작일 25일: 11월 25일~12월 24일이 이번 기간, 10월 25일~11월 24일이 지난 기간.
        val state = AppState(records = listOf(
            record("a", "2026-11-20T09:00:00Z", 5 * hour), record("b", "2026-11-26T09:00:00Z", 4 * hour), record("c", "2026-12-07T09:00:00Z", 16 * hour, 12_000),
        ))
        val insights = PayInsights.of(state, PaySettings(payday = 31, periodStart = 25, goal = 100_000), utc("2026-12-08T12:00:00Z"), zone)
        assertEquals(LocalDate.of(2026, 11, 25), insights.current.range.start)
        assertEquals(LocalDate.of(2026, 12, 24), insights.current.range.lastDay)
        assertEquals(LocalDate.of(2026, 10, 25), insights.previous.range.start)
        assertEquals(50_000L, insights.previous.earnings)
        assertEquals(40_000L + 192_000L, insights.current.earnings)
        // 말일(31)은 12월 31일.
        assertEquals(LocalDate.of(2026, 12, 31), insights.payday)
        assertEquals(23L, insights.daysUntilPayday)
        assertTrue(insights.goalReached)
        assertEquals(1f, insights.goalRatio, 0f)
        assertEquals(232, insights.goalPercent)
        assertEquals("이번 기간 목표 100,000원 달성 · 232%", PayText.goal(insights))
        // 한 주 16시간이면 주휴수당 예상: 16/40 × 8시간 × 12,000원.
        assertTrue(insights.week.qualifies)
        assertEquals(38_400L, insights.week.allowance)
        assertEquals(1f, insights.thresholdRatio, 0f)
    }

    @Test fun nothingSetLeavesThePaydayOut() {
        val insights = PayInsights.of(AppState(), PaySettings(), utc("2026-12-08T12:00:00Z"), zone)
        assertNull(insights.payday)
        assertNull(insights.daysUntilPayday)
        assertFalse(insights.hasGoal)
        assertEquals(0f, insights.goalRatio, 0f)
        assertEquals(0, insights.goalPercent)
        assertEquals(0L, insights.week.paidMillis)
        assertEquals("근무 0분 · 예상 0원", PayText.week(insights))
    }

    @Test fun storedValuesOutOfRangeFallBackToDefaults() {
        val insights = PayInsights.of(AppState(), PaySettings(firstWeekday = 12, payday = 40, periodStart = 31, goal = -5), utc("2026-12-08T12:00:00Z"), zone)
        assertEquals(PaySettings(), insights.settings)
        assertEquals(LocalDate.of(2026, 12, 7), insights.week.range.start)
        assertNull(insights.payday)
    }

    @Test fun goalPercentStopsAtNineHundredNinetyNine() {
        val state = AppState(records = listOf(record("a", "2026-12-07T00:00:00Z", 20 * hour, 1_000_000)))
        val insights = PayInsights.of(state, PaySettings(goal = 1), utc("2026-12-08T12:00:00Z"), zone)
        assertEquals(999, insights.goalPercent)
        assertTrue(insights.goalReached)
        assertEquals(1f, insights.goalRatio, 0f)
    }

    @Test fun texts() {
        assertEquals("0분", PayText.hours(0))
        assertEquals("1분 미만", PayText.hours(1_000))
        assertEquals("1분 미만", PayText.hours(59_999))
        assertEquals("1분", PayText.hours(60_000))
        assertEquals("59분", PayText.hours(hour - 1))
        assertEquals("1시간", PayText.hours(hour))
        assertEquals("14시간 59분", PayText.hours(15 * hour - 1))
        assertEquals("0분", PayText.hours(-5))
        assertEquals("오늘이 월급날", PayText.dDay(0))
        assertEquals("D-3", PayText.dDay(3))
        assertEquals("12월 10일 (목)", PayText.day(LocalDate.of(2026, 12, 10)))
        assertEquals("11월 30일 ~ 12월 6일", PayText.range(PayEstimates.DayRange(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 7))))
        assertEquals("일요일", PayText.weekday(1))
        assertEquals("토요일", PayText.weekday(7))
        assertEquals("월요일", PayText.weekday(0))
        assertEquals("정하지 않음", PayText.payday(0))
        assertEquals("매달 10일", PayText.payday(10))
        assertEquals("매달 말일", PayText.payday(31))
        assertEquals("매달 28일", PayText.periodStart(40))
        assertEquals("1,234,567원", PayText.won(1_234_567))
    }

    @Test fun goalInputKeepsDigitsWithinTheLimit() {
        assertEquals(0, PayText.goalInput(""))
        assertEquals(0, PayText.goalInput("000"))
        assertEquals(1_500_000, PayText.goalInput("1,500,000원"))
        assertEquals(PaySettings.MAXIMUM_GOAL, PayText.goalInput("100000001"))
        assertEquals(PaySettings.MAXIMUM_GOAL, PayText.goalInput("99999999999999999999999"))
        assertEquals(42, PayText.goalInput("0042"))
    }
}
