package com.minseo.piyakbank.core

import java.text.NumberFormat
import java.util.Locale

/**
 * 앱 화면 밖(근무 중 알림·홈 화면 위젯·빠른 설정)에서 누른 근무 동작.
 * 버튼을 그렸을 때의 근무가 지금 저장된 근무와 같을 때만 적용하고, 돈과 포인트는 화면의 버튼과
 * 똑같이 `PhoneCommandPolicy`와 `DomainEngine`을 거친다. 저장은 호출한 쪽이 한다.
 */
object WorkActions {
    const val onboarding = "삐약뱅크 앱에서 처음 설정을 먼저 마쳐 주세요."
    const val changed = "근무 상태가 바뀌었어요. 앱에서 확인해 주세요."
    const val locked = "근무 마치기는 잠금을 해제한 뒤에 할 수 있어요."
    const val unavailable = "삐약뱅크를 열어 다시 시도해 주세요."

    /** 버튼이 보여 주던 근무: 세션과, 쉬기·다시 일하기마다 바뀌는 단계. */
    data class Shown(val session: String, val stage: String)

    data class Outcome(val data: AppState, val message: String)

    fun shown(instanceId: String, data: AppState): Shown = Shown(data.active?.id ?: "", WatchCommandPolicy.stageToken(instanceId, data))

    fun label(action: WatchAction): String = when (action) {
        WatchAction.START -> "근무 시작"
        WatchAction.PAUSE -> "잠깐 쉬기"
        WatchAction.RESUME -> "다시 일하기"
        WatchAction.FINISH -> "근무 마치기"
    }

    /**
     * 그 사이 시계나 다른 화면에서 근무가 바뀌었으면 아무것도 바꾸지 않고 알린다.
     * 예전 근무에 그려 둔 버튼이 새 근무를 쉬게 하거나 끝내지 못한다.
     */
    fun apply(data: AppState, instanceId: String, onboarded: Boolean, wage: Int, action: WatchAction, shown: Shown, now: ClockSample): Outcome {
        check(onboarded) { onboarding }
        check(shown == shown(instanceId, data)) { changed }
        val next = PhoneCommandPolicy.apply(data, instanceId, onboarded, wage, action, shown.session, shown.stage, now)
        return Outcome(next, message(action, data, next, wage))
    }

    private fun message(action: WatchAction, before: AppState, after: AppState, wage: Int): String = when (action) {
        WatchAction.START -> "근무를 시작했어요. 시급 ${PayText.won(wage.toLong())}으로 계산해요."
        WatchAction.PAUSE -> "잠깐 쉬어요. 휴식 시간은 무급으로 계산해요."
        WatchAction.RESUME -> "다시 일을 시작했어요."
        WatchAction.FINISH -> {
            val points = accrued(after) - accrued(before)
            if (points > 0) "근무를 저장하고 ${NumberFormat.getIntegerInstance(Locale.KOREA).format(points)} P를 적립했어요." else "근무를 저장했어요."
        }
    }

    private fun accrued(state: AppState): Long = state.ledger.filter { it.kind == PointKind.ACCRUAL }.sumOf { it.amount }
}
