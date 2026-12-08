package com.minseo.piyakbank.core

/**
 * 근무 중 계속 떠 있는 알림(iOS의 잠금화면 실시간 현황)이 보여 주는 것과, 언제 띄우고 내릴지.
 * 저장된 근무가 기준이고 알림은 그 결과를 보여 주기만 한다. 흐르는 값은 휴식을 뺀 근무 시간뿐이라
 * 근무가 바뀔 때만 다시 그린다.
 */
object WorkProgress {
    /** 근무를 마친 뒤 결과를 남겨 두는 시간. */
    const val finishedLingerMillis = 15 * 60_000L

    data class Live(val shown: WorkActions.Shown, val paused: Boolean, val paidMillis: Long, val capturedMillis: Long, val earned: Long, val wage: Int) {
        val sessionId: String get() = shown.session
        val title: String get() = if (paused) "쉬는 중" else "삐약이와 근무 중"
        /** 일하는 중에는 변하지 않는 시급만, 쉬는 중에는 멈춰 있는 이번 근무 예상 수익을 보여 준다. */
        val detail: String get() = if (paused) "이번 근무 ${PayText.won(earned)} · 휴식은 무급이에요" else "시급 ${PayText.won(wage.toLong())} · 휴식 제외 근무 시간"
        /** 쉬는 중에는 시계가 멈춰 있으므로 글로 적는다. */
        val paidText: String get() = "휴식 제외 ${duration(paidMillis)}"
        /** 휴식을 뺀 근무 시간이 0부터 흐르도록 맞춘 가상의 시작 시각. */
        val timerStartMillis: Long get() = capturedMillis - paidMillis
        val actions: List<WatchAction> get() = listOf(if (paused) WatchAction.RESUME else WatchAction.PAUSE, WatchAction.FINISH)
    }

    data class Finished(val sessionId: String, val paidMillis: Long, val earned: Long) {
        val title: String get() = "근무를 저장했어요"
        val detail: String get() = "${duration(paidMillis)} · 이번 근무 ${PayText.won(earned)} (세전 예상)"
    }

    /**
     * 알림 쪽이 기억하는 것: 지금 떠 있는 근무와 그 단계, 또는 끝난 근무의 결과.
     * `timerStartMillis`는 떠 있는 시계의 출발점이다. 기기 시각이 바뀌면 달라진다.
     */
    data class Posted(val sessionId: String, val stage: String, val finished: Boolean, val timerStartMillis: Long? = null)

    /** 시계의 출발점이 이만큼 넘게 어긋나면 다시 그린다. 작은 시각 보정에는 다시 올리지 않는다. */
    const val clockToleranceMillis = 2_000L

    sealed interface Plan {
        /** 떠 있는 것을 내린다. */
        data object Clear : Plan
        /** 그대로 둔다. */
        data object Leave : Plan
        data class Show(val live: Live) : Plan
        data class Result(val finished: Finished) : Plan
    }

    fun duration(millis: Long): String {
        val total = maxOf(0L, millis) / 1000
        if (total < 60) return "1분 미만"
        val hours = total / 3600
        val minutes = total % 3600 / 60
        return if (hours == 0L) "${minutes}분" else "${hours}시간 ${minutes}분"
    }

    /** 진행 중인 근무가 없으면 null. `wage`는 유급 구간이 아직 없을 때만 쓰는 기본 시급이다. */
    fun live(data: AppState, instanceId: String, wage: Int, nowMillis: Long): Live? {
        val active = data.active ?: return null
        return Live(
            shown = WorkActions.shown(instanceId, data), paused = !active.tracking.working,
            paidMillis = EarningsCalculator.workingMillis(active.segments, nowMillis), capturedMillis = nowMillis,
            earned = EarningsCalculator.total(active.segments, nowMillis),
            wage = active.segments.lastOrNull { it.hourlyWage > 0 }?.hourlyWage ?: wage,
        )
    }

    /** 결과는 저장된 기록에서만 읽는다. 기록이 없으면(삭제·초기화) 결과도 없다. */
    fun finished(data: AppState, sessionId: String, nowMillis: Long): Finished? {
        val record = data.records.firstOrNull { it.id == sessionId } ?: return null
        return Finished(sessionId, EarningsCalculator.workingMillis(record.segments, nowMillis), EarningsCalculator.total(record.segments, nowMillis))
    }

    /**
     * `enabled`: 사용자가 설정에서 켰고 시스템도 알림을 허용했는지. `posted`: 지금 떠 있는 것.
     * `dismissed`: 사용자가 밀어서 지운 근무. 지운 근무는 다시 띄우지 않는다.
     */
    fun plan(enabled: Boolean, onboarded: Boolean, data: AppState, instanceId: String, wage: Int,
             posted: Posted?, dismissed: String?, nowMillis: Long): Plan {
        if (!enabled || !onboarded) return Plan.Clear
        val live = live(data, instanceId, wage, nowMillis)
        if (live != null) {
            if (dismissed == live.sessionId) return Plan.Leave
            // 같은 근무의 같은 단계라면 시스템이 시계를 그리고 있다. 다만 시스템의 시계는 기기 시각을
            // 따르므로, 사용자가 기기 시각을 바꿔 근무 시간표가 옮겨졌다면 출발점을 다시 알려 준다.
            val same = posted != null && !posted.finished && posted.sessionId == live.sessionId && posted.stage == live.shown.stage &&
                (live.paused || posted.timerStartMillis?.let { kotlin.math.abs(it - live.timerStartMillis) <= clockToleranceMillis } == true)
            return if (same) Plan.Leave else Plan.Show(live)
        }
        if (posted == null || posted.finished) return Plan.Leave
        // 방금까지 떠 있던 근무가 끝났다. 지운 근무의 결과는 띄우지 않는다.
        if (dismissed == posted.sessionId) return Plan.Clear
        return finished(data, posted.sessionId, nowMillis)?.let { Plan.Result(it) } ?: Plan.Clear
    }
}
