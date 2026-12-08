package com.minseo.piyakbank.core

import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 근무 기록 탭의 '이번 주'·'월급날' 카드와 홈 퀘스트가 보여 주는 값.
 * 모두 세전 참고치이고 기기 현지 달력을 따른다. 포인트(KST 고정)와 섞지 않는다.
 */
data class PayInsights(
    val settings: PaySettings,
    val week: PayEstimates.WeekSummary,
    /** 월급날을 정하지 않았으면 null. */
    val payday: LocalDate?,
    val daysUntilPayday: Long?,
    val previous: PayEstimates.PeriodSummary,
    val current: PayEstimates.PeriodSummary,
) {
    /** 주휴수당 조건(주 15시간)까지의 진행률, 0~1. */
    val thresholdRatio: Float
        get() = (minOf(week.paidMillis, PayEstimates.weeklyAllowanceThresholdMillis).toDouble() / PayEstimates.weeklyAllowanceThresholdMillis).toFloat()

    /** 주 40시간 기준 진행률, 0~1. 주휴수당 예상을 끈 사람의 '이번 주 근무'에 쓴다. */
    val fullWeekRatio: Float
        get() = (minOf(week.paidMillis, PayEstimates.fullTimeWeekMillis).toDouble() / PayEstimates.fullTimeWeekMillis).toFloat()

    val hasGoal: Boolean get() = settings.goal > 0
    val goalReached: Boolean get() = hasGoal && current.earnings >= settings.goal

    /** 이번 정산 기간 목표의 진행률, 0~1. 목표가 없으면 0. */
    val goalRatio: Float
        get() = if (!hasGoal) 0f else (minOf(maxOf(current.earnings, 0L), settings.goal.toLong()).toDouble() / settings.goal).toFloat()

    /** 목표 대비 퍼센트. 999에서 멈춘다. */
    val goalPercent: Int
        get() {
            if (!hasGoal || current.earnings <= 0) return 0
            // goal ≤ 1억이므로 10배를 넘지 않는 수익 × 100은 Long에 넉넉히 들어간다.
            if (current.earnings / settings.goal >= 10) return 999
            return minOf(999L, current.earnings * 100 / settings.goal).toInt()
        }

    companion object {
        /** 끝난 기록과 진행 중인 근무를 함께 센다. 범위를 벗어난 설정값은 기본값으로 본다. */
        fun of(state: AppState, settings: PaySettings, nowMillis: Long, zone: ZoneId): PayInsights {
            val pay = settings.sanitized()
            val records = state.records.map { it.segments } + listOfNotNull(state.active?.segments)
            val payday = if (pay.payday > 0) PayEstimates.nextPayday(nowMillis, pay.payday, zone) else null
            val current = PayEstimates.periodRange(nowMillis, pay.periodStart, zone)
            // 정산 시작일은 28일까지라 한 달 전에도 같은 날짜가 있다.
            val previous = PayEstimates.DayRange(current.start.minusMonths(1), current.start)
            return PayInsights(
                settings = pay,
                week = PayEstimates.week(nowMillis, records, pay.firstWeekday, nowMillis, zone),
                payday = payday,
                daysUntilPayday = payday?.let { PayEstimates.daysUntil(it, nowMillis, zone) },
                previous = PayEstimates.period(previous, records, nowMillis, zone),
                current = PayEstimates.period(current, records, nowMillis, zone),
            )
        }
    }
}

/** 급여 카드와 급여 계산 설정의 문구. 화면과 알림이 같은 글을 쓴다. */
object PayText {
    const val allowanceNote = "세전 참고치예요. 한 주 15시간 이상 일하고 정해진 근무일을 모두 나갔을 때 받을 수 있어요. 실제 지급은 근로계약과 사업장에 따라 달라요."
    const val allowanceRule = "한 주 근무가 15시간 이상이면 (주 근무시간 ÷ 40, 최대 1) × 8시간 × 그 주 평균 시급으로 계산해요. 휴식은 빼요. "
    const val periodNote = "세전 예상 수익이에요. 어느 기간이 이번 월급에 들어가는지는 근로계약을 확인해 주세요."
    const val paydayExample = "예: 1일부터 말일까지 일한 돈을 다음 달 10일에 받으면 정산 시작일은 1일, 월급날은 10일이에요. 없는 날짜는 그달 말일로 계산해요."
    const val goalNote = "정산 기간마다 모으고 싶은 금액이에요. 기록 탭에서 진행률을 보여 드려요. 비우면 목표를 꺼요."

    /** 1 일요일 … 7 토요일. */
    val weekdays: List<String> = listOf("일요일", "월요일", "화요일", "수요일", "목요일", "금요일", "토요일")
    /** iOS `month(.defaultDigits).day()` in ko_KR: "12. 3.". */
    private val monthDay = DateTimeFormatter.ofPattern("M. d.", Locale.KOREAN)
    private val monthDayWeekday = DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN)

    fun won(amount: Long): String = "${NumberFormat.getIntegerInstance(Locale.KOREA).format(amount)}원"

    fun hours(millis: Long): String {
        val total = maxOf(0L, millis) / 1000
        if (total in 1..59) return "1분 미만"
        val hours = total / 3600
        val minutes = total % 3600 / 60
        if (hours == 0L) return "${minutes}분"
        return if (minutes == 0L) "${hours}시간" else "${hours}시간 ${minutes}분"
    }

    fun range(range: PayEstimates.DayRange): String = "${range.start.format(monthDay)} ~ ${range.lastDay.format(monthDay)}"

    fun dDay(days: Long): String = if (days <= 0) "오늘이 월급날" else "D-$days"

    fun day(day: LocalDate): String = day.format(monthDayWeekday)

    fun weekday(value: Int): String = weekdays[(if (value in 1..7) value else PayEstimates.defaultFirstWeekday) - 1]

    /** 0 정하지 않음, 1~30 매달 n일, 31 매달 말일. */
    fun payday(value: Int): String = when (value) {
        in 1..30 -> "매달 ${value}일"
        31 -> "매달 말일"
        else -> "정하지 않음"
    }

    fun periodStart(value: Int): String = "매달 ${value.coerceIn(1, 28)}일"

    fun week(insights: PayInsights): String = "근무 ${hours(insights.week.paidMillis)} · 예상 ${won(insights.week.earnings)}"

    fun threshold(insights: PayInsights): String = "주휴수당 조건(주 15시간)까지 ${hours(insights.week.remainingToThresholdMillis)} 남았어요"

    fun period(summary: PayEstimates.PeriodSummary, running: Boolean): String = won(summary.earnings) + if (running) " · 쌓이는 중" else ""

    fun goal(insights: PayInsights): String {
        val goal = won(insights.settings.goal.toLong())
        return if (insights.goalReached) "이번 기간 목표 $goal 달성 · ${insights.goalPercent}%" else "이번 기간 목표 $goal · ${insights.goalPercent}%"
    }

    /** 목표 입력란의 글자: 숫자만 남기고 한도를 넘지 않게 한다. 빈 칸은 목표 없음(0). */
    fun goalInput(text: String): Int {
        val digits = text.filter { it in '0'..'9' }.trimStart('0')
        if (digits.isEmpty()) return 0
        if (digits.length > 9) return PaySettings.MAXIMUM_GOAL
        return minOf(PaySettings.MAXIMUM_GOAL.toLong(), digits.toLong()).toInt()
    }
}
