package com.minseo.piyakbank.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class PayEstimatesTest {
    private val zone: ZoneId = ZoneOffset.UTC
    private val hour = 3_600_000L
    private fun utc(text: String) = Instant.parse(text).toEpochMilli()
    private fun shift(start: String, millis: Long, wage: Int = 10_000) = listOf(Segment(utc(start), utc(start) + millis, wage))

    @Test fun weeklyAllowanceFollowsHoursOverForty() {
        // 20시간: 20/40 × 8시간 × 10,000원
        assertEquals(40_000L, PayEstimates.weeklyAllowance(200_000, 20 * hour))
        // 40시간: 8시간 × 10,030원
        assertEquals(80_240L, PayEstimates.weeklyAllowance(401_200, 40 * hour))
        // 40시간을 넘어도 주휴시간은 8시간
        assertEquals(80_000L, PayEstimates.weeklyAllowance(500_000, 50 * hour))
        // 시급이 섞이면 평균 시급(11,000원) × 4시간
        assertEquals(44_000L, PayEstimates.weeklyAllowance(220_000, 20 * hour))
    }

    @Test fun weeklyAllowanceNeedsFifteenHours() {
        assertEquals(0L, PayEstimates.weeklyAllowance(149_000, 15 * hour - 1))
        assertEquals(30_000L, PayEstimates.weeklyAllowance(150_000, 15 * hour))
        assertEquals(0L, PayEstimates.weeklyAllowance(0, 20 * hour))
    }

    @Test fun weekClipsShiftsAcrossTheWeekBoundary() {
        // 2026-11-29은 일요일, 30일은 월요일. 월요일 시작 주에는 자정 이후 2시간만 들어간다.
        val records = listOf(shift("2026-11-29T22:00:00Z", 4 * hour), shift("2026-12-01T09:00:00Z", 6 * hour))
        val week = PayEstimates.week(utc("2026-12-02T12:00:00Z"), records, 2, utc("2026-12-03T00:00:00Z"), zone)
        assertEquals(LocalDate.of(2026, 11, 30), week.range.start)
        assertEquals(LocalDate.of(2026, 12, 6), week.range.lastDay)
        assertEquals(8 * hour, week.paidMillis)
        assertEquals(80_000L, week.earnings)
        assertFalse(week.qualifies)
        assertEquals(7 * hour, week.remainingToThresholdMillis)
        assertEquals(0L, week.allowance)
        // 일요일 시작 주로 바꾸면 일요일 밤 근무 전체가 같은 주에 들어간다.
        assertEquals(10 * hour, PayEstimates.week(utc("2026-12-02T12:00:00Z"), records, 1, utc("2026-12-03T00:00:00Z"), zone).paidMillis)
        // 범위를 벗어난 요일 설정은 월요일로 본다.
        assertEquals(week.range, PayEstimates.weekRange(utc("2026-12-02T12:00:00Z"), 9, zone))
        // 한 주의 시작 요일 자체는 그 주에 들어간다.
        for (first in 1..7) for (day in 1..14) {
            val date = utc("2026-12-%02dT12:00:00Z".format(day))
            val range = PayEstimates.weekRange(date, first, zone)
            assertTrue(range.contains(LocalDate.of(2026, 12, day)))
            assertEquals(first, range.start.dayOfWeek.value % 7 + 1)
        }
    }

    @Test fun weekCountsRunningShiftUntilNow() {
        val running = listOf(Segment(utc("2026-12-01T09:00:00Z"), null, 12_000))
        val paused = listOf(Segment(utc("2026-12-02T09:00:00Z"), utc("2026-12-02T10:00:00Z"), 12_000),
            Segment(utc("2026-12-02T10:00:00Z"), null, 0))
        val week = PayEstimates.week(utc("2026-12-02T12:00:00Z"), listOf(running, paused), 2, utc("2026-12-02T19:00:00Z"), zone)
        // 진행 중 근무 34시간 + 쉬는 중인 기록의 유급 1시간
        assertEquals(35 * hour, week.paidMillis)
        assertEquals(420_000L, week.earnings)
        assertEquals(84_000L, week.allowance)
    }

    @Test fun payPeriodStartsOnChosenDay() {
        val first = PayEstimates.periodRange(utc("2026-12-03T10:00:00Z"), 1, zone)
        assertEquals(LocalDate.of(2026, 12, 1), first.start)
        assertEquals(LocalDate.of(2027, 1, 1), first.endExclusive)
        val mid = PayEstimates.periodRange(utc("2026-12-03T10:00:00Z"), 25, zone)
        assertEquals(LocalDate.of(2026, 11, 25), mid.start)
        assertEquals(LocalDate.of(2026, 12, 25), mid.endExclusive)
        assertEquals(LocalDate.of(2026, 12, 25), PayEstimates.periodRange(utc("2026-12-25T00:00:00Z"), 25, zone).start)
        // 1~28을 벗어난 시작일은 가장 가까운 값으로 맞춘다.
        assertEquals(LocalDate.of(2026, 11, 28), PayEstimates.periodRange(utc("2026-12-03T10:00:00Z"), 31, zone).start)
    }

    @Test fun paydayClampsToMonthEnd() {
        val date = utc("2026-12-03T10:00:00Z")
        val tenth = PayEstimates.nextPayday(date, 10, zone)!!
        assertEquals(LocalDate.of(2026, 12, 10), tenth)
        assertEquals(7L, PayEstimates.daysUntil(tenth, date, zone))
        assertEquals(LocalDate.of(2026, 12, 10), PayEstimates.nextPayday(utc("2026-12-10T23:00:00Z"), 10, zone))
        assertEquals(LocalDate.of(2027, 1, 10), PayEstimates.nextPayday(utc("2026-12-11T00:00:00Z"), 10, zone))
        assertEquals(LocalDate.of(2026, 11, 30), PayEstimates.nextPayday(utc("2026-11-15T00:00:00Z"), 31, zone))
        assertEquals(LocalDate.of(2027, 2, 28), PayEstimates.nextPayday(utc("2027-02-01T00:00:00Z"), 30, zone))
        // 1월 31일에 30일 월급날을 찾으면 2월은 28일로 당긴다.
        assertEquals(LocalDate.of(2027, 2, 28), PayEstimates.nextPayday(utc("2027-01-31T12:00:00Z"), 30, zone))
        assertNull(PayEstimates.nextPayday(date, 0, zone))
        assertNull(PayEstimates.nextPayday(date, 32, zone))
    }

    @Test fun periodEarningsMatchDailyAllocation() {
        // 11월 30일 23시~12월 1일 1시 근무는 기간 경계에서 날짜별 배분대로 나뉜다.
        val records = listOf(shift("2026-11-30T23:00:00Z", 2 * hour, 10_001))
        val now = utc("2026-12-03T00:00:00Z")
        val november = PayEstimates.period(PayEstimates.DayRange(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1)), records, now, zone)
        val december = PayEstimates.period(PayEstimates.DayRange(LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 1)), records, now, zone)
        assertEquals(EarningsCalculator.total(records[0], now), november.earnings + december.earnings)
        assertEquals(10_001L, november.earnings)
    }

    @Test fun estimatesUseTheDeviceCalendarNotTheRewardCalendar() {
        // 한국 시간 12월 1일 00:30~01:30 근무는 UTC 달력에서는 11월 30일이다.
        val records = listOf(shift("2026-11-30T15:30:00Z", hour))
        val now = utc("2026-12-03T00:00:00Z")
        val december = PayEstimates.DayRange(LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 1))
        assertEquals(0L, PayEstimates.period(december, records, now, zone).earnings)
        assertEquals(10_000L, PayEstimates.period(december, records, now, ZoneId.of("Asia/Seoul")).earnings)
    }

    @Test fun paySettingsRejectOutOfRangeValues() {
        assertTrue(PaySettings().isValid)
        assertEquals(PaySettings(), PaySettings().sanitized())
        val broken = PaySettings(allowanceEnabled = false, firstWeekday = 9, payday = 40, periodStart = 31, goal = -5)
        assertFalse(broken.isValid)
        assertEquals(PaySettings(allowanceEnabled = false), broken.sanitized())
        assertFalse(PaySettings(goal = PaySettings.MAXIMUM_GOAL + 1).isValid)
        assertTrue(PaySettings(firstWeekday = 1, payday = 31, periodStart = 28, goal = PaySettings.MAXIMUM_GOAL).isValid)
    }

    @Test fun theDefaultWageIsThatYearsMinimumWageInKorea() {
        assertEquals(10_320, EarningsCalculator.defaultWage(utc("2026-06-01T00:00:00Z")))
        assertEquals(10_030, EarningsCalculator.defaultWage(utc("2025-06-01T00:00:00Z")))
        // 한국 시간으로 해가 바뀌는 순간(UTC 12월 31일 15시)부터 새 최저임금이다.
        assertEquals(10_320, EarningsCalculator.defaultWage(utc("2026-12-31T14:59:59Z")))
        assertEquals(10_700, EarningsCalculator.defaultWage(utc("2026-12-31T15:00:00Z")))
        // 표 밖의 해는 가장 가까운 해의 값을 쓴다.
        assertEquals(10_700, EarningsCalculator.defaultWage(utc("2031-01-01T00:00:00Z")))
        assertEquals(10_030, EarningsCalculator.defaultWage(utc("2020-01-01T00:00:00Z")))
        assertTrue(EarningsCalculator.minimumWages.values.all { it in 1..EarningsCalculator.maximumWage })
    }
}
