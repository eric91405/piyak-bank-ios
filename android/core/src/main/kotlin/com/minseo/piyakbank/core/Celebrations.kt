package com.minseo.piyakbank.core

/** 작은 축하를 할 만한 일: 새 배지, 또는 도감에 새로 담긴 아이템. 포인트와는 무관하다. */
sealed interface Celebration {
    val tag: String
    val title: String
    val detail: String
    /** 화면 낭독기가 읽어 주는 한 문장. */
    val announcement: String

    data class Badge(val milestone: Milestone) : Celebration {
        override val tag get() = "새 배지!"
        override val title get() = milestone.title
        override val detail get() = milestone.detail
        override val announcement get() = "새 배지를 받았어요. ${milestone.title}"
    }

    data class Item(val id: String, val name: String, val collected: Int, val total: Int) : Celebration {
        override val tag get() = "도감에 쏙!"
        override val title get() = name
        override val detail get() = "아이템 도감 $collected / $total"
        override val announcement get() = "도감에 새 아이템을 담았어요. $name, 전체 ${total}개 중 ${collected}개 모음"
    }
}

/** 무엇을 축하할지 정한다. 저장된 '이미 축하한 배지' 목록이 실제로 바뀐 뒤에만 축하한다. */
object Achievements {
    /**
     * 지금 저장해야 할 배지: 받았지만 아직 기록되지 않은 것. 저장할 것이 없으면 null.
     * 처음 확인할 때(`seen == null`)는 이미 받은 배지를 축하 없이 기록만 하므로, 비어 있어도 저장한다.
     */
    fun badgesToRecord(stats: WorkStats, seen: Set<String>?): Set<String>? {
        val (earned, done) = Milestone.newlyEarned(stats, seen)
        if (seen == null) return done
        return earned.map { it.name }.toSet().ifEmpty { null }
    }

    /**
     * 저장된 목록이 `before`에서 `after`로 바뀌었을 때 축하할 배지.
     * 첫 기록(`before == null`)과 초기화(`after == null`)는 축하하지 않는다.
     */
    fun badgesRecorded(before: Set<String>?, after: Set<String>?): List<Celebration.Badge> {
        if (before == null || after == null) return emptyList()
        return Milestone.entries.filter { it.name in after && it.name !in before }.map { Celebration.Badge(it) }
    }

    /**
     * `known` 이후 도감에 새로 담긴 아이템. 이번 실행에서 처음 볼 때(`known == null`)와 기본 아이템은
     * 축하하지 않는다. 구매 한 번은 하나를 더하므로, 한꺼번에 셋 이상 늘면 복원·초기화로 보고 넘어간다.
     */
    fun itemsAdded(owned: List<OwnedItem>, known: Set<String>?, catalog: List<CatalogItem> = Catalog.items): List<Celebration.Item> {
        if (known == null) return emptyList()
        val have = owned.map { it.catalogId }.toSet()
        val added = catalog.filter { it.id in have && it.id !in known && !it.defaultOwned }
        if (added.size > 2) return emptyList()
        val collected = catalog.count { it.id in have }
        return added.map { Celebration.Item(it.id, it.name, collected, catalog.size) }
    }
}

/**
 * 축하는 줄을 서서 하나씩 나온다. 누군가 줄을 잡고 있으면(대화상자가 떠 있거나 앱이 뒤에 있으면)
 * 기다린다. 시간은 화면 쪽이 재므로 여기에는 시계가 없다.
 */
class CelebrationQueue {
    private val waiting = ArrayDeque<Celebration>()
    private val holds = mutableSetOf<Any>()
    var current: Celebration? = null
        private set

    val isHeld: Boolean get() = holds.isNotEmpty()
    val waitingCount: Int get() = waiting.size

    fun enqueue(celebrations: List<Celebration>) { waiting.addAll(celebrations) }

    /** `reason`은 줄을 잡은 쪽의 이름이다. 서로 다른 쪽이 남의 것을 풀지 못한다. */
    fun hold(reason: Any, held: Boolean) { if (held) holds.add(reason) else holds.remove(reason) }

    /** 보여 줄 다음 축하. 이미 하나가 떠 있거나, 줄이 잡혀 있거나, 기다리는 것이 없으면 null. */
    fun showNext(): Celebration? {
        if (current != null || holds.isNotEmpty() || waiting.isEmpty()) return null
        current = waiting.removeFirst()
        return current
    }

    fun dismiss() { current = null }

    /** 초기화처럼 모든 것이 새로 시작될 때. */
    fun clear() { waiting.clear(); current = null }
}

/**
 * 한 번의 실행 동안 무엇을 이미 봤는지 기억하고, 바뀐 것만 줄에 세운다.
 * 처음 본 상태는 기준일 뿐 축하하지 않는다.
 */
class AchievementWatch(private val queue: CelebrationQueue) {
    private var itemsSeen = false
    private var knownItems: Set<String>? = null
    private var badgesSeen = false
    private var recorded: Set<String>? = null

    /** 보유 목록이 바뀔 때마다. 줄에 세운 것을 돌려준다. */
    fun items(owned: List<OwnedItem>): List<Celebration> {
        val found = if (itemsSeen) Achievements.itemsAdded(owned, knownItems) else emptyList()
        itemsSeen = true
        knownItems = owned.map { it.catalogId }.toSet()
        queue.enqueue(found)
        return found
    }

    /** 저장된 '이미 축하한 배지' 목록이 바뀔 때마다(저장이 끝난 뒤의 값). */
    fun badges(stored: Set<String>?): List<Celebration> {
        // 목록이 사라졌다면 전체 초기화다. 지난 은행의 축하를 새 은행에서 하지 않는다.
        if (badgesSeen && recorded != null && stored == null) queue.clear()
        val found = if (badgesSeen) Achievements.badgesRecorded(recorded, stored) else emptyList()
        badgesSeen = true
        recorded = stored
        queue.enqueue(found)
        return found
    }
}
