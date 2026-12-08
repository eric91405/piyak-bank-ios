package com.minseo.piyakbank.core

/**
 * 홈 화면의 퀘스트 카드 두 장, 크게 보기의 칩 한 줄, 장소 위 월급날 스티커가 보여 주는 글.
 * 주간 근무는 세전 참고치, 배지는 진행률일 뿐이며 어느 것도 포인트를 바꾸지 않는다.
 */
object Quests {
    /** 눌렀을 때 가는 곳: WEEK·PAYDAY는 근무 기록 탭, BADGE는 도감과 배지. */
    enum class Kind { WEEK, BADGE, PAYDAY }

    data class Card(val kind: Kind, val title: String, val value: String, val detail: String, val ratio: Float) {
        /** 화면 낭독기가 한 번에 읽는 글. */
        val description: String get() = "$title, $value, $detail"
        /** 누르면 일어나는 일. 화면 낭독기가 "…하려면 두 번 탭하세요"로 읽는다. */
        val action: String get() = action(kind)
    }

    data class Chip(val kind: Kind, val text: String) {
        val action: String get() = action(kind)
    }

    fun action(kind: Kind): String = if (kind == Kind.BADGE) "도감과 배지 열기" else "근무 기록 탭 열기"

    /** 주휴수당 예상을 켰으면 15시간까지의 진행, 껐으면 주 40시간 기준 이번 주 근무. */
    fun week(insights: PayInsights): Card {
        val week = insights.week
        if (!insights.settings.allowanceEnabled) {
            return Card(Kind.WEEK, "이번 주 근무", PayText.hours(week.paidMillis), "주 40시간 기준", insights.fullWeekRatio)
        }
        val threshold = PayEstimates.weeklyAllowanceThresholdMillis
        // 99.9%를 100%로 올리지 않는다: 조건을 채워야 100%다.
        val percent = (minOf(maxOf(week.paidMillis, 0L), threshold) * 100 / threshold).toInt()
        val detail = if (week.qualifies) "예상 주휴수당 ${PayText.won(week.allowance)}" else "15시간까지 ${PayText.hours(week.remainingToThresholdMillis)}"
        return Card(Kind.WEEK, "주휴 퀘스트", "$percent%", detail, insights.thresholdRatio)
    }

    /** 다음으로 받을 배지와 거기까지의 진행. 다 받았으면 완료. */
    fun badge(stats: WorkStats): Card {
        val next = Milestone.next(stats) ?: return Card(Kind.BADGE, "배지", "완료", "모든 배지를 모았어요", 1f)
        return Card(Kind.BADGE, "다음 배지", progress(next, stats), next.title, next.ratio(stats).toFloat())
    }

    private fun progress(milestone: Milestone, stats: WorkStats): String {
        val (value, target) = milestone.progress(stats)
        return "$value/$target${milestone.unit}"
    }

    /** 크게 보기에서는 같은 내용을 작은 스티커 한 줄로. 월급날 칩은 날짜를 정했을 때만. */
    fun chips(insights: PayInsights, stats: WorkStats): List<Chip> {
        val week = insights.week
        val weekText = when {
            !insights.settings.allowanceEnabled -> "이번 주 ${PayText.hours(week.paidMillis)}"
            week.qualifies -> "주휴 조건 채웠어요"
            else -> "주휴까지 ${PayText.hours(week.remainingToThresholdMillis)}"
        }
        val badgeText = Milestone.next(stats)?.let { "배지 ${progress(it, stats)}" } ?: "배지 모두 모음"
        return listOfNotNull(Chip(Kind.WEEK, weekText), Chip(Kind.BADGE, badgeText),
            insights.daysUntilPayday?.let { Chip(Kind.PAYDAY, "월급날 ${PayText.dDay(it)}") })
    }

    /** 장소 위 스티커의 큰 글자: "오늘" 또는 "D-n". 월급날을 정하지 않았으면 null. */
    fun paydayCount(insights: PayInsights): String? = insights.daysUntilPayday?.let { if (it <= 0) "오늘" else "D-$it" }

    /** 스티커를 읽어 주는 글. */
    fun paydayLabel(insights: PayInsights): String? = insights.daysUntilPayday?.let { "월급날 ${PayText.dDay(it)}" }
}
