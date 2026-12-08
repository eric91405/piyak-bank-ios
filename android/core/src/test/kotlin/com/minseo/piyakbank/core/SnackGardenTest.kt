package com.minseo.piyakbank.core

import com.minseo.piyakbank.core.TestBank.Companion.HOUR
import com.minseo.piyakbank.core.TestBank.Companion.MINUTE
import com.minseo.piyakbank.core.TestBank.Companion.failure
import org.junit.Assert.*
import org.junit.Test

class SnackGardenTest {
    private fun garden(points: Long, openFarm: Boolean = true): TestBank {
        val bank = TestBank(points + if (openFarm) 3_000 else 0)
        if (openFarm) bank.state = DomainEngine.unlockPlace(bank.state, "farm", bank.now())
        return bank
    }
    private fun accrued(state: AppState) = state.ledger.filter { it.kind == PointKind.ACCRUAL }.sumOf { it.amount }

    @Test fun snacksSpendPointsAndFillTheTasteBookWithoutTouchingItemsOrLevel() {
        val bank = TestBank(1_000)
        val owned = bank.state.owned
        bank.state = DomainEngine.buySnack(bank.state, "bungeoppang", bank.now())
        bank.state = DomainEngine.buySnack(bank.state, "bungeoppang", bank.now())
        bank.state = DomainEngine.buySnack(bank.state, "tteokbokki", bank.now())
        assertEquals(1_000L - 100 - 100 - 250, bank.balance)
        assertEquals(mapOf("bungeoppang" to 2, "tteokbokki" to 1), SnackStall.eaten(bank.state.ledger))
        // Points spent on snacks never lower the level or add items or places.
        assertEquals(1_000L, accrued(bank.state))
        assertEquals(1, DomainEngine.level(bank.state))
        assertEquals(owned, bank.state.owned)
        assertTrue(PlaceUnlock.unlocked(bank.state.ledger).isEmpty())
        assertEquals(bank.state.ledger.size, bank.state.ledger.map { it.id }.toSet().size)
        DomainEngine.validate(bank.state)
    }

    @Test fun aSnackNeedsEnoughPointsAndAKnownMenu() {
        val bank = TestBank(120)
        failure(ErrorCode.INSUFFICIENT_POINTS) { DomainEngine.buySnack(bank.state, "tteokbokki", bank.now()) }
        failure(ErrorCode.NOT_FOUND) { DomainEngine.buySnack(bank.state, "pizza", bank.now()) }
        assertEquals(120L, bank.balance)
        assertTrue(SnackStall.eaten(bank.state.ledger).isEmpty())
        // Exactly enough is enough.
        bank.state = DomainEngine.buySnack(bank.state, "bungeoppang", bank.now())
        assertEquals(20L, bank.balance)
    }

    @Test fun vendingMachineDrinksAreBoughtLikeSnacksAndJoinTheTasteBook() {
        val bank = TestBank(500)
        bank.state = DomainEngine.buySnack(bank.state, "banana_milk", bank.now())
        bank.state = DomainEngine.buySnack(bank.state, "cider", bank.now())
        assertEquals(500L - 120 - 100, bank.balance)
        assertEquals(mapOf("banana_milk" to 1, "cider" to 1), SnackStall.eaten(bank.state.ledger))
        assertTrue(SnackStall.find("banana_milk")!!.isDrink)
        assertTrue(SnackStall.menu.none { it.isDrink } && SnackStall.drinks.all { it.isDrink })
        assertEquals(10, SnackStall.all.size)
        assertEquals(SnackStall.all.size, SnackStall.all.map { it.id }.toSet().size)
        assertTrue(SnackStall.all.all { it.price in 1..300 && it.line.isNotEmpty() && it.blurb.isNotEmpty() })
    }

    @Test fun seedsSpendPointsAndOnlyOneCropGrowsAtATime() {
        val bank = garden(1_000)
        val owned = bank.state.owned
        bank.state = DomainEngine.plant(bank.state, "lettuce", bank.now())
        assertEquals(900L, bank.balance)
        failure(ErrorCode.PLOT_BUSY) { DomainEngine.plant(bank.state, "carrot", bank.now()) }
        bank.advance(5 * MINUTE)
        val planting = Garden.planting(DomainEngine.checkpoint(bank.state, bank.now()))!!
        assertEquals("상추", planting.crop.name)
        assertEquals(0L, planting.grownMillis)
        assertEquals(0, planting.stage)
        // Seeds are not items and never raise the level.
        assertEquals(4_000L, accrued(bank.state))
        assertEquals(owned, bank.state.owned)
        assertTrue(SnackStall.eaten(bank.state.ledger).isEmpty())
        DomainEngine.validate(bank.state)
    }

    @Test fun cropsGrowWithTimerWorkAfterPlantingWithoutBreaksOrManualRecords() {
        val bank = garden(1_000)
        // Work before planting does not count.
        bank.work(100 * MINUTE)
        bank.advance(20 * MINUTE)
        bank.state = DomainEngine.plant(bank.state, "carrot", bank.now())
        bank.advance(10 * MINUTE)
        // 40 min work, 20 min break, 30 min work.
        bank.start(); bank.advance(40 * MINUTE); bank.pause(); bank.advance(20 * MINUTE)
        bank.resume(); bank.advance(30 * MINUTE); bank.finish()
        // A record added by hand has no timer proof: it does not grow the crop.
        bank.advance(5 * HOUR)
        val manualStart = bank.now().wallMillis - 4 * HOUR
        bank.state = DomainEngine.addRecord(bank.state, listOf(Segment(manualStart, manualStart + 3 * HOUR, 10_320)), bank.now(), "manual")
        var planting = Garden.planting(bank.state)!!
        assertEquals(70 * MINUTE, planting.grownMillis)
        assertTrue(planting.stage == 2 && !planting.isReady && planting.remainingMillis == 50 * MINUTE)
        failure(ErrorCode.NOT_READY) { DomainEngine.harvest(bank.state, bank.now()) }
        // The running shift counts up to now: 50 more minutes reaches two hours.
        bank.start(); bank.advance(49 * MINUTE)
        planting = Garden.planting(DomainEngine.projectActive(bank.state, bank.now()))!!
        assertTrue(!planting.isReady && planting.stage == 2)
        bank.advance(MINUTE)
        planting = Garden.planting(DomainEngine.projectActive(bank.state, bank.now()))!!
        assertTrue(planting.isReady && planting.stage == 3 && planting.remainingMillis == 0L)
        // It can be picked while the shift is still running.
        bank.state = DomainEngine.harvest(bank.state, bank.now())
        assertEquals(mapOf("carrot" to 1), Garden.harvested(bank.state.ledger))
        assertNotNull(bank.state.active)
        DomainEngine.validate(bank.state)
    }

    @Test fun aChangedClockOrEditedRecordNeverGrowsTheCrop() {
        val bank = garden(1_000)
        bank.state = DomainEngine.plant(bank.state, "lettuce", bank.now())
        bank.start(); bank.advance(30 * MINUTE)
        // The wall clock jumps ten hours ahead while only a minute really passes.
        val jumped = ClockSample(bank.now().wallMillis + 10 * HOUR, bank.now().elapsedMillis + MINUTE, bank.initial.bootId)
        var state = DomainEngine.finish(bank.state, jumped)
        assertEquals(31 * MINUTE, Garden.planting(state)!!.grownMillis)
        // Stretching the finished record to a whole day changes pay, never the crop.
        val record = state.records.last()
        val later = ClockSample(jumped.wallMillis + 2 * 24 * HOUR, jumped.elapsedMillis + 2 * 24 * HOUR, bank.initial.bootId)
        val first = record.segments.first().startMillis
        state = DomainEngine.editRecord(state, record.id, record.revision, listOf(Segment(first, first + 23 * HOUR, 10_320)), later)
        assertEquals(31 * MINUTE, Garden.planting(state)!!.grownMillis)
        state = DomainEngine.deleteRecord(state, record.id, record.revision + 1)
        assertEquals(31 * MINUTE, Garden.planting(state)!!.grownMillis)
        // After a reboot the unmeasured gap earns nothing either.
        val rebooted = ClockSample(later.wallMillis + 5 * HOUR, 1_000, "boot-2")
        assertEquals(31 * MINUTE, Garden.planting(DomainEngine.checkpoint(state, rebooted))!!.grownMillis)
    }

    @Test fun harvestRecordsTheCropFreesThePlotAndGivesNoPoints() {
        val bank = garden(1_000)
        failure(ErrorCode.NOTHING_PLANTED) { DomainEngine.harvest(bank.state, bank.now()) }
        bank.state = DomainEngine.plant(bank.state, "lettuce", bank.now())
        bank.advance(5 * MINUTE)
        bank.work(60 * MINUTE)
        val balance = bank.balance
        bank.advance(5 * MINUTE)
        bank.state = DomainEngine.harvest(bank.state, bank.now())
        assertEquals(balance, bank.balance)
        assertEquals(0L, bank.state.ledger.last().amount)
        assertEquals(mapOf("lettuce" to 1), Garden.harvested(bank.state.ledger))
        assertNull(Garden.planting(bank.state))
        failure(ErrorCode.NOTHING_PLANTED) { DomainEngine.harvest(bank.state, bank.now()) }
        // The plot is free again; earlier work does not grow the new seed.
        bank.advance(10 * MINUTE)
        bank.state = DomainEngine.plant(bank.state, "lettuce", bank.now())
        bank.advance(10 * MINUTE)
        assertEquals(0L, Garden.planting(DomainEngine.checkpoint(bank.state, bank.now()))!!.grownMillis)
        assertEquals(mapOf("lettuce" to 1), Garden.harvested(bank.state.ledger))
        DomainEngine.validate(bank.state)
    }

    @Test fun plantingNeedsTheFarmEnoughPointsAndAKnownSeed() {
        val locked = garden(1_000, openFarm = false)
        failure(ErrorCode.PLACE_LOCKED) { DomainEngine.plant(locked.state, "lettuce", locked.now()) }
        val bank = garden(120)
        failure(ErrorCode.INSUFFICIENT_POINTS) { DomainEngine.plant(bank.state, "watermelon", bank.now()) }
        failure(ErrorCode.NOT_FOUND) { DomainEngine.plant(bank.state, "rose", bank.now()) }
        assertNull(Garden.planting(bank.state))
        bank.state = DomainEngine.plant(bank.state, "lettuce", bank.now())
        assertEquals(20L, bank.balance)
    }

    @Test fun thePlotAndBooksReadOnlyTheirOwnEntries() {
        fun entry(n: Int, amount: Long, related: String, kind: PointKind = PointKind.PURCHASE) =
            PointEntry("e$n", amount, kind, 1_000L * n, related)
        val ledger = listOf(
            entry(1, -100, "seed.lettuce"), entry(2, 0, "harvest.lettuce"), entry(3, -200, "seed.tomato"),
            entry(4, -100, "snack.bungeoppang"), entry(5, 100, "harvest.corn", PointKind.ACCRUAL),
            entry(6, -3_000, "place.farm"), entry(7, -900, "streetProp.flower_cart"),
        )
        assertEquals(mapOf("lettuce" to 1), Garden.harvested(ledger))
        assertEquals("tomato", Garden.planted(ledger)!!.first.id)
        assertEquals(3_000L, Garden.planted(ledger)!!.second)
        assertEquals(mapOf("bungeoppang" to 1), SnackStall.eaten(ledger))
        assertEquals(setOf("farm"), PlaceUnlock.unlocked(ledger))
        // A harvest dated before its seed (clock changed) still frees the plot.
        assertNull(Garden.planted(listOf(entry(1, -100, "seed.lettuce").copy(createdMillis = 50_000), entry(2, 0, "harvest.lettuce"))))
        assertEquals(6, Garden.crops.size)
        assertEquals(Garden.crops.size, Garden.crops.map { it.id }.toSet().size)
        assertTrue(Garden.crops.all { it.price in 1..300 && it.growMillis >= HOUR && it.line.isNotEmpty() })
        assertEquals(listOf(1L, 2L, 3L, 4L, 6L, 8L), Garden.crops.map { it.growMillis / HOUR })
    }

    @Test fun stagesFollowTheOriginalThresholds() {
        val carrot = Garden.find("carrot")!!
        fun stage(minutes: Long) = Garden.Planting(carrot, 0, minutes * MINUTE).stage
        assertEquals(listOf(0, 0, 1, 1, 2, 2, 3, 3), listOf(0L, 14, 15, 59, 60, 119, 120, 500).map(::stage))
    }

    @Test fun damagedGardenAndSnackEntriesAreRefused() {
        val bank = garden(1_000)
        bank.state = DomainEngine.plant(bank.state, "lettuce", bank.now())
        val seed = bank.state.ledger.last()
        fun broken(vararg extra: PointEntry) = bank.state.copy(ledger = bank.state.ledger + extra)
        // A second seed in a busy plot, a harvest of another crop, a harvest that pays, an unknown crop.
        failure(ErrorCode.CORRUPT_STATE) { DomainEngine.validate(broken(seed.copy(id = "seed:2:carrot", relatedId = "seed.carrot"))) }
        failure(ErrorCode.CORRUPT_STATE) { DomainEngine.validate(broken(seed.copy(id = "h1", amount = 0, relatedId = "harvest.carrot"))) }
        failure(ErrorCode.CORRUPT_STATE) { DomainEngine.validate(broken(seed.copy(id = "h1", amount = 100, relatedId = "harvest.lettuce"))) }
        failure(ErrorCode.CORRUPT_STATE) { DomainEngine.validate(broken(seed.copy(id = "h1", amount = -1, relatedId = "harvest.lettuce"))) }
        failure(ErrorCode.CORRUPT_STATE) { DomainEngine.validate(bank.state.copy(ledger = bank.state.ledger.dropLast(1) + seed.copy(relatedId = "seed.rose"))) }
        failure(ErrorCode.CORRUPT_STATE) { DomainEngine.validate(broken(seed.copy(id = "s1", amount = 0, relatedId = "snack.cider"))) }
        // A harvest with nothing planted.
        val empty = TestBank(100)
        failure(ErrorCode.CORRUPT_STATE) { DomainEngine.validate(empty.state.copy(ledger = empty.state.ledger + PointEntry("h", 0, PointKind.PURCHASE, 1, "harvest.lettuce"))) }
        // A snack that left the menu keeps its entry.
        DomainEngine.validate(broken(seed.copy(id = "old", amount = -50, relatedId = "snack.retired_treat")))
    }
}
