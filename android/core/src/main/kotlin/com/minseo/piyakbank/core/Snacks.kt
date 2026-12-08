package com.minseo.piyakbank.core

/** 상점가 골목의 간식 수레나 자판기에서 파는 것 하나. 사면 삐약이가 바로 먹거나 마신다. */
data class Snack(
    val id: String,
    val name: String,
    val price: Int,
    /** 노점 메뉴판에 적힌 한 줄 소개. */
    val blurb: String,
    /** 먹으면서 하는 말. 정해 둔 문장만 쓴다. */
    val line: String,
    /** 자판기 음료. 먹는 대신 마시고, 맛 도감에는 간식과 함께 남는다. */
    val isDrink: Boolean = false,
)

/**
 * 간식은 원장에 `snack.<id>` 구매 기록으로만 남는다. 아이템 카탈로그·도감과 별개이고,
 * 레벨은 타이머 보상으로만 오르므로 간식을 사도 그대로다. 배고픔 같은 줄어드는 값은 없다.
 */
object SnackStall {
    const val PREFIX = "snack."

    val menu: List<Snack> = listOf(
        Snack("bungeoppang", "붕어빵", 100, "팥이 꽉 찬 겨울 간식", "붕어빵 냠냠, 꼬리까지 바삭해!"),
        Snack("gyeranppang", "계란빵", 150, "폭신한 빵 위에 계란 하나", "계란빵 냠냠, 폭신폭신해!"),
        Snack("hotteok", "호떡", 150, "꿀이 흐르는 쫀득한 호떡", "호떡 냠냠, 꿀이 달콤해!"),
        Snack("eomuk", "어묵 꼬치", 200, "국물까지 따끈한 꼬치", "어묵 냠냠, 국물까지 따뜻해!"),
        Snack("goguma", "군고구마", 200, "호호 불어 먹는 군고구마", "군고구마 호호, 달고 따끈해!"),
        Snack("tteokbokki", "떡볶이", 250, "살짝 매콤한 컵 떡볶이", "떡볶이 냠냠, 살짝 매콤해!"),
    )

    /** 골목 자판기의 음료. 원장에는 간식과 같은 `snack.<id>`로 남는다. */
    val drinks: List<Snack> = listOf(
        Snack("banana_milk", "바나나 우유", 120, "달콤하고 부드러운 노란 우유", "바나나 우유 쪼옥, 달콤해!", true),
        Snack("strawberry_milk", "딸기 우유", 120, "분홍빛 새콤달콤 우유", "딸기 우유 쪼옥, 새콤달콤해!", true),
        Snack("cider", "사이다", 100, "톡 쏘는 시원한 탄산", "사이다 꿀꺽, 톡톡 시원해!", true),
        Snack("sikhye", "식혜", 150, "밥알이 동동 뜨는 달달한 식혜", "식혜 꿀꺽, 밥알이 동동!", true),
    )

    /** 맛 도감에 오르는 모든 것: 수레 간식, 그다음 자판기 음료. */
    val all: List<Snack> = menu + drinks

    fun find(id: String): Snack? = all.firstOrNull { it.id == id }

    /** 간식별로 먹은 횟수(맛 도감). 메뉴에서 빠진 간식의 기록도 그대로 센다. */
    fun eaten(ledger: List<PointEntry>): Map<String, Int> {
        val counts = linkedMapOf<String, Int>()
        ledger.forEach { entry ->
            if (entry.kind == PointKind.PURCHASE && entry.relatedId.startsWith(PREFIX)) {
                val id = entry.relatedId.removePrefix(PREFIX)
                counts[id] = (counts[id] ?: 0) + 1
            }
        }
        return counts
    }
}
