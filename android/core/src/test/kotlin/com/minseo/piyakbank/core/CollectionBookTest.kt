package com.minseo.piyakbank.core

import com.minseo.piyakbank.core.TestBank.Companion.HOUR
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class CollectionBookTest {
    private fun stats(bank: TestBank) = WorkStats.of(bank.state, bank.now().wallMillis, zone = ZoneOffset.UTC)

    @Test fun badgesShowWhatIsDoneAndHowFarTheRestAre() {
        val fresh = CollectionBook.badges(stats(TestBank()))
        assertEquals(Milestone.entries.toList(), fresh.map { it.milestone })
        assertTrue(fresh.none { it.done })
        assertEquals("0 / 1회", fresh.first { it.milestone == Milestone.firstShift }.progress)
        assertEquals("지금 Lv.1 / 목표 Lv.5", fresh.first { it.milestone == Milestone.level5 }.progress)
        assertEquals(0f, fresh.first { it.milestone == Milestone.level5 }.ratio, 0f)
        assertEquals("다음 배지 · 첫 출근", CollectionBook.nextLine(stats(TestBank())))

        // 하루 8시간씩 이틀: 첫 출근은 받고, 열 시간은 넘겼고, 오십 시간은 16/50.
        val bank = TestBank()
        bank.work(8 * HOUR); bank.nextDay(); bank.work(8 * HOUR)
        val worked = stats(bank)
        val badges = CollectionBook.badges(worked).associateBy { it.milestone }
        assertTrue(badges.getValue(Milestone.firstShift).done)
        assertEquals("받음", badges.getValue(Milestone.firstShift).state)
        assertTrue(badges.getValue(Milestone.hours10).done)
        assertFalse(badges.getValue(Milestone.hours50).done)
        assertEquals("16 / 50시간", badges.getValue(Milestone.hours50).progress)
        assertEquals("16 / 50시간", badges.getValue(Milestone.hours50).state)
        assertEquals(16f / 50f, badges.getValue(Milestone.hours50).ratio, 0.0001f)
        assertEquals("2 / 3일", badges.getValue(Milestone.streak3).progress)
        assertEquals(CollectionBook.badges(worked).count { it.done }, CollectionBook.earned(worked))
        // 배지는 포인트를 주지 않는다: 잔액은 타이머 보상 그대로.
        assertEquals(2 * RewardPolicy.dailyPointLimit, bank.balance)
    }

    @Test fun aFinishedGoalNeverShowsMoreThanItsTarget() {
        assertEquals("10 / 10시간", CollectionBook.progressText(Milestone.hours10, 37, 10))
        assertEquals("지금 Lv.7 / 목표 Lv.5", CollectionBook.progressText(Milestone.level5, 7, 5))
        val all = WorkStats(paidMillis = 400 * HOUR, completedShifts = 9, longestStreak = 9, bestWeekMillis = 40 * HOUR,
            earnedPoints = 20 * RewardPolicy.pointsPerLevel, ownedItems = 5, catalogItems = 5)
        assertEquals(Milestone.entries.size - 1, CollectionBook.earned(all))   // 수집의 첫걸음(10개)은 아직
        assertEquals("다음 배지 · 수집의 첫걸음", CollectionBook.nextLine(all))
        assertEquals("모든 배지를 모았어요", CollectionBook.nextLine(all.copy(ownedItems = 10, catalogItems = 10)))
    }

    @Test fun itemBookFollowsTheSlotOrderWithCheapestFirst() {
        val bank = TestBank(4_000)
        val before = CollectionBook.shelves(bank.state.owned)
        // 모든 카탈로그 아이템이 한 번씩, 자리 순서대로.
        assertEquals(Catalog.items.size, before.sumOf { it.entries.size })
        assertEquals(Catalog.items.map { it.id }.toSet(), before.flatMap { it.entries }.map { it.item.id }.toSet())
        val present = before.map { it.slot }
        assertEquals(CollectionBook.slotOrder.filter { it in present }, present.filter { it in CollectionBook.slotOrder })
        assertEquals(DecorSlot.bodyFront, before.first().slot)
        before.forEach { shelf -> assertEquals(shelf.entries.map { it.item.price }.sorted(), shelf.entries.map { it.item.price }) }
        // 처음에는 기본 아이템만.
        assertEquals(Catalog.items.count { it.defaultOwned }, before.sumOf { it.owned })
        assertTrue(before.none { it.complete })

        bank.state = DomainEngine.purchase(bank.state, "wallDeco.clock", bank.now())
        val after = CollectionBook.shelves(bank.state.owned)
        assertEquals(before.sumOf { it.owned } + 1, after.sumOf { it.owned })
        assertTrue(after.first { it.slot == DecorSlot.wallDeco }.entries.first { it.item.id == "wallDeco.clock" }.owned)
        // 카탈로그에 없는 보유 기록은 세지 않는다.
        val stray = bank.state.owned + OwnedItem("gone.item", 0, false)
        assertEquals(after.sumOf { it.owned }, CollectionBook.shelves(stray).sumOf { it.owned })
    }

    @Test fun tasteAndHarvestBooksCountFromTheLedger() {
        val bank = TestBank(4_000)
        assertTrue(CollectionBook.tastings(bank.state.ledger).none { it.tasted })
        val unknown = CollectionBook.tastings(bank.state.ledger).first { it.snack.id == "cider" }
        assertEquals("아직 몰라요", unknown.title)
        assertEquals("100 P", unknown.detail("100 P"))
        assertEquals("아직 마셔 보지 않은 음료, 100 P", unknown.description("100 P"))
        assertEquals("아직 먹어 보지 않은 간식, 100 P", CollectionBook.tastings(bank.state.ledger).first().description("100 P"))

        bank.state = DomainEngine.buySnack(bank.state, "bungeoppang", bank.now())
        bank.state = DomainEngine.buySnack(bank.state, "bungeoppang", bank.now())
        bank.state = DomainEngine.buySnack(bank.state, "cider", bank.now())
        val tastings = CollectionBook.tastings(bank.state.ledger)
        assertEquals(SnackStall.all.map { it.id }, tastings.map { it.snack.id })
        assertEquals(2, tastings.count { it.tasted })
        val bun = tastings.first { it.snack.id == "bungeoppang" }
        assertEquals("붕어빵", bun.title)
        assertEquals("2번 먹음", bun.detail("100 P"))
        assertEquals("붕어빵, 2번 먹었어요", bun.description("100 P"))
        val cider = tastings.first { it.snack.id == "cider" }
        assertEquals("1번 마심", cider.detail("100 P"))
        assertEquals("사이다, 1번 마셨어요", cider.description("100 P"))

        assertTrue(CollectionBook.harvests(bank.state.ledger).none { it.picked })
        val seed = CollectionBook.harvests(bank.state.ledger).first { it.crop.id == "carrot" }
        assertEquals("아직 몰라요", seed.title)
        assertEquals("근무 2시간", seed.detail)
        assertEquals("아직 수확하지 않은 작물, 근무 2시간", seed.description)
        bank.state = DomainEngine.unlockPlace(bank.state, "farm", bank.now())
        bank.state = DomainEngine.plant(bank.state, "lettuce", bank.now())
        bank.work(HOUR)
        bank.state = DomainEngine.harvest(bank.state, bank.now())
        val harvests = CollectionBook.harvests(bank.state.ledger)
        assertEquals(Garden.crops.map { it.id }, harvests.map { it.crop.id })
        val lettuce = harvests.first { it.crop.id == "lettuce" }
        assertTrue(lettuce.picked)
        assertEquals("상추", lettuce.title)
        assertEquals("1번 수확", lettuce.detail)
        assertEquals("상추, 1번 수확했어요", lettuce.description)
        assertEquals(1, harvests.count { it.picked })
    }
}
