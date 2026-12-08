package com.minseo.piyakbank.core

import com.minseo.piyakbank.core.TestBank.Companion.failure
import org.junit.Assert.*
import org.junit.Test

class PlacesTest {
    @Test fun unlockingAPlaceSpendsPointsOnceWithoutTouchingItemsOrLevel() {
        val bank = TestBank(3_500)
        val owned = bank.state.owned
        val level = DomainEngine.level(bank.state)
        bank.state = DomainEngine.unlockPlace(bank.state, "farm", bank.now())
        assertEquals(500L, bank.balance)
        assertEquals(setOf("farm"), PlaceUnlock.unlocked(bank.state.ledger))
        assertEquals("place.farm", bank.state.ledger.last().relatedId)
        assertEquals(-3_000L, bank.state.ledger.last().amount)
        failure(ErrorCode.PLACE_OPEN) { DomainEngine.unlockPlace(bank.state, "farm", bank.now()) }
        assertEquals(500L, bank.balance)
        assertEquals(owned, bank.state.owned)
        assertEquals(level, DomainEngine.level(bank.state))
        DomainEngine.validate(bank.state)
    }

    @Test fun aLockedPlaceNeedsEnoughPointsAndAKnownName() {
        val bank = TestBank(4_999)
        failure(ErrorCode.INSUFFICIENT_POINTS) { DomainEngine.unlockPlace(bank.state, "camp", bank.now()) }
        // The room and the street are free: there is nothing to buy.
        failure(ErrorCode.NOT_FOUND) { DomainEngine.unlockPlace(bank.state, "street", bank.now()) }
        failure(ErrorCode.NOT_FOUND) { DomainEngine.unlockPlace(bank.state, "room", bank.now()) }
        failure(ErrorCode.NOT_FOUND) { DomainEngine.unlockPlace(bank.state, "moon", bank.now()) }
        assertEquals(4_999L, bank.balance)
        assertTrue(PlaceUnlock.unlocked(bank.state.ledger).isEmpty())
    }

    @Test fun pricesAndFreePlacesMatchTheOriginal() {
        assertEquals(mapOf("bedroom" to 3_500, "attic" to 4_500, "farm" to 3_000, "roof" to 4_000, "camp" to 5_000), PlaceUnlock.prices)
        assertEquals(PlaceUnlock.places, Places.all.map { it.id })
        assertEquals(listOf("room", "bedroom", "attic"), Places.all.filter { it.isIndoor }.map { it.id })
        assertEquals(Rooms.rooms, Places.all.filter { it.isIndoor }.map { it.id })
        val fresh = TestBank().state
        assertEquals(listOf("room", "street"), Places.all.filter { PlaceUnlock.isOpen(it.id, fresh.ledger) }.map { it.id })
        assertFalse(PlaceUnlock.isOpen("moon", fresh.ledger))
        // A stored place that is unknown or not open falls back to the room.
        assertEquals("room", Places.stored("camp", fresh.ledger).id)
        assertEquals("room", Places.stored("moon", fresh.ledger).id)
        assertEquals("street", Places.stored("street", fresh.ledger).id)
    }

    @Test fun eachPlaceKeepsItsOwnPropOnceOpen() {
        val bank = TestBank(5_000)
        failure(ErrorCode.PLACE_LOCKED) { DomainEngine.purchase(bank.state, "farmProp.beehive", bank.now()) }
        assertEquals(5_000L, bank.balance)
        bank.state = DomainEngine.unlockPlace(bank.state, "farm", bank.now())
        bank.state = DomainEngine.purchase(bank.state, "farmProp.beehive", bank.now())
        assertEquals(5_000L - 3_000 - 700, bank.balance)
        // The free street needs no unlock, and each place keeps its own prop.
        bank.state = DomainEngine.purchase(bank.state, "streetProp.mailbox", bank.now())
        val equipped = bank.state.owned.filter { it.equipped }.map { it.catalogId }
        assertTrue("farmProp.beehive" in equipped && "streetProp.mailbox" in equipped)
        DomainEngine.validate(bank.state)
    }

    @Test fun ledgerNamesNeverCollideWithCatalogItems() {
        val prefixes = listOf(PlaceUnlock.PREFIX, SnackStall.PREFIX, Garden.SEED_PREFIX, Garden.HARVEST_PREFIX)
        assertTrue(Catalog.items.none { item -> prefixes.any { item.id.startsWith(it) } })
        assertEquals(prefixes.size, prefixes.toSet().size)
    }

    @Test fun damagedPlaceEntriesAreRefused() {
        val bank = TestBank(4_000)
        bank.state = DomainEngine.unlockPlace(bank.state, "roof", bank.now())
        val entry = bank.state.ledger.last()
        // The same place twice, an unknown place, or a place that gives points.
        failure(ErrorCode.CORRUPT_STATE) { DomainEngine.validate(bank.state.copy(ledger = bank.state.ledger + entry.copy(id = "place:again", amount = -1))) }
        failure(ErrorCode.CORRUPT_STATE) { DomainEngine.validate(bank.state.copy(ledger = bank.state.ledger.dropLast(1) + entry.copy(relatedId = "place.moon"))) }
        failure(ErrorCode.CORRUPT_STATE) { DomainEngine.validate(bank.state.copy(ledger = bank.state.ledger.dropLast(1) + entry.copy(amount = 4_000))) }
    }
}
