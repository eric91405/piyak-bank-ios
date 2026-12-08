package com.minseo.piyakbank.core

import kotlin.math.abs

/**
 * A spot in a place that the chick can be sent to from the home screen (갈 곳). What a
 * place sells is sold there: the chick walks over first, and only then does the spot open.
 */
data class Spot(
    val kind: Kind,
    val title: String,
    val caption: String,
    /** What the chick says when it gets there, as the spot opens. */
    val arrival: String,
    /** The decor slots sold here, in order. Empty where the spot has its own sheet or action. */
    val slots: List<DecorSlot>,
) {
    @Suppress("EnumEntryName")
    enum class Kind {
        /** The rooms: the big furniture, the floor prop, the wall and the rug under the chick. */
        furniture, floorProp, wall, rug,
        /** The bedroom's bed and the attic's telescope, any time and not only on a break. */
        bed, telescope,
        /** The street, the farm, the roof, the camp, and each outdoor place's own prop spot. */
        snackStall, vending, outfitShop, garden, flowers, photo, bubbles, campfire, hammock, placeProp,
    }

    val id: String get() = kind.name
    /** "간식 수레로 가는 중", "옷가게로 가는 중". */
    val walkLabel: String get() = "$title${Spots.josa(title, "으로", "로")} 가는 중"
}

object Spots {
    /** The spots of a place, in the order the list shows them. */
    fun spots(place: String): List<Spot> = when (place) {
        "street" -> listOf(snackStall, vending, outfitShop, prop("street"))
        "farm" -> listOf(garden, flowers, prop("farm"))
        "roof" -> listOf(photo, bubbles, prop("roof"))
        "camp" -> listOf(campfire, hammock, prop("camp"))
        "bedroom" -> listOf(bed) + room
        "attic" -> listOf(telescope) + room
        else -> room
    }

    fun spot(kind: Spot.Kind, place: String): Spot? = spots(place).firstOrNull { it.kind == kind }

    private val room = listOf(
        Spot(Spot.Kind.furniture, "큰 가구 자리", "가구를 들이고, 놓을 자리도 바꿔요", "여기에 어떤 가구를 둘까?", listOf(DecorSlot.bigFurniture)),
        Spot(Spot.Kind.floorProp, "소품 자리", "화분이나 장난감 같은 소품을 놓아요", "여기엔 어떤 소품이 어울릴까?", listOf(DecorSlot.floorProp)),
        Spot(Spot.Kind.wall, "벽 앞", "벽 장식과 방 테마를 골라요", "벽을 어떻게 꾸며 볼까?", listOf(DecorSlot.wallDeco, DecorSlot.bg)),
        Spot(Spot.Kind.rug, "러그 위", "발밑에 깔 러그를 골라요", "폭신한 러그가 있으면 좋겠다!", listOf(DecorSlot.rug)),
    )
    private val snackStall = Spot(Spot.Kind.snackStall, "간식 수레", "붕어빵·호떡을 사 주면 그 자리에서 먹어요", "간식 수레에 왔어! 뭐 먹을까?", emptyList())
    private val outfitShop = Spot(Spot.Kind.outfitShop, "옷가게", "옷·모자·안경·목 장식을 입어 봐요", "옷가게에 왔어! 뭘 입어 볼까?",
        listOf(DecorSlot.bodyFront, DecorSlot.headTop, DecorSlot.eyes, DecorSlot.neck))
    private val garden = Spot(Spot.Kind.garden, "내 텃밭", "씨앗을 심고, 다 자라면 수확해요", "텃밭에 왔어! 오늘은 뭘 할까?", emptyList())
    private val photo = Spot(Spot.Kind.photo, "사진 찍는 자리", "도시를 배경으로 사진을 찍어요", "여기서 찍어 줘!", emptyList())
    private val campfire = Spot(Spot.Kind.campfire, "모닥불", "마시멜로를 구워 먹어요", "모닥불 앞에 왔어!", emptyList())
    private val vending = Spot(Spot.Kind.vending, "자판기", "음료를 사 주면 그 자리에서 마셔요", "자판기 앞에 왔어! 뭐 마실까?", emptyList())
    private val flowers = Spot(Spot.Kind.flowers, "들꽃", "길가에 핀 꽃향기를 맡아요", "와, 꽃이 활짝 폈어!", emptyList())
    private val bubbles = Spot(Spot.Kind.bubbles, "매트 위", "노을 쪽으로 비눗방울을 불어요", "비눗방울 불어 볼까?", emptyList())
    private val hammock = Spot(Spot.Kind.hammock, "해먹", "해먹에 폭 들어가 낮잠을 자요", "해먹에서 쉬어 볼까?", emptyList())
    private val bed = Spot(Spot.Kind.bed, "침대", "포근한 침대에서 낮잠을 자요", "잠깐 눈 좀 붙일까?", emptyList())
    private val telescope = Spot(Spot.Kind.telescope, "망원경", "둥근 창 너머 별을 봐요", "오늘은 어떤 별이 보일까?", emptyList())

    /** An outdoor place's own prop spot; its prop is only seen there. */
    private fun prop(place: String): Spot {
        val slot = DecorSlot.placeProp(place) ?: DecorSlot.streetProp
        val (title, caption) = when (place) {
            "farm" -> "텃밭 소품 자리" to "벌통이나 원두막을 놓을 수 있어요"
            "roof" -> "옥상 소품 자리" to "그네나 풀장을 놓을 수 있어요"
            "camp" -> "캠핑 소품 자리" to "카누나 캠핑카를 놓을 수 있어요"
            else -> "골목 소품 자리" to "우체통이나 꽃 수레를 놓을 수 있어요"
        }
        return Spot(Spot.Kind.placeProp, title, caption, "여기에 뭘 놓으면 좋을까?", listOf(slot))
    }

    /**
     * The particle that follows `word`: `afterConsonant` after a final consonant (but 로
     * after ㄹ, as in 마을로), `afterVowel` otherwise.
     */
    fun josa(word: String, afterConsonant: String, afterVowel: String): String {
        val last = word.lastOrNull()?.code ?: return afterVowel
        if (last !in 0xAC00..0xD7A3) return afterVowel
        val final = (last - 0xAC00) % 28
        return if (final == 0 || (afterVowel == "로" && final == 8)) afterVowel else afterConsonant
    }
}

/** Where the chick stands at a room spot (first) and what it faces there (second). */
fun RoomLayout.stand(kind: Spot.Kind): Pair<RoomPoint, RoomPoint>? = when (kind) {
    Spot.Kind.furniture -> furniture.visit to furniture.point
    Spot.Kind.floorProp -> prop.visit to prop.point
    Spot.Kind.wall -> wallVisit to (if (abs(wall.yaw) > 0.1) RoomPoint(-2.4, wall.z) else RoomPoint(wall.x, -1.9))
    Spot.Kind.rug -> ActivityPlan.home to RoomPoint(ActivityPlan.home.x + 0.6, 6.0)
    // Beside the bed or at the eyepiece: where a break is spent in this room.
    Spot.Kind.bed -> breakVisit?.takeIf { it.activity == RoomActivity.rest }?.let { it.point to it.facing }
    Spot.Kind.telescope -> breakVisit?.takeIf { it.activity == RoomActivity.stargaze }?.let { it.point to it.facing }
    else -> null
}
