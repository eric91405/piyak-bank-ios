package com.minseo.piyakbank.core

/**
 * '도감과 배지' 화면이 보여 주는 것. 배지·도감은 모은 것을 기념할 뿐 포인트·레벨을 바꾸지 않는다.
 * 아이템은 보유 목록, 간식과 수확은 포인트 원장의 구매 기록에서 센다.
 */
object CollectionBook {
    /** 아이템 도감의 순서. 여기 없는 자리에 아이템이 생기면 뒤에 이어 붙인다. */
    val slotOrder: List<DecorSlot> = listOf(
        DecorSlot.bodyFront, DecorSlot.headTop, DecorSlot.eyes, DecorSlot.neck, DecorSlot.bg, DecorSlot.wallDeco,
        DecorSlot.bigFurniture, DecorSlot.floorProp, DecorSlot.rug,
        DecorSlot.streetProp, DecorSlot.farmProp, DecorSlot.roofProp, DecorSlot.campProp,
    )

    data class Badge(val milestone: Milestone, val done: Boolean, val ratio: Float, val progress: String) {
        /** 화면 낭독기가 읽는 상태. */
        val state: String get() = if (done) "받음" else progress
    }

    data class Entry(val item: CatalogItem, val owned: Boolean)

    data class Shelf(val slot: DecorSlot, val entries: List<Entry>) {
        val owned: Int get() = entries.count { it.owned }
        val complete: Boolean get() = owned == entries.size
    }

    data class Tasting(val snack: Snack, val count: Int) {
        val tasted: Boolean get() = count > 0
        val title: String get() = if (tasted) snack.name else "아직 몰라요"
        fun detail(price: String): String = if (tasted) "${count}번 ${if (snack.isDrink) "마심" else "먹음"}" else price
        fun description(price: String): String =
            if (tasted) "${snack.name}, ${count}번 ${if (snack.isDrink) "마셨어요" else "먹었어요"}"
            else "아직 ${if (snack.isDrink) "마셔 보지 않은 음료" else "먹어 보지 않은 간식"}, $price"
    }

    data class Harvest(val crop: Crop, val count: Int) {
        val picked: Boolean get() = count > 0
        val title: String get() = if (picked) crop.name else "아직 몰라요"
        val detail: String get() = if (picked) "${count}번 수확" else "근무 ${crop.growMillis / 3_600_000L}시간"
        val description: String get() = if (picked) "${crop.name}, ${count}번 수확했어요" else "아직 수확하지 않은 작물, $detail"
    }

    fun progressText(milestone: Milestone, value: Int, target: Int): String = when (milestone) {
        Milestone.level5, Milestone.level10 -> "지금 Lv.$value / 목표 Lv.$target"
        else -> "${minOf(value, target)} / $target${milestone.unit}"
    }

    fun badges(stats: WorkStats): List<Badge> = Milestone.entries.map { milestone ->
        val (value, target) = milestone.progress(stats)
        Badge(milestone, milestone.isDone(stats), milestone.ratio(stats).toFloat(), progressText(milestone, value, target))
    }

    fun earned(stats: WorkStats): Int = Milestone.entries.count { it.isDone(stats) }

    /** 홈과 퀘스트 카드의 한 줄: 다음 목표 배지, 다 모았으면 그 사실. */
    fun nextLine(stats: WorkStats): String = Milestone.next(stats)?.let { "다음 배지 · ${it.title}" } ?: "모든 배지를 모았어요"

    /** 자리마다 싼 것부터. 카탈로그에서 빠진 보유 아이템은 세지 않는다. */
    fun shelves(owned: List<OwnedItem>, catalog: List<CatalogItem> = Catalog.items): List<Shelf> {
        val have = owned.map { it.catalogId }.toSet()
        val slots = slotOrder + DecorSlot.entries.filter { it !in slotOrder }
        return slots.mapNotNull { slot ->
            val items = catalog.filter { it.slot == slot }.sortedBy { it.price }
            if (items.isEmpty()) null else Shelf(slot, items.map { Entry(it, it.id in have) })
        }
    }

    fun tastings(ledger: List<PointEntry>): List<Tasting> {
        val eaten = SnackStall.eaten(ledger)
        return SnackStall.all.map { Tasting(it, eaten[it.id] ?: 0) }
    }

    fun harvests(ledger: List<PointEntry>): List<Harvest> {
        val picked = Garden.harvested(ledger)
        return Garden.crops.map { Harvest(it, picked[it.id] ?: 0) }
    }
}
