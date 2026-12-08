package com.minseo.piyakbank.core

import com.minseo.piyakbank.core.TestBank.Companion.HOUR
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class CelebrationsTest {
    private fun stats(bank: TestBank) = WorkStats.of(bank.state, bank.now().wallMillis, zone = ZoneOffset.UTC)

    @Test fun wording() {
        val badge = Celebration.Badge(Milestone.firstShift)
        assertEquals("새 배지!", badge.tag)
        assertEquals("첫 출근", badge.title)
        assertEquals("근무를 한 번 마쳐요", badge.detail)
        assertEquals("새 배지를 받았어요. 첫 출근", badge.announcement)
        val item = Celebration.Item("wallDeco.clock", "벽시계", 5, 97)
        assertEquals("도감에 쏙!", item.tag)
        assertEquals("벽시계", item.title)
        assertEquals("아이템 도감 5 / 97", item.detail)
        assertEquals("도감에 새 아이템을 담았어요. 벽시계, 전체 97개 중 5개 모음", item.announcement)
    }

    @Test fun theFirstCheckRecordsWithoutAParty() {
        val bank = TestBank()
        // 아무것도 받지 않았어도 첫 확인은 빈 목록을 저장해 '확인함'을 남긴다.
        assertEquals(emptySet<String>(), Achievements.badgesToRecord(stats(bank), null))
        bank.work(HOUR)
        assertEquals(setOf("firstShift"), Achievements.badgesToRecord(stats(bank), null))
        // 저장된 목록이 처음 생길 때는 축하하지 않는다.
        assertTrue(Achievements.badgesRecorded(null, setOf("firstShift")).isEmpty())
        // 초기화로 목록이 사라질 때도.
        assertTrue(Achievements.badgesRecorded(setOf("firstShift"), null).isEmpty())
    }

    @Test fun aBadgeIsCelebratedOnceItsRecordIsSaved() {
        val bank = TestBank()
        assertNull(Achievements.badgesToRecord(stats(bank), emptySet()))
        bank.work(HOUR)
        // 받았지만 아직 기록되지 않은 배지만 저장하러 간다.
        assertEquals(setOf("firstShift"), Achievements.badgesToRecord(stats(bank), emptySet()))
        assertNull(Achievements.badgesToRecord(stats(bank), setOf("firstShift")))
        // 저장이 끝나 목록이 바뀐 뒤에 축하한다. 정의 순서대로.
        assertEquals(listOf(Celebration.Badge(Milestone.firstShift), Celebration.Badge(Milestone.hours10)),
            Achievements.badgesRecorded(emptySet(), setOf("hours10", "firstShift")))
        assertTrue(Achievements.badgesRecorded(setOf("firstShift"), setOf("firstShift")).isEmpty())
        // 모르는 이름은 넘어간다.
        assertTrue(Achievements.badgesRecorded(emptySet(), setOf("unknown")).isEmpty())
        // 배지는 포인트를 주지 않는다.
        assertEquals(600L, bank.balance)
    }

    @Test fun newItemsAreCelebratedButDefaultsAndRestoresAreNot() {
        val bank = TestBank(4_000)
        val before = bank.state.owned.map { it.catalogId }.toSet()
        // 이번 실행에서 처음 본 보유 목록은 기준일 뿐이다.
        assertTrue(Achievements.itemsAdded(bank.state.owned, null).isEmpty())
        assertTrue(Achievements.itemsAdded(bank.state.owned, before).isEmpty())
        bank.state = DomainEngine.purchase(bank.state, "wallDeco.clock", bank.now())
        val found = Achievements.itemsAdded(bank.state.owned, before)
        assertEquals(listOf(Celebration.Item("wallDeco.clock", "벽시계", before.size + 1, Catalog.items.size)), found)
        // 기본 아이템이 새로 보여도 축하하지 않는다.
        assertTrue(Achievements.itemsAdded(bank.state.owned, setOf("wallDeco.clock")).isEmpty())
        // 한꺼번에 셋 이상은 복원이나 초기화다.
        val many = bank.state.owned + listOf("wallDeco.frame", "wallDeco.mirror", "rug.cloud").map { OwnedItem(it, 0, false) }
        assertTrue(Achievements.itemsAdded(many, bank.state.owned.map { it.catalogId }.toSet()).isEmpty())
        val two = bank.state.owned + listOf("wallDeco.frame", "wallDeco.mirror").map { OwnedItem(it, 0, false) }
        assertEquals(2, Achievements.itemsAdded(two, bank.state.owned.map { it.catalogId }.toSet()).size)
        // 카탈로그에 없는 보유 기록은 도감에 없다.
        assertTrue(Achievements.itemsAdded(bank.state.owned + OwnedItem("gone.item", 0, false), bank.state.owned.map { it.catalogId }.toSet()).isEmpty())
    }

    @Test fun celebrationsComeOneAtATimeAndWaitWhileTheLineIsHeld() {
        val queue = CelebrationQueue()
        val first = Celebration.Badge(Milestone.firstShift)
        val second = Celebration.Item("wallDeco.clock", "벽시계", 5, 97)
        assertNull(queue.showNext())
        queue.enqueue(listOf(first, second))
        assertEquals(2, queue.waitingCount)
        // 대화상자가 떠 있는 동안에는 기다린다.
        val dialog = Any()
        queue.hold(dialog, true)
        queue.hold("background", true)
        assertTrue(queue.isHeld)
        assertNull(queue.showNext())
        queue.hold(dialog, false)
        assertNull("Another holder still holds the line", queue.showNext())
        queue.hold("background", false)
        assertEquals(first, queue.showNext())
        assertEquals(first, queue.current)
        // 하나가 떠 있는 동안에는 다음 것이 나오지 않는다.
        assertNull(queue.showNext())
        queue.dismiss()
        assertNull(queue.current)
        assertEquals(second, queue.showNext())
        queue.dismiss()
        assertNull(queue.showNext())
        queue.enqueue(listOf(first)); queue.clear()
        assertNull(queue.showNext())
    }

    @Test fun theWatchCelebratesOnlyWhatChangesWhileItLooks() {
        val bank = TestBank(4_000)
        val queue = CelebrationQueue()
        val watch = AchievementWatch(queue)
        // 앱을 열었을 때의 모습은 기준이다: 이미 가진 것과 이미 기록된 배지는 축하하지 않는다.
        assertTrue(watch.items(bank.state.owned).isEmpty())
        assertTrue(watch.badges(setOf("firstShift")).isEmpty())
        assertEquals(0, queue.waitingCount)
        bank.state = DomainEngine.purchase(bank.state, "wallDeco.clock", bank.now())
        assertEquals(1, watch.items(bank.state.owned).size)
        assertTrue("The same list again adds nothing", watch.items(bank.state.owned).isEmpty())
        assertEquals(listOf(Celebration.Badge(Milestone.hours10)), watch.badges(setOf("firstShift", "hours10")))
        assertEquals(2, queue.waitingCount)
        assertEquals("벽시계", queue.showNext()?.title)
        // 처음 설치한 뒤 첫 확인: 저장된 목록이 없다가 생겨도 축하하지 않고, 그다음부터 축하한다.
        val fresh = AchievementWatch(CelebrationQueue())
        assertTrue(fresh.badges(null).isEmpty())
        assertTrue(fresh.badges(setOf("firstShift")).isEmpty())
        assertEquals(1, fresh.badges(setOf("firstShift", "streak3")).size)
        // 초기화로 목록이 사라지면 기다리던 축하도 버리고, 다시 생겨도 축하하지 않는다.
        assertEquals(1, queue.waitingCount)
        assertTrue(watch.badges(null).isEmpty())
        assertEquals(0, queue.waitingCount)
        assertNull(queue.current)
        assertTrue(fresh.badges(null).isEmpty())
        assertTrue(fresh.badges(emptySet()).isEmpty())
        assertEquals(1, fresh.badges(setOf("firstShift")).size)
    }
}
