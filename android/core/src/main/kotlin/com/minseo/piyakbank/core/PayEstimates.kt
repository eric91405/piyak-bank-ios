package com.minseo.piyakbank.core

import java.math.BigInteger
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * 주휴수당·월급날 예상. 모두 세전 참고치이며 실제 급여나 법적 판단을 대신하지 않는다.
 * 예상 수익(`EarningsCalculator`)과 같은 기기 현지 달력을 쓰고, 포인트(KST 고정)와 섞지 않는다.
 */
object PayEstimates {
    private const val HOUR = 3_600_000L
    /** 1주 소정근로시간 15시간 이상이면 주휴수당 대상이 될 수 있다. */
    const val weeklyAllowanceThresholdMillis = 15 * HOUR
    /** 주 40시간 이상이면 주휴시간은 8시간에서 더 늘지 않는다. */
    const val fullTimeWeekMillis = 40 * HOUR
    /** 1 일요일 … 7 토요일. 기본은 월요일. */
    const val defaultFirstWeekday = 2

    /** Local days, the end exclusive. Both ends are local midnights. */
    data class DayRange(val start: LocalDate, val endExclusive: LocalDate) {
        fun contains(day: LocalDate): Boolean = day >= start && day < endExclusive
        fun startMillis(zone: ZoneId): Long = start.atStartOfDay(zone).toInstant().toEpochMilli()
        fun endMillis(zone: ZoneId): Long = endExclusive.atStartOfDay(zone).toInstant().toEpochMilli()
        /** The last day shown to people: the day before the exclusive end. */
        val lastDay: LocalDate get() = endExclusive.minusDays(1)
    }

    data class WeekSummary(val range: DayRange, val paidMillis: Long, val earnings: Long,
                           /** 15시간 미만이면 0. */ val allowance: Long) {
        val qualifies: Boolean get() = paidMillis >= weeklyAllowanceThresholdMillis
        val remainingToThresholdMillis: Long get() = maxOf(0L, weeklyAllowanceThresholdMillis - paidMillis)
    }

    data class PeriodSummary(val range: DayRange, val earnings: Long)

    private fun day(millis: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    fun weekRange(dateMillis: Long, firstWeekday: Int, zone: ZoneId): DayRange {
        val first = if (firstWeekday in 1..7) firstWeekday else defaultFirstWeekday
        val today = day(dateMillis, zone)
        // java.time: Monday 1 … Sunday 7. Settings: Sunday 1 … Saturday 7.
        val weekday = today.dayOfWeek.value % 7 + 1
        val start = today.minusDays(((weekday - first + 7) % 7).toLong())
        return DayRange(start, start.plusDays(7))
    }

    /** 정산 시작일(1~28)부터 다음 달 같은 날 전까지. */
    fun periodRange(dateMillis: Long, startDay: Int, zone: ZoneId): DayRange {
        val today = day(dateMillis, zone)
        val thisMonth = today.withDayOfMonth(startDay.coerceIn(1, 28))
        val start = if (today >= thisMonth) thisMonth else thisMonth.minusMonths(1)
        return DayRange(start, start.plusMonths(1))
    }

    /** 이번 달 또는 다음 달의 월급날. 없는 날짜(31일 등)는 그달 말일로 당긴다. */
    fun nextPayday(dateMillis: Long, payday: Int, zone: ZoneId): LocalDate? {
        if (payday !in 1..31) return null
        val today = day(dateMillis, zone)
        for (offset in 0L..1L) {
            val month = today.withDayOfMonth(1).plusMonths(offset)
            val candidate = month.withDayOfMonth(minOf(payday, month.lengthOfMonth()))
            if (candidate >= today) return candidate
        }
        return null
    }

    fun daysUntil(day: LocalDate, fromMillis: Long, zone: ZoneId): Long = ChronoUnit.DAYS.between(day(fromMillis, zone), day)

    /** 구간 안의 유급(시급 > 0) 근무 시간. 진행 중인 구간은 `nowMillis`까지 센다. */
    fun paidMillis(segments: List<Segment>, range: DayRange, nowMillis: Long, zone: ZoneId): Long {
        val from = range.startMillis(zone)
        val to = range.endMillis(zone)
        return segments.fold(0L) { sum, segment ->
            if (segment.hourlyWage <= 0) sum else {
                val start = maxOf(segment.startMillis, from)
                val end = minOf(segment.endMillis ?: nowMillis, nowMillis, to)
                Math.addExact(sum, maxOf(0L, end - start))
            }
        }
    }

    /** 날짜별 배분(`EarningsCalculator.daily`)을 그대로 더해 기록·달력 화면과 같은 금액이 나오게 한다. */
    fun earnings(segments: List<Segment>, range: DayRange, nowMillis: Long, zone: ZoneId): Long {
        val from = range.startMillis(zone)
        val to = range.endMillis(zone)
        if (segments.none { it.startMillis < to && (it.endMillis ?: nowMillis) > from }) return 0
        return EarningsCalculator.daily(segments, nowMillis, zone).filter { range.contains(it.day) }
            .fold(0L) { sum, day -> Math.addExact(sum, day.amount) }
    }

    /**
     * 주휴수당 = (주 근무시간 ÷ 40, 최대 1) × 8시간 × 평균 시급.
     * 평균 시급 = 그 주 예상 수익 ÷ 근무시간이므로 수익 × 8h ÷ max(근무시간, 40h)로 한 번에 나눈다.
     */
    fun weeklyAllowance(earnings: Long, paidMillis: Long): Long {
        if (earnings <= 0 || paidMillis < weeklyAllowanceThresholdMillis) return 0
        val divisor = BigInteger.valueOf(maxOf(paidMillis, fullTimeWeekMillis))
        return BigInteger.valueOf(earnings).multiply(BigInteger.valueOf(8 * HOUR)).divide(divisor).toLongExactCompat()
    }

    fun week(dateMillis: Long, records: List<List<Segment>>, firstWeekday: Int, nowMillis: Long, zone: ZoneId): WeekSummary {
        val range = weekRange(dateMillis, firstWeekday, zone)
        var paid = 0L
        var earned = 0L
        records.forEach { segments ->
            paid = Math.addExact(paid, paidMillis(segments, range, nowMillis, zone))
            earned = Math.addExact(earned, earnings(segments, range, nowMillis, zone))
        }
        return WeekSummary(range, paid, earned, weeklyAllowance(earned, paid))
    }

    fun period(range: DayRange, records: List<List<Segment>>, nowMillis: Long, zone: ZoneId): PeriodSummary =
        PeriodSummary(range, records.fold(0L) { sum, segments -> Math.addExact(sum, earnings(segments, range, nowMillis, zone)) })
}

/** 급여 계산 설정. 예상치를 보여 주는 화면만 읽는다. 시급·포인트 계산에는 쓰이지 않는다. */
data class PaySettings(
    val allowanceEnabled: Boolean = true,
    /** 1 일요일 … 7 토요일. */
    val firstWeekday: Int = PayEstimates.defaultFirstWeekday,
    /** 0이면 정하지 않음, 31은 말일. */
    val payday: Int = 0,
    val periodStart: Int = 1,
    /** 0이면 목표 없음. */
    val goal: Int = 0,
) {
    val isValid: Boolean get() = firstWeekday in 1..7 && payday in 0..31 && periodStart in 1..28 && goal in 0..MAXIMUM_GOAL

    /** Out-of-range stored values fall back to the default, each on its own. */
    fun sanitized(): PaySettings = PaySettings(
        allowanceEnabled,
        if (firstWeekday in 1..7) firstWeekday else PayEstimates.defaultFirstWeekday,
        if (payday in 0..31) payday else 0,
        if (periodStart in 1..28) periodStart else 1,
        if (goal in 0..MAXIMUM_GOAL) goal else 0,
    )

    companion object {
        const val MAXIMUM_GOAL = 100_000_000
    }
}
