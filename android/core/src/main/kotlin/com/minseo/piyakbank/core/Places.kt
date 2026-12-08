package com.minseo.piyakbank.core

/**
 * Where the chick spends the home screen. The rooms (우리 방, 침실, 다락방) keep every
 * decoration; outdoor places carry what the chick wears and their own prop.
 */
data class Place(val id: String, val title: String, val summary: String, val isIndoor: Boolean) {
    /** Points to open the place once; null means it is free (우리 방 and the street). */
    val price: Int? get() = PlaceUnlock.prices[id]
    val isOutdoor: Boolean get() = !isIndoor
}

object Places {
    const val DEFAULT = "room"
    val all: List<Place> = listOf(
        Place("room", "우리 방", "꾸민 가구와 소품이 모두 보여요", true),
        Place("bedroom", "포근한 침실", "쉬는 시간엔 침대에서 낮잠을 자요", true),
        Place("attic", "별빛 다락방", "쉬는 시간엔 망원경으로 별을 봐요", true),
        Place("street", "상점가 골목", "카페와 빵집 앞을 걷고, 노점 간식을 먹어요", false),
        Place("farm", "텃밭 농장", "씨앗을 심고, 일한 만큼 키워서 수확해요", false),
        Place("roof", "옥상 정원", "노을 지는 옥상에서 삐약이 사진을 찍어요", false),
        Place("camp", "숲속 캠핑장", "쉬는 시간엔 모닥불에 마시멜로를 구워요", false),
    )

    fun find(id: String): Place? = all.firstOrNull { it.id == id }

    /** The stored place, or the room when the value is unknown or the place is not open. */
    fun stored(id: String, ledger: List<PointEntry>): Place {
        val place = find(id) ?: return all[0]
        return if (PlaceUnlock.isOpen(place.id, ledger)) place else all[0]
    }
}
