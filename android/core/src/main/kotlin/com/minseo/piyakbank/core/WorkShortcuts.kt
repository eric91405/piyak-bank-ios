package com.minseo.piyakbank.core

/**
 * 앱을 열지 않고 근무를 바꾸는 두 곳, 홈 화면 위젯과 빠른 설정 타일이 지금 무엇을 내놓는지.
 * 누른 뒤의 일은 `WorkActions`가 맡는다.
 */
object WorkShortcuts {
    /**
     * 위젯의 버튼: 근무 전에는 시작, 근무 중에는 쉬기, 쉬는 중에는 다시 일하기.
     * 근무 마치기는 확인이 필요해 위젯에 두지 않는다. 처음 설정 전에는 버튼이 없다.
     */
    fun widgetAction(data: AppState, onboarded: Boolean): WatchAction? = when {
        !onboarded -> null
        data.active == null -> WatchAction.START
        data.active.tracking.working -> WatchAction.PAUSE
        else -> WatchAction.RESUME
    }

    /** 빠른 설정 타일: 켜면 기본 시급으로 근무를 시작하고, 끄면 근무를 마친다. */
    data class Tile(val on: Boolean, val status: String, val action: WatchAction?) {
        val available: Boolean get() = action != null
    }

    fun tile(data: AppState, onboarded: Boolean): Tile = when {
        !onboarded -> Tile(false, "앱에서 먼저 설정해요", null)
        data.active == null -> Tile(false, "쉬는 날", WatchAction.START)
        data.active.tracking.working -> Tile(true, "근무 중", WatchAction.FINISH)
        else -> Tile(true, "쉬는 중", WatchAction.FINISH)
    }
}
