package com.minseo.piyakbank.platform

import com.minseo.piyakbank.core.PlaceUnlock
import com.minseo.piyakbank.core.Milestone
import com.minseo.piyakbank.core.PaySettings
import com.minseo.piyakbank.core.Places
import com.minseo.piyakbank.core.Rooms

/** Apply a single user's intent to the latest committed settings, never a stale UI copy. */
object SettingsPolicy {
    fun wage(state: PersistentState, value: Int): PersistentState {
        require(state.data.active == null) { "진행 중인 근무는 시급을 바꿀 수 없어요. 근무를 마친 뒤 다시 시도해 주세요." }
        return replace(state, state.settings.copy(wage = value))
    }
    fun notifications(state: PersistentState, enabled: Boolean) = replace(state, state.settings.copy(notificationsEnabled = enabled))
    fun animation(state: PersistentState, enabled: Boolean) = replace(state, state.settings.copy(animationEnabled = enabled))
    fun reminderMinutes(state: PersistentState, value: Int) = replace(state, state.settings.copy(reminderMinutes = value))
    fun progressNotification(state: PersistentState, enabled: Boolean) = replace(state, state.settings.copy(progressNotification = enabled))

    /** Going somewhere is checked against the latest ledger: a place is open once it is paid for. */
    fun place(state: PersistentState, id: String): PersistentState {
        val place = requireNotNull(Places.find(id)) { "장소를 찾을 수 없어요. 화면을 닫고 다시 열어 주세요." }
        require(PlaceUnlock.isOpen(place.id, state.data.ledger)) { "아직 열지 않은 장소예요. 포인트로 한 번 열면 계속 갈 수 있어요." }
        return replace(state, state.settings.copy(place = place.id))
    }

    /** Only this room's choice changes; the other rooms keep theirs. */
    fun layout(state: PersistentState, room: String, layout: String): PersistentState {
        require(room in Rooms.rooms && Rooms.layouts(room).any { it.id == layout }) { "가구 자리를 찾을 수 없어요. 화면을 닫고 다시 열어 주세요." }
        return replace(state, state.settings.copy(layouts = Rooms.storing(layout, room, state.settings.layouts)))
    }

    fun allowance(state: PersistentState, enabled: Boolean) = pay(state) { it.copy(allowanceEnabled = enabled) }
    fun firstWeekday(state: PersistentState, value: Int) = pay(state) { it.copy(firstWeekday = value) }
    fun payday(state: PersistentState, value: Int) = pay(state) { it.copy(payday = value) }
    fun periodStart(state: PersistentState, value: Int) = pay(state) { it.copy(periodStart = value) }
    fun goal(state: PersistentState, value: Int) = pay(state) { it.copy(goal = value) }
    private fun pay(state: PersistentState, change: (PaySettings) -> PaySettings): PersistentState {
        val next = change(state.settings.pay)
        require(next.isValid) { "입력한 값을 확인해 주세요." }
        return replace(state, state.settings.copy(pay = next))
    }

    /** Badges are only ever added, so two screens celebrating at once cannot forget one. */
    fun badgesSeen(state: PersistentState, ids: Set<String>): PersistentState {
        val known = Milestone.entries.map { it.name }
        val seen = state.settings.seenBadges.orEmpty().toSet() + ids
        return replace(state, state.settings.copy(seenBadges = known.filter { it in seen }))
    }

    private fun replace(state: PersistentState, settings: UserSettings): PersistentState {
        settings.validate()
        return state.copy(settings = settings)
    }
}
